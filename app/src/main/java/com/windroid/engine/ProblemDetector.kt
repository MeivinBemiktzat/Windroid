package com.windroid.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Recognises why a program failed, from Wine's error lines (WINEDEBUG err+module,err+mscoree) and
 * wdhelper's exit status, and turns it into a plain explanation with a fix the user can apply
 * (turn on a bundled component, or add a DLL file they have). Pure logic: unit-tested.
 */
object ProblemDetector {
    enum class Kind {
        /** A DLL is missing that a bundled component provides: [Problem.component] can be turned on. */
        COMPONENT_MISSING,
        /** A DLL is missing that Windroid does not ship (e.g. msvbvm60.dll): the user adds the file. */
        DLL_MISSING,
        /** .NET program without .NET support. */
        DOTNET_MISSING,
        /** The program file is damaged or for another kind of computer. */
        BAD_IMAGE,
        /** The program crashed. */
        CRASHED,
        /** A sub-installer that cannot work here was skipped (Edge WebView2): the program may need it. */
        SKIPPED_WEBVIEW2,
    }

    data class Problem(val kind: Kind, val dll: String? = null, val component: String? = null) {
        fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("dll", dll ?: "").put("component", component ?: "")
        companion object {
            fun fromJson(o: JSONObject) = runCatching {
                Problem(Kind.valueOf(o.getString("kind")), o.optString("dll").ifEmpty { null }, o.optString("component").ifEmpty { null })
            }.getOrNull()
        }
    }

    /** WINEDEBUG for normal runs: silent except the errors this detector understands. */
    const val WINEDEBUG = "-all,err+module,err+mscoree"

    /** DLL (lower case, without .dll) -> bundled component that provides it. */
    private val DLL_COMPONENTS: Map<String, String> = buildMap {
        listOf("msvcr80", "msvcp80", "msvcm80", "atl80", "vcomp").forEach { put(it, "vcrun2005") }
        listOf("quartz", "qedit", "qcap", "amstream", "qasf", "qdvd").forEach { put(it, "directshow") }
        listOf("dplayx", "dpnet", "dpwsockx", "dpmodemx", "dpnhpast", "dpnhupnp").forEach { put(it, "directplay") }
        put("mscoree", Components.DOTNET)
    }

    private val IMPORT_DLL = Regex("""err:module:import_dll\s+(?:Library|Loading library)\s+([^\s(]+)""", RegexOption.IGNORE_CASE)
    private val NOT_FOUND = Regex("""([A-Za-z0-9_.\-]+\.dll)\s+(?:\(which is needed by .*\)\s+)?not found""", RegexOption.IGNORE_CASE)

    /** The problem a single Wine output line reveals, or null. */
    fun parseLine(line: String): Problem? {
        if (line.contains("err:mscoree", true) && (line.contains("mono", true) || line.contains("runtime", true))) return Problem(Kind.DOTNET_MISSING, component = Components.DOTNET)
        val dll = IMPORT_DLL.find(line)?.groupValues?.get(1) ?: if (line.contains("err:module", true)) NOT_FOUND.find(line)?.groupValues?.get(1) else null
        if (dll != null) return forDll(dll)
        return null
    }

    fun forDll(dllName: String): Problem {
        val dll = dllName.substringAfterLast('\\').substringAfterLast('/').lowercase().removeSuffix(".dll")
        val component = DLL_COMPONENTS[dll]
        return when {
            component == Components.DOTNET -> Problem(Kind.DOTNET_MISSING, "$dll.dll", component)
            component != null -> Problem(Kind.COMPONENT_MISSING, "$dll.dll", component)
            else -> Problem(Kind.DLL_MISSING, "$dll.dll")
        }
    }

    /** Problems the helper's status shows (exit code, skipped sub-installers). */
    fun fromStatus(status: WdHelper.Status): List<Problem> {
        val result = ArrayList<Problem>()
        if (status.skipped.any { it.startsWith("microsoftedgewebview2", true) || it.startsWith("microsoftedge", true) }) result += Problem(Kind.SKIPPED_WEBVIEW2)
        when (status.exitCode) {
            0xC000007BL, 0xC0000142L -> result += Problem(Kind.BAD_IMAGE)
            0xC0000005L, 0xC0000409L, 0xC000001DL, 0xC0000096L, 0x80000003L -> result += Problem(Kind.CRASHED)
        }
        return result
    }

    /** Problems to report: the most useful first, no duplicates. A missing DLL explains a crash. */
    fun combine(problems: List<Problem>): List<Problem> {
        val unique = problems.distinct()
        val hasDllCause = unique.any { it.kind in setOf(Kind.COMPONENT_MISSING, Kind.DLL_MISSING, Kind.DOTNET_MISSING) }
        return unique.filterNot { hasDllCause && (it.kind == Kind.CRASHED || it.kind == Kind.BAD_IMAGE) }
            .sortedBy { it.kind.ordinal }.take(5)
    }

    // ------------------------------------------------------------------ last run report

    fun save(file: File, problems: List<Problem>) {
        if (problems.isEmpty()) { file.delete(); return }
        file.parentFile?.mkdirs()
        file.writeText(JSONObject().put("time", System.currentTimeMillis())
            .put("problems", JSONArray(problems.map { it.toJson() })).toString())
    }

    fun load(file: File): List<Problem> = runCatching {
        val a = JSONObject(file.readText()).getJSONArray("problems")
        (0 until a.length()).mapNotNull { Problem.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
}
