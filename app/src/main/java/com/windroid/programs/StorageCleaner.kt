package com.windroid.programs

import java.io.File
import java.nio.file.Files

/**
 * Disk usage of program environments and the files in them that are safe to delete: Windows
 * temp folders and leftover copies of installers that already finished. Never touches the
 * user's documents, saved games or settings.
 */
object StorageCleaner {
    data class Usage(val total: Long, val cleanable: Long, val items: List<File>)

    /** Size of a file or folder, not following links (environments link to shared engine files). */
    fun sizeOf(file: File): Long {
        if (Files.isSymbolicLink(file.toPath())) return 0
        if (file.isFile) return file.length()
        return file.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }.sumOf { it.length() }
    }

    /** Temp folders of a Wine drive C: whose contents can go. */
    fun tempDirs(driveC: File): List<File> {
        val dirs = ArrayList<File>()
        dirs += File(driveC, "windows/temp")
        File(driveC, "users").listFiles()?.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }?.forEach { user ->
            dirs += File(user, "Temp")
            dirs += File(user, "AppData/Local/Temp")
            dirs += File(user, "Local Settings/Temp")
        }
        return dirs.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
    }

    /**
     * Installer copies Windroid made (C:\Programs\<name>\<installer>) for entries whose setup is
     * finished: the program now runs from where the installer put it. [inUse] are the files
     * programs in this environment start from; those are never offered.
     */
    fun leftoverInstallers(driveC: File, programs: List<Program>): List<File> {
        val inUse = programs.map { File(it.unixPath).absolutePath }.toSet()
        if (programs.any { it.setupPending }) return emptyList()
        val programsDir = File(driveC, "Programs")
        return programs.mapNotNull { p ->
            val name = p.originalName.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!name.endsWith(".exe", true) && !name.endsWith(".msi", true)) return@mapNotNull null
            programsDir.listFiles()?.asSequence()?.filter { it.isDirectory }
                ?.map { File(it, name.replace(Regex("[\\\\/:*?\"<>|]"), "_")) }
                ?.firstOrNull { it.isFile && it.absolutePath !in inUse && inUse.none { u -> u.startsWith(it.parentFile!!.absolutePath + File.separator) } }
        }.distinct()
    }

    /** Usage of one environment; [programs] are all programs that run in it. */
    fun usage(envRoot: File, programs: List<Program>): Usage {
        val driveC = File(envRoot, ".wine/drive_c")
        val temps = tempDirs(driveC).flatMap { it.listFiles()?.toList() ?: emptyList() }
        val items = temps + leftoverInstallers(driveC, programs)
        return Usage(total = sizeOf(envRoot), cleanable = items.sumOf { sizeOf(it) }, items = items)
    }

    /** Deletes [items]; returns the bytes freed. Files that cannot be deleted (in use) are skipped. */
    fun clean(items: List<File>): Long {
        var freed = 0L
        for (f in items) {
            val size = sizeOf(f)
            val ok = if (Files.isSymbolicLink(f.toPath())) f.delete() else f.deleteRecursively()
            if (ok) freed += size else freed += size - sizeOf(f).coerceAtMost(size)
        }
        return freed
    }
}
