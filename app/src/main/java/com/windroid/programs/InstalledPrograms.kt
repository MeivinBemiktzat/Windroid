package com.windroid.programs

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * After an installer ran in a program's environment, finds what it installed: the targets of the
 * shortcuts it created (Start Menu, Desktop) first, then other EXE files in the usual install
 * folders. Used to turn an "installer" entry into the installed program.
 */
object InstalledPrograms {
    data class Candidate(
        /** Name to show: the shortcut's name, else the file name without .exe. */
        val label: String,
        val file: File,
        /** Windows path, e.g. C:\Program Files\Agron\Agron.exe */
        val windowsPath: String,
        val fromShortcut: Boolean,
    )

    private const val MAX_RESULTS = 40
    private val NOT_A_PROGRAM = Regex("^(unins|uninst|uninstall|setup|install|update|updater|crash|vcredist|dotnet|dxsetup|ndp)", RegexOption.IGNORE_CASE)

    /** [driveC] is the environment's drive_c; [exclude] is the installer itself. */
    fun find(driveC: File, exclude: File?): List<Candidate> {
        val seen = HashSet<String>()
        val result = ArrayList<Candidate>()
        fun add(c: Candidate) {
            val key = c.file.absolutePath.lowercase()
            if (c.file.isFile && key != exclude?.absolutePath?.lowercase() && seen.add(key)) result += c
        }

        // 1. Shortcuts the installer created.
        shortcutDirs(driveC).forEach { dir ->
            dir.walkTopDown().maxDepth(4).filter { it.isFile && it.name.endsWith(".lnk", true) }.forEach { lnk ->
                val target = runCatching { lnkTarget(lnk.readBytes()) }.getOrNull() ?: return@forEach
                if (!target.endsWith(".exe", true)) return@forEach
                val file = toUnix(driveC, target) ?: return@forEach
                if (NOT_A_PROGRAM.containsMatchIn(file.name)) return@forEach
                add(Candidate(lnk.name.dropLast(4), file, normalize(target), fromShortcut = true))
            }
        }

        // 2. EXE files in the usual install folders, larger first (the main program is rarely the smallest).
        val roots = listOf("Program Files", "Program Files (x86)", "Programs").map { File(driveC, it) } +
            (File(driveC, "users").listFiles()?.map { File(it, "AppData/Local/Programs") } ?: emptyList())
        roots.filter { it.isDirectory }.flatMap { root ->
            root.walkTopDown().maxDepth(5)
                .onEnter { d -> !d.name.equals("Common Files", true) && !d.name.equals("Windows NT", true) && !d.name.equals("Internet Explorer", true) && !d.name.equals("Windows Media Player", true) }
                .filter { it.isFile && it.name.endsWith(".exe", true) && !NOT_A_PROGRAM.containsMatchIn(it.name) }
                .toList()
        }.sortedByDescending { it.length() }.forEach { f ->
            val rel = f.relativeTo(driveC).path.replace('/', '\\')
            add(Candidate(f.nameWithoutExtension, f, "C:\\$rel", fromShortcut = false))
        }
        return result.take(MAX_RESULTS)
    }

    private fun shortcutDirs(driveC: File): List<File> {
        val dirs = mutableListOf(File(driveC, "ProgramData/Microsoft/Windows/Start Menu/Programs"), File(driveC, "users/Public/Desktop"))
        File(driveC, "users").listFiles()?.forEach { u ->
            dirs += File(u, "AppData/Roaming/Microsoft/Windows/Start Menu/Programs")
            dirs += File(u, "Desktop")
        }
        return dirs.filter { it.isDirectory }
    }

    private fun normalize(windowsPath: String) = windowsPath.replace('/', '\\')

    /** C:\... inside the environment, matched case-insensitively like Windows does. */
    fun toUnix(driveC: File, windowsPath: String): File? {
        val p = normalize(windowsPath)
        if (p.length < 3 || !p.substring(0, 2).equals("C:", true)) return null
        var f = driveC
        for (part in p.substring(3).split('\\').filter { it.isNotEmpty() }) {
            if (part == "..") return null
            f = File(f, part).takeIf { it.exists() } ?: f.listFiles()?.firstOrNull { it.name.equals(part, true) } ?: return null
        }
        return f
    }

    /**
     * Target path of a Windows shortcut (.lnk, MS-SHLLINK): LinkInfo's local base path, Unicode
     * when present. Returns null for shortcuts without a local file target.
     */
    fun lnkTarget(data: ByteArray): String? {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (data.size < 0x4C || b.getInt(0) != 0x4C) return null
        val flags = b.getInt(0x14)
        var pos = 0x4C
        if (flags and 0x1 != 0) pos += 2 + (b.getShort(pos).toInt() and 0xFFFF)     // HasLinkTargetIDList
        if (flags and 0x2 == 0 || pos + 0x1C > data.size) return null               // HasLinkInfo
        val infoSize = b.getInt(pos)
        val headerSize = b.getInt(pos + 4)
        val infoFlags = b.getInt(pos + 8)
        if (infoFlags and 0x1 == 0 || infoSize <= 0 || pos + infoSize > data.size) return null // VolumeIDAndLocalBasePath
        if (headerSize >= 0x24) {
            val uOff = b.getInt(pos + 0x1C)
            if (uOff > 0 && pos + uOff < data.size) {
                val sb = StringBuilder(); var i = pos + uOff
                while (i + 1 < data.size) { val c = b.getChar(i); if (c == '\u0000') break; sb.append(c); i += 2 }
                if (sb.isNotEmpty()) return sb.toString()
            }
        }
        val off = b.getInt(pos + 0x10)
        var end = pos + off
        while (end < data.size && data[end] != 0.toByte()) end++
        return String(data, pos + off, end - pos - off, charset("windows-1255")).ifEmpty { null }
    }
}
