package com.windroid.engine

import android.content.Context
import java.io.File

/**
 * wdhelper.exe (runtime/helper/wdhelper.c): Windroid's companion inside each program environment.
 * Programs are started through it, so it can fit windows to the screen, maximize the main window
 * and end sub-installers that never finish under Wine. It leaves a status file the app reads after
 * the session (exit code, skipped sub-installers).
 */
object WdHelper {
    private const val ASSET = "windroid/wdhelper.exe"
    const val WINDOWS_PATH = "C:\\windows\\wdhelper.exe"
    const val STATUS_WINDOWS_PATH = "C:\\windows\\temp\\wdhelper.status"

    /** Copies the helper into the environment when missing or changed (cheap: compares sizes and a hash). */
    @JvmStatic
    fun install(context: Context, containerRootDir: File) {
        statusFile(containerRootDir).delete()
        val target = File(containerRootDir, ".wine/drive_c/windows/wdhelper.exe")
        File(containerRootDir, ".wine/drive_c/windows/temp").mkdirs()
        copyAsset(context, ASSET, target)
        // Wine's powershell.exe stub answers "yes" to every check; installers of Electron apps then
        // believe the app is running and never finish. Windroid's stand-in answers truthfully.
        for ((asset, dir) in POWERSHELL) {
            copyAsset(context, asset, File(containerRootDir, ".wine/drive_c/windows/$dir/WindowsPowerShell/v1.0/powershell.exe"))
        }
    }

    private val POWERSHELL = listOf("windroid/wdpowershell-x64.exe" to "system32", "windroid/wdpowershell-x86.exe" to "syswow64")

    private fun copyAsset(context: Context, asset: String, target: File) {
        val bytes = runCatching { context.assets.open(asset).use { it.readBytes() } }.getOrNull() ?: return
        if (target.isFile && target.length() == bytes.size.toLong() && target.readBytes().contentEquals(bytes)) return
        target.parentFile?.mkdirs()
        runCatching { target.writeBytes(bytes) }
    }

    fun statusFile(containerRootDir: File) = File(containerRootDir, ".wine/drive_c/windows/temp/wdhelper.status")

    /**
     * winhandler.exe arguments that start [target] (a full Windows path, or "msiexec.exe") through
     * the helper. [targetArgs] is appended as-is. Quoting follows XServerDisplayActivity's command line.
     */
    @JvmStatic
    fun command(workDirEscaped: String, target: String, targetArgs: String, fit: Boolean, maximize: Boolean): String {
        val sb = StringBuilder("/dir ").append(workDirEscaped).append(" \"").append(WINDOWS_PATH).append('"')
        if (fit) sb.append(" -fit")
        if (maximize) sb.append(" -max")
        sb.append(" -status \"").append(STATUS_WINDOWS_PATH).append('"')
        sb.append(" -- \"").append(target).append('"')
        if (targetArgs.isNotBlank()) sb.append(' ').append(targetArgs.trim())
        return sb.toString()
    }

    /** What the helper reported about the last session. */
    data class Status(val exitCode: Long?, val skipped: List<String>, val startFailed: Boolean)

    fun readStatus(containerRootDir: File): Status? {
        val f = statusFile(containerRootDir)
        if (!f.isFile) return null
        return parseStatus(f.readText())
    }

    fun parseStatus(text: String): Status {
        var exit: Long? = null
        val skipped = mutableListOf<String>()
        var startFailed = false
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("exit=") -> exit = line.removePrefix("exit=").removePrefix("0x").toLongOrNull(16)
                line.startsWith("skipped=") -> line.removePrefix("skipped=").takeIf { it.isNotEmpty() && it !in skipped }?.let { skipped += it }
                line.startsWith("startfail=") -> startFailed = true
            }
        }
        return Status(exit, skipped, startFailed)
    }
}
