package com.windroid.programs

import org.json.JSONArray
import java.io.File

/**
 * The program library, stored as one JSON file in app-private storage (atomic writes).
 * Icons live next to it as programs/<id>/icon.png.
 */
class ProgramRepository(private val baseDir: File) {
    private val file = File(baseDir, "programs.json")
    private val lock = Any()

    fun all(): List<Program> = synchronized(lock) {
        if (!file.isFile) return emptyList()
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { return emptyList() }
        (0 until array.length()).mapNotNull { runCatching { Program.fromJson(array.getJSONObject(it)) }.getOrNull() }
    }

    fun get(id: String): Program? = all().firstOrNull { it.id == id }

    fun put(program: Program) = synchronized(lock) {
        val list = all().filter { it.id != program.id } + program
        write(list)
    }

    fun update(id: String, change: (Program) -> Program): Program? = synchronized(lock) {
        val current = get(id) ?: return null
        val updated = change(current)
        put(updated)
        updated
    }

    fun remove(id: String) = synchronized(lock) {
        write(all().filter { it.id != id })
        programDir(id).deleteRecursively()
    }

    fun programDir(id: String): File {
        require(Program.isValidId(id))
        return File(baseDir, id)
    }

    fun iconFile(id: String) = File(programDir(id), "icon.png")

    private fun write(list: List<Program>) {
        baseDir.mkdirs()
        val array = JSONArray()
        list.sortedBy { it.addedAt }.forEach { array.put(it.toJson()) }
        val tmp = File(baseDir, "programs.json.tmp")
        tmp.writeText(array.toString(2))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
