package com.windroid.engine

import android.content.Context
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import com.winlator.xenvironment.RootFSInstaller
import java.io.File

/**
 * Installs the bundled Windows-compatibility runtime (Linux userland, Box64, Wine) from the APK's
 * assets into app-private storage. Fully offline: nothing is downloaded. Runs once (about 600 MB
 * on disk) and again only when the app ships a newer runtime.
 */
object RuntimeInstaller {
    /** Bump when assets/windroid/overlay.tzst changes. */
    const val OVERLAY_VERSION = 1
    private const val OVERLAY_ASSET = "windroid/overlay.tzst"
    private const val OVERLAY_MARKER = ".windroid-overlay"

    enum class State { NOT_INSTALLED, NEEDS_UPDATE, READY }

    @JvmStatic
    fun state(context: Context): State {
        val rootFS = RootFS.find(context)
        if (!rootFS.isValid) return State.NOT_INSTALLED
        if (rootFS.version < RootFSInstaller.LATEST_VERSION) return State.NEEDS_UPDATE
        val marker = File(rootFS.rootDir, OVERLAY_MARKER)
        if (!marker.isFile || FileUtils.readString(marker).trim() != OVERLAY_VERSION.toString()) return State.NEEDS_UPDATE
        return State.READY
    }

    /** What the installer is doing now (shown on the setup screen). */
    enum class Step { RUNTIME, ADDITIONS, DONE }

    /** Why the last install failed, for a clear message. */
    enum class Failure { NO_SPACE, EXTRACT }

    @Volatile var lastFailure: Failure? = null
        private set

    const val LOG_FILE = "setup-log.txt"

    /** Blocking. [onProgress] receives 0..100. Returns false if extraction failed (e.g. no free space). */
    fun install(context: Context, onProgress: (Int) -> Unit): Boolean = install(context, onProgress) {}

    fun install(context: Context, onProgress: (Int) -> Unit, onStep: (Step) -> Unit): Boolean {
        lastFailure = null
        val started = System.currentTimeMillis()
        val rootFS = RootFS.find(context)
        val needsRootFs = !rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION
        val freeBefore = freeSpace(context)
        val ok = runCatching {
            if (needsRootFs) {
                onStep(Step.RUNTIME)
                if (!RootFSInstaller.installBlocking(context) { onProgress((it * 0.97f).toInt()) }) return@runCatching false
            }
            onStep(Step.ADDITIONS)
            installOverlay(context, rootFS.rootDir)
        }.getOrDefault(false)
        if (ok) { onStep(Step.DONE); onProgress(100) }
        else lastFailure = if (freeSpace(context) < 64L * 1024 * 1024 || freeBefore < REQUIRED_SPACE_BYTES) Failure.NO_SPACE else Failure.EXTRACT
        log(context, "install ${if (ok) "ok" else "FAILED ($lastFailure)"}: runtime=${if (needsRootFs) "extracted" else "kept"}, " +
            "free before=${freeBefore / (1024 * 1024)} MB, after=${freeSpace(context) / (1024 * 1024)} MB, ${(System.currentTimeMillis() - started) / 1000} s")
        return ok
    }

    /** Appends a line to the setup log (kept small; included in diagnostics). */
    fun log(context: Context, line: String) {
        runCatching {
            val f = File(context.filesDir, LOG_FILE)
            if (f.length() > 64 * 1024) f.delete()
            f.appendText(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date()) + " " + line + "\n")
        }
    }

    fun hasEnoughSpace(context: Context): Boolean = state(context) != State.NOT_INSTALLED || freeSpace(context) >= REQUIRED_SPACE_BYTES

    /** Extracts Windroid's additions (fonts with Hebrew, he_IL locale) over the runtime. */
    private fun installOverlay(context: Context, rootDir: File): Boolean {
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, OVERLAY_ASSET, rootDir)) return false
        // Wine's fonts without Hebrew would win over the registry replacements; remove them.
        HebrewFonts.cleanRuntime(rootDir)
        FileUtils.writeString(File(rootDir, OVERLAY_MARKER), OVERLAY_VERSION.toString())
        return true
    }

    /** Free bytes on the volume that holds the runtime. */
    fun freeSpace(context: Context): Long = context.filesDir.usableSpace

    const val REQUIRED_SPACE_BYTES = 900L * 1024 * 1024
}
