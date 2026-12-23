package com.windroid.programs

/**
 * Pure library logic (no Android): categories, sorting, searching and the small details shown on
 * program cards (relative "last used" time, "new" badge, names of copies). Unit-tested.
 */
object Library {
    /** Kind of program, detected from its analysis; the user can override it (LibraryPrefs). */
    enum class Category { GAME, OFFICE, TOOLS, INSTALLER, DOS, DOTNET, OTHER }

    enum class SortOrder { NAME, RECENT, MOST_USED, ADDED, SIZE }

    enum class ViewMode { LIST, GRID }

    /** How long a program counts as "recently added" (badge on its card). */
    const val NEW_BADGE_MS = 3L * 24 * 60 * 60 * 1000

    /** The search box appears from this many programs. */
    const val SEARCH_THRESHOLD = 5

    const val MAX_NAME = 60

    private val GAME_WORDS = Regex(
        "(?i)game|play|launcher|steam|gog|doom|quake|tetris|chess|solitaire|minesweeper|mahjong|racing|puzzle|arcade|" +
            "rpg|shooter|warcraft|starcraft|diablo|sims|civilization|heroes|dosbox|emulat|unity|unreal|engine|" +
            "משחק|שחמט|סוליטר",
    )
    private val OFFICE_WORDS = Regex(
        "(?i)office|word|excel|powerpoint|outlook|writer|calc|impress|notepad|editor|pdf|reader|acrobat|accounting|" +
            "invoice|spreadsheet|document|text|mail|calendar|dictionary|translat|study|bible|torah|" +
            "חשבונית|הנהלת|מעבד|תמלילים|מסמך|מילון|תורה|בר.?אילן|פסקים",
    )
    private val TOOLS_WORDS = Regex(
        "(?i)tool|util|zip|rar|7z|archiv|backup|clean|tweak|manager|monitor|viewer|explorer|commander|terminal|" +
            "console|ftp|ssh|putty|hex|disk|recover|convert|driver|config|setting|paint|image|photo|audio|video|player|media",
    )
    private val GAME_IMPORTS = Regex("(?i)^(d3d\\d*|d3dx\\d.*|ddraw|dinput\\d*|xinput.*|dsound|opengl32|vulkan-1|xaudio.*|x3daudio.*|steam_api.*|sdl\\d?|binkw32|openal32|fmod.*|dplay.*|dpnet)\\.dll$")

    /**
     * Detects the category of a program. [imports] are the DLLs it uses (from PeAnalyzer) when
     * known; without them, names and the stored flags are used.
     */
    fun detect(program: Program, imports: List<String> = emptyList()): Category {
        if (program.setupPending) return Category.INSTALLER
        if (program.isDos) return Category.DOS
        val text = listOfNotNull(program.name, program.originalName, program.windowsPath, program.publisher).joinToString(" ")
        val gameImports = imports.count { GAME_IMPORTS.matches(it) }
        if (gameImports >= 2 || imports.any { it.startsWith("steam_api", true) || it.startsWith("dinput", true) || it.startsWith("xinput", true) }) return Category.GAME
        if (GAME_WORDS.containsMatchIn(text) || "directplay" in program.components) return Category.GAME
        if (OFFICE_WORDS.containsMatchIn(text)) return Category.OFFICE
        if (TOOLS_WORDS.containsMatchIn(text) || program.isConsole) return Category.TOOLS
        if (program.isDotNet) return Category.DOTNET
        if (gameImports >= 1) return Category.GAME
        return Category.OTHER
    }

    /** True if every word of [query] appears in the program's name, publisher or file name. */
    fun matches(program: Program, query: String, note: String = ""): Boolean {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val hay = normalize(listOfNotNull(program.name, program.publisher, program.originalName, program.version, note).joinToString(" "))
        return words.all { it in hay }
    }

