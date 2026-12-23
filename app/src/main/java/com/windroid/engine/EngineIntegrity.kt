package com.windroid.engine

import android.content.Context
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import com.winlator.xenvironment.RootFSInstaller
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream

/**
 * "Engine check": compares the installed engine files (Wine's programs and libraries, the C library,
 * Windroid's fonts and Hebrew locale) with the copies inside the app, by existence and size, and
 * repairs only what is missing or damaged by extracting just those files again. Offline.
 *
 * Files that other parts of the app change on purpose are not compared: rootfs_patches (applied at
 * every start), Wine's bitmap fonts that HebrewFonts removes, and everything outside the checked folders.
 */
object EngineIntegrity {
    private const val ROOTFS_ASSET = RootFSInstaller.FILENAME
    private const val PATCHES_ASSET = "rootfs_patches.tzst"
    private const val OVERLAY_ASSET = "windroid/overlay.tzst"

    data class Report(
        val checked: Int,
        val missing: List<String>,
        val damaged: List<String>,
        /** The version marker of the runtime / of Windroid's additions is missing or old. */
        val markersOk: Boolean,
    ) {
        val ok: Boolean get() = missing.isEmpty() && damaged.isEmpty() && markersOk
        val broken: List<String> get() = missing + damaged
    }

    /** Paths (relative, without "./") the check covers. */
    fun isChecked(path: String): Boolean =
        (path.startsWith("opt/wine/bin/") || path.startsWith("opt/wine/lib/") ||
            path == "usr/lib/ld-linux-aarch64.so.1" || path == "usr/lib/libc.so.6" ||
            path.startsWith("opt/wine/share/wine/fonts/Liberation") || path.startsWith("opt/wine/share/wine/fonts/NotoSansHebrew") ||
            path.startsWith("usr/lib/locale/he_IL"))

    private fun norm(name: String) = name.removePrefix("./").trimStart('/')

    private class Counting(input: InputStream, val onRead: (Long) -> Unit) : FilterInputStream(input) {
        var total = 0L
        override fun read(): Int = super.read().also { if (it >= 0) { total++; onRead(total) } }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { total += it; onRead(total) } }
    }

    /** Size of the bundled file (AssetInputStream.available() is the whole length, also for compressed assets). */
    private fun assetLength(context: Context, asset: String): Long =
        runCatching { context.assets.openFd(asset).use { it.length } }.getOrNull()
            ?: runCatching { context.assets.open(asset).use { it.available().toLong() } }.getOrDefault(-1L)

    /** Calls [onEntry] with each regular file of the archive (path, size). */
    private fun scan(context: Context, asset: String, onBytes: (Long) -> Unit, onEntry: (String, Long) -> Unit) {
        Counting(context.assets.open(asset), onBytes).use { counting ->
            TarArchiveInputStream(ZstdCompressorInputStream(BufferedInputStream(counting, 64 * 1024))).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    if (entry.isFile && !entry.isSymbolicLink && !entry.isLink) onEntry(norm(entry.name), entry.size)
                }
            }
        }
    }

    /** Blocking (reads the bundled runtime once: about a minute on slower phones). [onProgress] gets 0..100. */
    fun check(context: Context, onProgress: (Int) -> Unit): Report {
        val rootDir = RootFS.find(context).rootDir
        val expected = LinkedHashMap<String, Long>()
        val rootLen = assetLength(context, ROOTFS_ASSET)
        var last = -1
        scan(context, ROOTFS_ASSET, { read ->
            if (rootLen > 0) { val p = (read * 90 / rootLen).toInt().coerceIn(0, 90); if (p != last) { last = p; onProgress(p) } }
        }) { path, size -> if (isChecked(path)) expected[path] = size }
        runCatching { scan(context, PATCHES_ASSET, {}) { path, _ -> expected.remove(path) } }
        scan(context, OVERLAY_ASSET, {}) { path, size -> if (isChecked(path)) expected[path] = size }
        onProgress(92)
        val missing = ArrayList<String>()
        val damaged = ArrayList<String>()
        for ((path, size) in expected) {
            val f = File(rootDir, path)
            when {
                !f.exists() -> missing += path
                f.isFile && f.length() != size -> damaged += path
            }
        }
        onProgress(100)
        val state = RuntimeInstaller.state(context)
        return Report(expected.size, missing, damaged, state == RuntimeInstaller.State.READY)
    }

    /**
     * Extracts again only the files in [report] (and Windroid's additions when their marker is off).
     * Returns true when a new check would pass for these files.
     */
    fun repair(context: Context, report: Report, onProgress: (Int) -> Unit): Boolean {
        val rootFS = RootFS.find(context)
        val rootDir = rootFS.rootDir
        if (!rootFS.isValid || rootFS.version < RootFSInstaller.LATEST_VERSION) {
            // The whole runtime is missing or old: a normal (full) install is the repair.
            return RuntimeInstaller.install(context, onProgress)
        }
        val wanted = report.broken.toHashSet()
        if (wanted.isNotEmpty()) {
            val len = assetLength(context, ROOTFS_ASSET)
            val ok = extractOnly(context, ROOTFS_ASSET, rootDir, wanted) { read -> if (len > 0) onProgress((read * 90 / len).toInt().coerceIn(0, 90)) }
            if (!ok) return false
        }
        // Windroid's additions are small: always put them back, then the marker.
        val ok = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, OVERLAY_ASSET, rootDir)
        if (!ok) return false
        HebrewFonts.cleanRuntime(rootDir)
        FileUtils.writeString(File(rootDir, ".windroid-overlay"), RuntimeInstaller.OVERLAY_VERSION.toString())
        onProgress(100)
        return true
    }

    private fun extractOnly(context: Context, asset: String, rootDir: File, wanted: Set<String>, onBytes: (Long) -> Unit): Boolean = runCatching {
        Counting(context.assets.open(asset), onBytes).use { counting ->
            TarArchiveInputStream(ZstdCompressorInputStream(BufferedInputStream(counting, 64 * 1024))).use { tar ->
                var left = wanted.size
                while (left > 0) {
                    val entry = tar.nextEntry ?: break
                    val path = norm(entry.name)
                    if (!entry.isFile || path !in wanted) continue
                    val dest = File(rootDir, path)
                    dest.parentFile?.mkdirs()
                    // Replace (not write through) in case the old file is a link.
                    val tmp = File(dest.path + ".wdrepair")
                    tmp.outputStream().use { out -> tar.copyTo(out) }
                    dest.delete()
                    if (!tmp.renameTo(dest)) return@runCatching false
                    // Keep the mode bits that matter (executables).
                    if (entry.mode and "111".toInt(8) != 0) dest.setExecutable(true, false)
                    dest.setReadable(true, false)
                    left--
                }
            }
        }
        true
    }.getOrDefault(false)
}
