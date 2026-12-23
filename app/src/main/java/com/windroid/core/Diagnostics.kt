package com.windroid.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import androidx.preference.PreferenceManager
import com.windroid.engine.RuntimeInstaller
import com.winlator.BuildConfig
import com.winlator.core.WineInfo
import com.winlator.xenvironment.RootFS
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Versions of the app and of the engine parts, for the About screen and diagnostics. */
object EngineVersions {
    fun wine(): String = WineInfo.MAIN_WINE_VERSION

    /** From the bundled archive's name (box64-<version>.tzst). */
    fun box64(context: Context): String = runCatching {
        context.assets.list("box64")?.firstOrNull { it.startsWith("box64-") && it.endsWith(".tzst") }
            ?.removePrefix("box64-")?.removeSuffix(".tzst")
    }.getOrNull() ?: "?"

    fun runtime(context: Context): String = runCatching { RootFS.find(context).version.toString() }.getOrDefault("?")

    fun app(): String = BuildConfig.VERSION_NAME
    fun appCode(): Int = BuildConfig.VERSION_CODE
}

/** Disk usage by part, and cleaning of temporary files. */
object StorageInfo {
    data class Usage(val runtime: Long, val programs: Long, val temporary: Long, val free: Long)

    private fun sizeOf(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0
        return dir.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }
    }

    private fun tempDirs(context: Context): List<File> = listOfNotNull(
        context.cacheDir,
        File(RootFS.find(context).rootDir, "tmp"),
        File(context.filesDir, "diagnostics"),
    )

    /** Blocking. Environments live under rootfs/home; the runtime is the rest of rootfs. */
    fun measure(context: Context): Usage {
        val root = RootFS.find(context).rootDir
        val home = File(root, "home")
        val programs = sizeOf(home)
        val runtime = (sizeOf(root) - programs).coerceAtLeast(0)
        return Usage(runtime, programs, tempDirs(context).sumOf { sizeOf(it) }, context.filesDir.usableSpace)
    }

    /** Deletes temporary files (never while a program runs: the engine uses rootfs/tmp). Returns bytes freed. */
    fun clearTemporary(context: Context): Long {
        var freed = 0L
        for (dir in tempDirs(context)) {
            dir.listFiles()?.forEach { f ->
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) { f.delete(); return@forEach }
                val size = sizeOf(f)
                if (f.deleteRecursively()) freed += size
            }
        }
        return freed
    }
}

/**
 * Builds a ZIP with what helps to understand a problem (versions, device, settings without the PIN,
 * the last-run reports of each program, recent log lines of Windroid itself) and shares it.
 * Nothing is sent anywhere by Windroid: the user picks where to send it.
 */
object Diagnostics {
    private val SECRET_KEYS = Regex("(?i)pin|password|secret|token")

    fun deviceSummary(context: Context, device: DeviceInfo): String = buildString {
        appendLine("Windroid ${EngineVersions.app()} (${EngineVersions.appCode()})")
        appendLine("Wine ${EngineVersions.wine()}, Box64 ${EngineVersions.box64(context)}, runtime ${EngineVersions.runtime(context)}, overlay ${RuntimeInstaller.OVERLAY_VERSION}")
        appendLine("Engine: ${runCatching { RuntimeInstaller.state(context).name }.getOrDefault("?")}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("ABI: ${device.abis.joinToString()}")
        appendLine("CPU cores: ${device.cpuCores}")
        appendLine("RAM: ${device.totalRamBytes / (1024 * 1024)} MB (free ${device.availRamBytes / (1024 * 1024)} MB, low-RAM ${device.lowRamDevice})")
        appendLine("Vulkan: ${device.vulkanLevel ?: "none"}, GLES: 0x${Integer.toHexString(device.glEsVersion)}")
        appendLine("Free storage: ${context.filesDir.usableSpace / (1024 * 1024)} MB")
        appendLine("Language: ${Locale.getDefault()}")
    }

    /** Blocking. Returns the ZIP file (under files/diagnostics, shared through the app's FileProvider). */
    fun build(context: Context): File {
        val dir = File(context.filesDir, "diagnostics").apply { deleteRecursively(); mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())
        val zip = File(dir, "windroid-diagnostics-$stamp.zip")
        ZipOutputStream(zip.outputStream().buffered()).use { out ->
            fun text(name: String, content: String) {
                out.putNextEntry(ZipEntry(name)); out.write(content.toByteArray()); out.closeEntry()
            }
            fun file(name: String, f: File) {
                if (!f.isFile || f.length() > 4 * 1024 * 1024) return
                out.putNextEntry(ZipEntry(name)); f.inputStream().use { it.copyTo(out) }; out.closeEntry()
            }
            text("info.txt", deviceSummary(context, DeviceInfo.detect(context)))
            val prefs = PreferenceManager.getDefaultSharedPreferences(context).all
                .filterKeys { !SECRET_KEYS.containsMatchIn(it) }.toSortedMap().entries.joinToString("\n") { "${it.key}=${it.value}" }
            text("settings.txt", prefs)
            file("programs.json", File(context.filesDir, "programs/programs.json"))
            File(context.filesDir, "programs").listFiles()?.filter { it.isDirectory }?.forEach { p ->
                file("programs/${p.name}/last-run.json", File(p, "last-run.json"))
                file("programs/${p.name}/advanced.json", File(p, "advanced.json"))
            }
            File(RootFS.find(context).rootDir, "home").listFiles()?.forEach { c -> file("environments/${c.name}/container.json", File(c, ".container")) }
            file("setup-log.txt", File(context.filesDir, RuntimeInstaller.LOG_FILE))
            file("engine-check.txt", File(context.filesDir, "engine-check.txt"))
            text("logcat.txt", logcat())
        }
        return zip
    }

    /** Recent log lines of this app's own processes (no permission needed for one's own logs). */
    private fun logcat(): String = runCatching {
        val p = ProcessBuilder("logcat", "-d", "-t", "3000", "-v", "time").redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        text.takeLast(2_000_000)
    }.getOrDefault("(logcat unavailable)")

    fun shareIntent(context: Context, zip: File): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".FileProvider", zip)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Windroid diagnostics ${EngineVersions.app()}")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(zip.name, uri)
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
