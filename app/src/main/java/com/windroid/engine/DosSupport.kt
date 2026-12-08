package com.windroid.engine

import android.content.Context
import com.winlator.core.TarCompressorUtils
import com.winlator.xenvironment.RootFS
import java.io.File

/**
 * DOS programs run in DOSBox (GPL, ARM64 build from Ubuntu with the libraries it needs), bundled
 * in the APK (about 6 MB) and unpacked into the runtime the first time a DOS program starts.
 * DOSBox draws in the engine's display like any program; the program's folder is drive C:.
 */
object DosSupport {
    const val VERSION = "0.74-3"
    private const val ASSET = "windroid/dosbox.tar.xz"
    /** Desktop size for DOS programs: room for VGA (640x400 doubled 320x200) and text mode (720x400). */
    const val SCREEN_SIZE = "720x480"

    private fun dir(rootDir: File) = File(rootDir, "opt/dosbox")

    @JvmStatic
    fun isInstalled(context: Context): Boolean = File(dir(RootFS.find(context).rootDir), "bin/dosbox").isFile

    /** Blocking; does nothing when already unpacked. */
    @JvmStatic
    fun ensureInstalled(context: Context): Boolean {
        if (isInstalled(context)) return true
        val rootDir = RootFS.find(context).rootDir
        val tmp = File(rootDir, "opt/.dosbox-unpacking")
        tmp.deleteRecursively(); tmp.mkdirs()
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, context, ASSET, tmp)) { tmp.deleteRecursively(); return false }
        dir(rootDir).deleteRecursively()
        val ok = File(tmp, "opt/dosbox").renameTo(dir(rootDir))
        tmp.deleteRecursively()
        return ok && isInstalled(context)
    }

    /**
     * Writes the program's DOSBox settings (drive C: = the program's folder, start the program,
     * close DOSBox when it ends) and returns the command line that starts it.
     */
    @JvmStatic
    fun prepare(rootDir: File, containerRootDir: File, programUnixPath: String, arguments: String, libraryPath: String): String {
        val program = File(programUnixPath)
        val conf = File(containerRootDir, "dosbox.conf")
        conf.writeText(config(program.parentFile!!.absolutePath, program.name, arguments))
        // Started through the runtime's own loader: the Ubuntu build expects it at /lib, which Android does not have.
        return File(rootDir, "lib/ld-linux-aarch64.so.1").path + " --library-path " + libraryPath + " " +
            File(dir(rootDir), "bin/dosbox").path + " -noconsole -conf " + conf.path
    }

    /** Library path for DOSBox: the runtime's own libraries first, DOSBox's extra ones after. */
    @JvmStatic
    fun libraryPath(rootDir: File, runtimeLibDir: String): String = runtimeLibDir + ":" + File(dir(rootDir), "lib").path

    /** DOSBox's configuration file for one program. Pure: unit-tested. */
    @JvmStatic
    fun config(programDir: String, programName: String, arguments: String): String {
        val dosName = programName.replace(Regex("[\\r\\n\"]"), "")
        val args = arguments.replace(Regex("[\\r\\n]"), " ").trim()
        return buildString {
            appendLine("[sdl]")
            appendLine("fullscreen=false")
            appendLine("output=surface")
            appendLine("autolock=false")
            appendLine("[dosbox]")
            appendLine("memsize=16")
            appendLine("[render]")
            appendLine("scaler=normal2x")
            appendLine("[cpu]")
            appendLine("cycles=auto")
            appendLine("[mixer]")
            appendLine("rate=44100")
            appendLine("[autoexec]")
            appendLine("@echo off")
            appendLine("mount c \"" + programDir.replace("\"", "") + "\"")
            appendLine("c:")
            appendLine(if (args.isEmpty()) dosName else "$dosName $args")
            appendLine("exit")
        }
    }
}
