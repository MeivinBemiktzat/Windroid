package com.windroid.programs

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Library data that belongs to the user, not to the engine: favorites, notes, categories (the
 * detected one and the user's choice), plus how the home screen is shown (sort, list/grid, hints
 * already dismissed). One small JSON file next to programs.json, written atomically.
 */
class LibraryPrefs(private val baseDir: File) {
    data class Entry(
        val favorite: Boolean = false,
        val note: String = "",
        /** Detected when the program was added (from its analysis). */
        val detected: Library.Category? = null,
        /** Chosen by the user; wins over [detected]. */
        val category: Library.Category? = null,
    ) {
        val isEmpty get() = !favorite && note.isEmpty() && detected == null && category == null

        fun toJson(): JSONObject = JSONObject().apply {
            if (favorite) put("favorite", true)
            if (note.isNotEmpty()) put("note", note)
            detected?.let { put("detected", it.name) }
            category?.let { put("category", it.name) }
        }

        companion object {
            fun fromJson(o: JSONObject) = Entry(
                favorite = o.optBoolean("favorite"),
                note = o.optString("note", ""),
                detected = o.optString("detected").let { n -> Library.Category.entries.firstOrNull { it.name == n } },
                category = o.optString("category").let { n -> Library.Category.entries.firstOrNull { it.name == n } },
            )
        }
    }

    data class Snapshot(
        val entries: Map<String, Entry> = emptyMap(),
        val sort: Library.SortOrder = Library.SortOrder.NAME,
        val view: Library.ViewMode = Library.ViewMode.LIST,
        val dismissedHints: Set<String> = emptySet(),
    ) {
        fun entry(id: String) = entries[id] ?: Entry()

        /** The category shown for [program]: the user's choice, else the detected one, else by name. */
        fun category(program: Program): Library.Category =
            entries[program.id]?.category
                ?: if (program.setupPending) Library.Category.INSTALLER
                else entries[program.id]?.detected?.takeIf { it != Library.Category.INSTALLER } ?: Library.detect(program)

        fun toJson(): JSONObject = JSONObject().apply {
            put("sort", sort.name)
            put("view", view.name)
            put("dismissedHints", JSONArray(dismissedHints.sorted()))
            put("programs", JSONObject().apply { entries.forEach { (id, e) -> if (!e.isEmpty) put(id, e.toJson()) } })
        }

        companion object {
            fun fromJson(o: JSONObject): Snapshot {
                val programs = o.optJSONObject("programs")
                val entries = HashMap<String, Entry>()
                programs?.keys()?.forEach { id -> programs.optJSONObject(id)?.let { entries[id] = Entry.fromJson(it) } }
                val hints = o.optJSONArray("dismissedHints")
                return Snapshot(
                    entries = entries,
                    sort = o.optString("sort").let { n -> Library.SortOrder.entries.firstOrNull { it.name == n } } ?: Library.SortOrder.NAME,
                    view = o.optString("view").let { n -> Library.ViewMode.entries.firstOrNull { it.name == n } } ?: Library.ViewMode.LIST,
                    dismissedHints = hints?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() }.toSet() } ?: emptySet(),
                )
            }
        }
    }

    private val file = File(baseDir, "library.json")
    private val lock = Any()

    fun load(): Snapshot = synchronized(lock) {
        if (!file.isFile) return Snapshot()
        runCatching { Snapshot.fromJson(JSONObject(file.readText())) }.getOrDefault(Snapshot())
    }

    fun update(change: (Snapshot) -> Snapshot): Snapshot = synchronized(lock) {
        val next = change(load())
        write(next)
        next
    }

    fun updateEntry(id: String, change: (Entry) -> Entry): Snapshot = update { s ->
        val e = change(s.entry(id))
        s.copy(entries = if (e.isEmpty) s.entries - id else s.entries + (id to e))
    }

    fun remove(id: String) = update { it.copy(entries = it.entries - id) }

    private fun write(s: Snapshot) {
        baseDir.mkdirs()
        val tmp = File(baseDir, "library.json.tmp")
        tmp.writeText(s.toJson().toString(2))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
