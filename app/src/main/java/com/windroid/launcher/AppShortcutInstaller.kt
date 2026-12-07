package com.windroid.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Outcome of [AppShortcutInstaller.install]. */
data class InstallResult(val success: Boolean, val message: String?)

/**
 * Installs / removes the per-program launcher APKs ("app shortcuts") that make each Windows
 * program appear as its own app in the Android app drawer.
 *
 * Installation goes through [PackageInstaller]; the system asks the user to confirm, which
 * [StubInstallReceiver] forwards, and the final status completes the pending [install] call.
 */
object AppShortcutInstaller {
    internal const val ACTION_INSTALL_STATUS = "com.windroid.action.STUB_INSTALL_STATUS"

    /** Pending installs, keyed by PackageInstaller session id. */
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<InstallResult>>()

    /** Whether the user allowed Windroid to install apps ("install unknown apps"). */
    fun canRequestInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens the system screen where the user can allow Windroid to install apps. */
    fun installPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))

    /** Whether the launcher APK for [programId] is currently installed. */
    fun isInstalled(context: Context, programId: String): Boolean = try {
        context.packageManager.getPackageInfo(StubApkBuilder.packageNameFor(programId), 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * Builds, signs and installs the launcher APK for a program. Suspends until the install
     * finished (including the user's confirmation). Installing again for the same program
     * updates the existing launcher (new label / icon).
     */
    suspend fun install(context: Context, programId: String, label: String, icon: Bitmap?): InstallResult {
        val appContext = context.applicationContext
        if (!canRequestInstall(appContext)) {
            return InstallResult(false, "Windroid is not allowed to install apps")
        }
        val packageName = StubApkBuilder.packageNameFor(programId)
        val deferred = CompletableDeferred<InstallResult>()
        val sessionId = try {
            withContext(Dispatchers.IO) { buildAndCommit(appContext, programId, packageName, label, icon, deferred) }
        } catch (e: Exception) {
            return InstallResult(false, e.message ?: e.javaClass.simpleName)
        }
        return try {
            deferred.await()
        } finally {
            pending.remove(sessionId)
        }
    }

    /** Asks the system to uninstall the launcher APK for [programId] (the user confirms). */
    fun uninstall(context: Context, programId: String) {
        val uri = Uri.parse("package:" + StubApkBuilder.packageNameFor(programId))
        context.startActivity(Intent(Intent.ACTION_DELETE, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Program id encoded in a launcher package name, or null if [pkg] is not a launcher. */
    fun programIdFromStubPackage(pkg: String): String? = StubApkAssembler.programIdFromStubPackage(pkg)

    /** Called by [StubInstallReceiver] with the final status of a session. */
    internal fun onSessionFinished(sessionId: Int, result: InstallResult) {
        pending.remove(sessionId)?.complete(result)
    }

    private fun buildAndCommit(
        context: Context,
        programId: String,
        packageName: String,
        label: String,
        icon: Bitmap?,
        deferred: CompletableDeferred<InstallResult>,
    ): Int {
        val dir = File(context.cacheDir, "stub-apks").apply { mkdirs() }
        val apk = File(dir, "$packageName.apk")
        try {
            StubApkBuilder.build(context, programId, label, icon, apk)

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                setSize(apk.length())
            }
            val sessionId = installer.createSession(params)
            pending[sessionId] = deferred
            try {
                installer.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, apk.length()).use { out ->
                        apk.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    session.commit(statusReceiver(context, sessionId).intentSender)
                }
            } catch (e: Exception) {
                pending.remove(sessionId)
                runCatching { installer.abandonSession(sessionId) }
                throw e
            }
            return sessionId
        } finally {
            apk.delete()
        }
    }

    private fun statusReceiver(context: Context, sessionId: Int): PendingIntent {
        val intent = Intent(context, StubInstallReceiver::class.java).setAction(ACTION_INSTALL_STATUS)
        // The installer fills in status extras, so the PendingIntent must be mutable on S+.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, sessionId, intent, flags)
    }
}
