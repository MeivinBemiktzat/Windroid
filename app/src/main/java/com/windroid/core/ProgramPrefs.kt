package com.windroid.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Windows version a program is told it runs on (Wine's HKCU\Software\Wine "Version"). */
enum class WindowsVersion(val wineValue: String) {
    DEFAULT(""),
    WIN11("win11"),
    WIN10("win10"),
    WIN81("win81"),
    WIN7("win7"),
    /** The environments are 64-bit (WoW64), so XP is the 64-bit edition. */
    XP("winxp64");

    companion object {
        fun fromId(id: String?): WindowsVersion = entries.firstOrNull { it.name == id } ?: DEFAULT
    }
}

/** How Wine loads one DLL: the program's own copy, Wine's, or not at all. */
enum class DllMode(val wine: String) {
    NATIVE_THEN_BUILTIN("n,b"),
    BUILTIN_THEN_NATIVE("b,n"),
    NATIVE("n"),
    BUILTIN("b"),
    DISABLED("d");

    companion object {
        fun fromWine(value: String): DllMode? = entries.firstOrNull { it.wine == value.trim().lowercase().replace(" ", "") }
    }
}

data class DllOverride(val name: String, val mode: DllMode)

/** Box64 tuning presets offered per program (ids from com.winlator.box64.Box64Preset). */
enum class Box64Choice(val presetId: String) {
    DEFAULT("PERFORMANCE"),
    BALANCED("INTERMEDIATE"),
    COMPATIBLE("CONSERVATIVE"),
    STABLE("STABILITY");

    companion object {
        fun fromId(id: String?): Box64Choice = entries.firstOrNull { it.name == id } ?: DEFAULT
    }
}

/**
 * Advanced per-program settings kept by Windroid outside Program (programs/<id>/advanced.json),
 * applied to the program's environment each time it starts (see engine/ProgramTweaks).
 */
data class ProgramPrefs(
    val windowsVersion: WindowsVersion = WindowsVersion.DEFAULT,
    val envVars: List<Pair<String, String>> = emptyList(),
    val dllOverrides: List<DllOverride> = emptyList(),
    /** 0 = all cores. */
    val cpuCores: Int = 0,
    val box64: Box64Choice = Box64Choice.DEFAULT,
    /** Daily time limit in minutes; 0 = no limit. */
    val dailyLimitMinutes: Int = 0,
    /** Starting the program asks for the app PIN. */
    val locked: Boolean = false,
) {
    val isDefault: Boolean get() = this == ProgramPrefs()

    fun toJson(): JSONObject = JSONObject().apply {
        put("windowsVersion", windowsVersion.name)
        put("envVars", JSONArray(envVars.map { JSONArray(listOf(it.first, it.second)) }))
        put("dllOverrides", JSONArray(dllOverrides.map { JSONObject().put("name", it.name).put("mode", it.mode.name) }))
        put("cpuCores", cpuCores)
        put("box64", box64.name)
        put("dailyLimitMinutes", dailyLimitMinutes)
        put("locked", locked)
    }

    companion object {
        const val MAX_LIMIT_MINUTES = 24 * 60

        fun fromJson(o: JSONObject) = ProgramPrefs(
            windowsVersion = WindowsVersion.fromId(o.optString("windowsVersion")),
            envVars = o.optJSONArray("envVars")?.let { a ->
                (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let { p -> p.optString(0) to p.optString(1) } }
                    .filter { isValidEnvName(it.first) && isValidEnvValue(it.second) }
            } ?: emptyList(),
            dllOverrides = o.optJSONArray("dllOverrides")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val d = a.optJSONObject(i) ?: return@mapNotNull null
                    val name = normalizeDllName(d.optString("name")) ?: return@mapNotNull null
                    DllOverride(name, runCatching { DllMode.valueOf(d.optString("mode")) }.getOrDefault(DllMode.NATIVE_THEN_BUILTIN))
                }
            } ?: emptyList(),
            cpuCores = o.optInt("cpuCores").coerceAtLeast(0),
            box64 = Box64Choice.fromId(o.optString("box64")),
            dailyLimitMinutes = o.optInt("dailyLimitMinutes").coerceIn(0, MAX_LIMIT_MINUTES),
            locked = o.optBoolean("locked"),
        )

        /** Names the engine sets itself; a program's list cannot replace them. */
        val RESERVED_ENV = setOf("WINEPREFIX", "WINEDLLOVERRIDES", "HOME", "PATH", "LD_LIBRARY_PATH", "LD_PRELOAD", "DISPLAY", "TMPDIR", "USER", "LC_ALL")

        /** The environment stores variables space-separated, so values cannot contain spaces. */
        fun isValidEnvValue(value: String): Boolean = value.length <= 512 && value.none { it.isWhitespace() }

        fun isValidEnvName(name: String): Boolean = name.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")) && name.uppercase() !in RESERVED_ENV

        /**
         * Parses "NAME=value" lines (empty lines and lines starting with # are skipped).
         * Returns the pairs and the 1-based numbers of lines that could not be used.
         */
        fun parseEnvLines(text: String): Pair<List<Pair<String, String>>, List<Int>> {
            val result = LinkedHashMap<String, String>()
            val bad = ArrayList<Int>()
            text.lines().forEachIndexed { i, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
                val eq = line.indexOf('=')
                val name = if (eq > 0) line.substring(0, eq).trim() else ""
                val value = if (eq > 0) line.substring(eq + 1).trim().removeSurrounding("\"") else ""
                if (!isValidEnvName(name) || !isValidEnvValue(value)) bad += i + 1 else result[name] = value
            }
            return result.toList() to bad
        }

        fun formatEnvLines(vars: List<Pair<String, String>>): String = vars.joinToString("\n") { "${it.first}=${it.second}" }

        /** "D3D9.DLL" -> "d3d9"; null if the name cannot be a DLL name. */
        fun normalizeDllName(raw: String): String? {
            val n = raw.trim().lowercase().removeSuffix(".dll").trim()
            return n.takeIf { it.matches(Regex("[a-z0-9_.\\-]{1,64}")) && !it.endsWith(".") }
        }

        /** Wine's WINEDLLOVERRIDES syntax: "d3d9=n,b;xinput1_3=b;foo=d". Empty when there is nothing. */
        fun wineDllOverrides(list: List<DllOverride>): String =
            list.distinctBy { it.name }.joinToString(";") { "${it.name}=${it.mode.wine}" }

        /** Parses WINEDLLOVERRIDES text back (used for import and tests). */
        fun parseWineDllOverrides(text: String): List<DllOverride> = text.split(';').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val mode = DllMode.fromWine(part.substring(eq + 1).ifBlank { "d" }) ?: return@mapNotNull null
            part.substring(0, eq).split(',').mapNotNull(::normalizeDllName).map { DllOverride(it, mode) }.firstOrNull()
        }

        /**
         * CPU list for a core limit: the highest-numbered cores (the fast ones on big.LITTLE phones).
         * Null means "all cores".
         */
        fun cpuList(cores: Int, total: Int): String? =
            if (cores <= 0 || total <= 0 || cores >= total) null else ((total - cores) until total).joinToString(",")

        private fun file(context: Context, programId: String) = File(context.filesDir, "programs/$programId/advanced.json")

        fun load(context: Context, programId: String): ProgramPrefs = runCatching {
            val f = file(context, programId)
            if (f.isFile) fromJson(JSONObject(f.readText())) else ProgramPrefs()
        }.getOrDefault(ProgramPrefs())

        fun save(context: Context, programId: String, prefs: ProgramPrefs) {
            val f = file(context, programId)
            if (prefs.isDefault) { f.delete(); return }
            f.parentFile?.mkdirs()
            val tmp = File(f.path + ".tmp")
            tmp.writeText(prefs.toJson().toString())
            if (!tmp.renameTo(f)) { f.writeText(prefs.toJson().toString()); tmp.delete() }
        }
    }
}