    /** Lower case, Hebrew final letters folded, punctuation turned into spaces. */
    fun normalize(s: String): String = buildString(s.length) {
        for (c in s.lowercase()) append(
            when (c) {
                'ך' -> 'כ'; 'ם' -> 'מ'; 'ן' -> 'נ'; 'ף' -> 'פ'; 'ץ' -> 'צ'
                '-', '_', '.', ',', '(', ')', '[', ']', '\\', '/' -> ' '
                else -> c
            },
        )
    }

    /**
     * Sorts programs; [sizes] gives the disk size of each program id when known (SIZE order).
     * Ties are broken by name, so the order is stable.
     */
    fun sort(programs: List<Program>, order: SortOrder, sizes: Map<String, Long> = emptyMap()): List<Program> {
        val byName = compareBy<Program> { normalize(it.name) }.thenBy { it.id }
        val cmp: Comparator<Program> = when (order) {
            SortOrder.NAME -> byName
            SortOrder.RECENT -> compareByDescending<Program> { it.lastLaunchedAt }.then(byName)
            SortOrder.MOST_USED -> compareByDescending<Program> { it.launchCount }.thenByDescending { it.lastLaunchedAt }.then(byName)
            SortOrder.ADDED -> compareByDescending<Program> { it.addedAt }.then(byName)
            SortOrder.SIZE -> compareByDescending<Program> { sizes[it.id] ?: it.sizeBytes }.then(byName)
        }
        return programs.sortedWith(cmp)
    }

    /** The [count] most recently used programs (never-run ones excluded). */
    fun recent(programs: List<Program>, count: Int): List<Program> =
        programs.filter { it.lastLaunchedAt > 0 }.sortedByDescending { it.lastLaunchedAt }.take(count)

    fun isNew(program: Program, now: Long): Boolean =
        program.addedAt > 0 && now - program.addedAt in 0 until NEW_BADGE_MS && program.launchCount == 0

    /** How long ago something happened, in buckets the UI turns into words ("5 minutes ago"). */
    sealed class Ago {
        object Never : Ago()
        object JustNow : Ago()
        data class Minutes(val n: Int) : Ago()
        data class Hours(val n: Int) : Ago()
        object Yesterday : Ago()
        data class Days(val n: Int) : Ago()
        data class Weeks(val n: Int) : Ago()
        data class Months(val n: Int) : Ago()
        object LongAgo : Ago()
    }

    fun ago(time: Long, now: Long): Ago {
        if (time <= 0) return Ago.Never
        val d = (now - time).coerceAtLeast(0)
        val min = d / 60_000
        val hours = min / 60
        val days = hours / 24
        return when {
            min < 1 -> Ago.JustNow
            min < 60 -> Ago.Minutes(min.toInt())
            hours < 24 -> Ago.Hours(hours.toInt())
            days < 2 -> Ago.Yesterday
            days < 7 -> Ago.Days(days.toInt())
            days < 30 -> Ago.Weeks((days / 7).toInt())
            days < 365 -> Ago.Months((days / 30).toInt().coerceAtLeast(1))
            else -> Ago.LongAgo
        }
    }

    /** Problem with a name the user typed, or null if it is fine. */
    enum class NameProblem { EMPTY, TOO_LONG, TAKEN }

    fun checkName(name: String, others: List<Program>, selfId: String? = null): NameProblem? {
        val t = name.trim()
        return when {
            t.isEmpty() -> NameProblem.EMPTY
            t.length > MAX_NAME -> NameProblem.TOO_LONG
            others.any { it.id != selfId && it.name.trim().equals(t, ignoreCase = true) } -> NameProblem.TAKEN
            else -> null
        }
    }

    /** A name for a copy that no program has yet: "Name (2)", "Name (3)"... */
    fun copyName(name: String, taken: Collection<String>): String {
        val base = name.trim().replace(Regex("\\s*\\(\\d+\\)$"), "").ifEmpty { "Program" }
        val lower = taken.map { it.trim().lowercase() }.toSet()
        var n = 2
        while (true) {
            val suffix = " ($n)"
            val candidate = base.take(MAX_NAME - suffix.length) + suffix
            if (candidate.lowercase() !in lower) return candidate
            n++
        }
    }
}
