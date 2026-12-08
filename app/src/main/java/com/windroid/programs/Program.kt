package com.windroid.programs

import org.json.JSONObject

/** A named way to start the program with its own arguments (e.g. open a certain file). */
data class LaunchPreset(val id: String, val name: String, val arguments: String) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("arguments", arguments)
    companion object {
        fun fromJson(o: JSONObject) = LaunchPreset(o.optString("id").ifEmpty { Program.newId() }, o.optString("name"), o.optString("arguments"))
    }
}

/** How graphics are configured for a program. AUTO picks from the device; LITE favours weak devices. */
enum class GraphicsMode { AUTO, LITE, PERFORMANCE }

/**
 * A Windows program in the Windroid library. Each program owns a separate Wine environment
 * (prefix, registry, settings, data); [containerId] links to it. The original file the user picked
 * is never modified: it is copied into the environment and run from there.
 */
data class Program(
    val id: String,
    val name: String,
    /** Windows path inside the program's environment, e.g. C:\Programs\Notepad2\Notepad2.exe */
    val windowsPath: String,
    /** Unix path of the executable inside the environment. */
    val unixPath: String,
    val originalName: String,
    val arch: PeArch,
    val isDotNet: Boolean,
    val isConsole: Boolean,
    val containerId: Int,
    val addedAt: Long,
    val lastLaunchedAt: Long = 0,
    val launchCount: Int = 0,
    val arguments: String = "",
    val screenSize: String = "native",
    val graphicsMode: GraphicsMode = GraphicsMode.AUTO,
    val hebrewLocale: Boolean = true,
    val publisher: String? = null,
    val version: String? = null,
    val sizeBytes: Long = 0,
    /** True once the user confirmed running a program from an unknown source. */
    val trustConfirmed: Boolean = false,
    /** The entry is an installer: after it ran, the user picks the installed program (InstalledPrograms). */
    val setupPending: Boolean = false,
    /** Windows larger than the screen are moved/shrunk into it (wdhelper -fit). */
    val fitWindows: Boolean = true,
    /** The main window is maximized when it opens, if it can be resized (wdhelper -max). */
    val maximizeWindow: Boolean = true,
    /** Optional Windows components turned on for this program (see Components). */
    val components: Set<String> = emptySet(),
    /** Extra ways to start the program, each with its own arguments; also offered as app shortcuts. */
    val presets: List<LaunchPreset> = emptyList(),
    /** File extensions (without the dot) this program opens from Android's "Open with". */
    val fileTypes: List<String> = emptyList(),
    /** Floating key buttons shown over the program, e.g. "Ctrl+S" (see KeyCombo). */
    val keyButtons: List<String> = emptyList(),
    /** Compatibility profile applied when the program was added (CompatProfiles), if any. */
    val profileId: String? = null,
    /** Screen orientation while it runs: landscape, portrait or auto (follows the phone). */
    val orientation: String = ORIENTATION_LANDSCAPE,
    /** What a game controller does: xinput (a Windows controller), mouse (stick = mouse) or keys (arrows/Enter/Esc). */
    val gamepadMode: String = GAMEPAD_XINPUT,
    /** A DOS program: runs in DOSBox instead of Wine. */
    val isDos: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("windowsPath", windowsPath); put("unixPath", unixPath)
        put("originalName", originalName); put("arch", arch.name); put("isDotNet", isDotNet); put("isConsole", isConsole)
        put("containerId", containerId); put("addedAt", addedAt); put("lastLaunchedAt", lastLaunchedAt)
        put("launchCount", launchCount); put("arguments", arguments); put("screenSize", screenSize)
        put("graphicsMode", graphicsMode.name); put("hebrewLocale", hebrewLocale)
        publisher?.let { put("publisher", it) }; version?.let { put("version", it) }
        put("sizeBytes", sizeBytes); put("trustConfirmed", trustConfirmed); put("setupPending", setupPending)
        put("fitWindows", fitWindows); put("maximizeWindow", maximizeWindow)
        put("components", org.json.JSONArray(components.sorted()))
        put("presets", org.json.JSONArray(presets.map { it.toJson() }))
        put("fileTypes", org.json.JSONArray(fileTypes))
        put("keyButtons", org.json.JSONArray(keyButtons))
        profileId?.let { put("profileId", it) }
        put("orientation", orientation); put("gamepadMode", gamepadMode); put("isDos", isDos)
    }

    companion object {
        private val ID_PATTERN = Regex("[0-9a-f]{12}")
        const val ORIENTATION_LANDSCAPE = "landscape"
        const val ORIENTATION_PORTRAIT = "portrait"
        const val ORIENTATION_AUTO = "auto"
        val ORIENTATIONS = listOf(ORIENTATION_LANDSCAPE, ORIENTATION_PORTRAIT, ORIENTATION_AUTO)
        const val GAMEPAD_XINPUT = "xinput"
        const val GAMEPAD_MOUSE = "mouse"
        const val GAMEPAD_KEYS = "keys"
        val GAMEPAD_MODES = listOf(GAMEPAD_XINPUT, GAMEPAD_MOUSE, GAMEPAD_KEYS)

        fun isValidId(id: String) = ID_PATTERN.matches(id)

        fun newId(): String {
            val random = java.security.SecureRandom()
            return (1..12).joinToString("") { "0123456789abcdef"[random.nextInt(16)].toString() }
        }

        fun fromJson(o: JSONObject) = Program(
            id = o.getString("id"),
            name = o.getString("name"),
            windowsPath = o.getString("windowsPath"),
            unixPath = o.getString("unixPath"),
            originalName = o.optString("originalName", ""),
            arch = runCatching { PeArch.valueOf(o.getString("arch")) }.getOrDefault(PeArch.UNKNOWN),
            isDotNet = o.optBoolean("isDotNet"),
            isConsole = o.optBoolean("isConsole"),
            containerId = o.getInt("containerId"),
            addedAt = o.optLong("addedAt"),
            lastLaunchedAt = o.optLong("lastLaunchedAt"),
            launchCount = o.optInt("launchCount"),
            arguments = o.optString("arguments", ""),
            screenSize = o.optString("screenSize", "native"),
            graphicsMode = runCatching { GraphicsMode.valueOf(o.getString("graphicsMode")) }.getOrDefault(GraphicsMode.AUTO),
            hebrewLocale = o.optBoolean("hebrewLocale", true),
            publisher = o.optString("publisher").ifEmpty { null },
            version = o.optString("version").ifEmpty { null },
            sizeBytes = o.optLong("sizeBytes"),
            trustConfirmed = o.optBoolean("trustConfirmed"),
            setupPending = o.optBoolean("setupPending"),
            fitWindows = o.optBoolean("fitWindows", true),
            maximizeWindow = o.optBoolean("maximizeWindow", true),
            components = strings(o, "components").toSet(),
            presets = o.optJSONArray("presets")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(LaunchPreset::fromJson) } } ?: emptyList(),
            fileTypes = strings(o, "fileTypes"),
            keyButtons = strings(o, "keyButtons"),
            profileId = o.optString("profileId").ifEmpty { null },
            orientation = o.optString("orientation", ORIENTATION_LANDSCAPE).takeIf { it in ORIENTATIONS } ?: ORIENTATION_LANDSCAPE,
            gamepadMode = o.optString("gamepadMode", GAMEPAD_XINPUT).takeIf { it in GAMEPAD_MODES } ?: GAMEPAD_XINPUT,
            isDos = o.optBoolean("isDos"),
        )

        private fun strings(o: JSONObject, key: String): List<String> =
            o.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotEmpty() } } ?: emptyList()
    }
}
