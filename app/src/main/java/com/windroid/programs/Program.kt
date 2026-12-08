package com.windroid.programs

import org.json.JSONObject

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
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("name", name); put("windowsPath", windowsPath); put("unixPath", unixPath)
        put("originalName", originalName); put("arch", arch.name); put("isDotNet", isDotNet); put("isConsole", isConsole)
        put("containerId", containerId); put("addedAt", addedAt); put("lastLaunchedAt", lastLaunchedAt)
        put("launchCount", launchCount); put("arguments", arguments); put("screenSize", screenSize)
        put("graphicsMode", graphicsMode.name); put("hebrewLocale", hebrewLocale)
        publisher?.let { put("publisher", it) }; version?.let { put("version", it) }
        put("sizeBytes", sizeBytes); put("trustConfirmed", trustConfirmed); put("setupPending", setupPending)
    }

    companion object {
        private val ID_PATTERN = Regex("[0-9a-f]{12}")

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
        )
    }
}
