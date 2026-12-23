package com.windroid.programs

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ready-made settings for known programs and kinds of programs (assets/windroid/compat_profiles.json),
 * applied automatically when a program is added: matched by file name, product name words, imports
 * (e.g. an old DirectDraw game) or .NET. Every setting stays editable on the program's page.
 */
class CompatProfiles(json: String) {
    data class Profile(
        val id: String,
        val title: String,
        val files: List<Regex>,
        val words: List<String>,
        val imports: List<String>,
        val dotnet: Boolean,
        val settings: JSONObject,
    )

    val profiles: List<Profile> = JSONObject(json).getJSONArray("profiles").let { a ->
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val m = o.optJSONObject("match") ?: JSONObject()
            Profile(
                id = o.getString("id"),
                title = o.optString("title", o.getString("id")),
                files = strings(m.optJSONArray("files")).map { glob(it) },
                words = strings(m.optJSONArray("words")).map { it.lowercase() },
                imports = strings(m.optJSONArray("imports")).map { it.lowercase() },
                dotnet = m.optBoolean("dotnet"),
                settings = o.optJSONObject("settings") ?: JSONObject(),
            )
        }
    }

    /** Profiles that fit the file, most specific (file name) first. */
    fun match(fileName: String, info: PeInfo): List<Profile> {
        val name = fileName.lowercase()
        val product = listOfNotNull(info.productName, info.fileDescription, info.companyName).joinToString(" ").lowercase()
        val byFile = profiles.filter { p -> p.files.any { it.matches(name) } }
        val byWords = profiles.filter { p -> p.words.any { w -> product.contains(w) || name.contains(w) } }
        val byKind = profiles.filter { p ->
            (p.dotnet && info.isDotNet) || p.imports.any { it in info.imports.map(String::lowercase) }
        }
        return (byFile + byWords + byKind).distinctBy { it.id }
    }

    /** [program] with the settings of [matched] applied; earlier profiles win on conflicts. */
    fun apply(program: Program, matched: List<Profile>): Program {
        var p = program
        for (profile in matched.reversed()) {
            val s = profile.settings
            if (s.has("graphicsMode")) runCatching { GraphicsMode.valueOf(s.getString("graphicsMode")) }.getOrNull()?.let { p = p.copy(graphicsMode = it) }
            if (s.has("screenSize")) p = p.copy(screenSize = s.getString("screenSize"))
            if (s.has("hebrewLocale")) p = p.copy(hebrewLocale = s.getBoolean("hebrewLocale"))
            if (s.has("fitWindows")) p = p.copy(fitWindows = s.getBoolean("fitWindows"))
            if (s.has("maximizeWindow")) p = p.copy(maximizeWindow = s.getBoolean("maximizeWindow"))
            if (s.has("arguments")) p = p.copy(arguments = s.getString("arguments"))
            if (s.has("components")) p = p.copy(components = p.components + strings(s.getJSONArray("components")))
            if (s.has("fileTypes")) p = p.copy(fileTypes = (p.fileTypes + strings(s.getJSONArray("fileTypes"))).distinct())
            if (s.has("keyButtons")) p = p.copy(keyButtons = (p.keyButtons + strings(s.getJSONArray("keyButtons"))).distinct())
            if (s.has("orientation")) p = p.copy(orientation = s.getString("orientation"))
            if (s.has("gamepadMode")) p = p.copy(gamepadMode = s.getString("gamepadMode"))
        }
        return p.copy(profileId = matched.firstOrNull()?.id ?: p.profileId)
    }

    companion object {
        private const val ASSET = "windroid/compat_profiles.json"

        fun load(context: Context): CompatProfiles =
            CompatProfiles(context.assets.open(ASSET).use { it.readBytes().toString(Charsets.UTF_8) })

        private fun strings(a: JSONArray?): List<String> =
            if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }

        private fun glob(pattern: String) =
            Regex(pattern.lowercase().split('*').joinToString(".*") { Regex.escape(it) })
    }
}
