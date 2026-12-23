package com.windroid.engine

import android.content.Context
import com.winlator.container.Container
import com.winlator.core.FileUtils
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import org.json.JSONObject
import java.io.File

/**
 * "Reset environment": recreates a program's Wine prefix (registry, Windows folder, user folders)
 * from the bundled template, keeping the program's own files (C:\Programs, C:\Program Files and
 * C:\Program Files (x86)). Everything Windroid sets up (fonts, theme, components) is applied again
 * at the next start, because the environment's markers are cleared.
 */
object EnvironmentReset {
    /** Folders of drive C that are kept. */
    val KEPT = listOf("Programs", "Program Files", "Program Files (x86)")

    /** Markers to keep in the container's extra data; the rest makes the engine set things up again. */
    private val KEPT_EXTRAS = listOf("windroidProgramId", "windroidUserEnvKeys", "windroidUserEnvOriginals")

    /** Blocking. Must not run while the program runs. Returns false if the template could not be extracted. */
    fun reset(context: Context, container: Container): Boolean {
        val dir = container.rootDir
        val wine = File(dir, ".wine")
        val driveC = File(wine, "drive_c")
        val keep = File(dir, ".wdreset-keep").apply { deleteRecursively(); mkdirs() }
        // 1. Move the program files aside (rename: instant, no copy).
        for (name in KEPT) File(driveC, name).takeIf { it.exists() }?.renameTo(File(keep, name))
        // 2. A fresh prefix from the template.
        val old = File(dir, ".wine-old")
        old.deleteRecursively()
        if (wine.exists() && !wine.renameTo(old)) { restore(keep, driveC); return false }
        val ok = TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, context, "container_pattern.tzst", dir) && linkCommonDlls(context, dir)
        if (!ok) {
            // Put the old prefix back as it was.
            wine.deleteRecursively(); old.renameTo(wine); restore(keep, driveC)
            return false
        }
        restore(keep, File(dir, ".wine/drive_c"))
        FileUtils.delete(old)
        // 3. Clear the markers so the engine and Windroid apply their setup again.
        val extras = JSONObject()
        for (k in KEPT_EXTRAS) container.getExtra(k).takeIf { it.isNotEmpty() }?.let { extras.put(k, it) }
        container.setExtraData(extras)
        container.saveData()
        return true
    }

    private fun restore(keep: File, driveC: File) {
        driveC.mkdirs()
        keep.listFiles()?.forEach { f ->
            val target = File(driveC, f.name)
            if (target.exists()) target.deleteRecursively()
            f.renameTo(target)
        }
        keep.deleteRecursively()
    }

    /** Same links as ContainerManager makes for a new environment (system DLLs from the runtime). */
    private fun linkCommonDlls(context: Context, containerDir: File): Boolean = runCatching {
        val common = JSONObject(FileUtils.readString(context, "common_dlls.json"))
        val wineLib = File(RootFS.find(context).rootDir, "opt/wine/lib/wine")
        for ((src, dst) in listOf("x86_64-windows" to "system32", "i386-windows" to "syswow64")) {
            val names = common.getJSONArray(dst)
            for (i in 0 until names.length()) {
                val name = names.getString(i)
                val target = File(containerDir, ".wine/drive_c/windows/$dst/$name")
                target.parentFile?.mkdirs()
                FileUtils.symlink(File(wineLib, "$src/$name").absolutePath, target.absolutePath)
            }
        }
        true
    }.getOrDefault(false)
}
