package com.windroid.engine

import java.io.File

/**
 * Makes Hebrew readable in every Windows program. Some fonts an old or new program may ask for
 * have no Hebrew letters, and Wine then draws boxes/bars ("gibberish"):
 *  - Wine's bitmap fonts behind "System", "MS Sans Serif", "Courier", "Small Fonts" (the default
 *    fonts of older programs, Delphi/VB6 forms, dialogs without a font);
 *  - Tahoma (Wine's default UI font);
 *  - TrueType fonts in the environment template without Hebrew (Verdana, Georgia, Trebuchet...).
 * Real Windows covers these by font fallback; here they are removed and their names replaced by
 * the Liberation fonts (OFL, with Hebrew) through Software\Wine\Fonts\Replacements.
 * Verified on the ARM64 engine with tests/exe/wdfonts.c (draws Hebrew in each font).
 * Mirrored in tests/engine/setup_runtime.sh and runtime/reg/windroid-defaults.reg.
 */
object HebrewFonts {
    /** File name prefixes in <rootfs>/opt/wine/share/wine/fonts (all code pages of each bitmap font). */
    private val RUNTIME_PREFIXES = listOf("tahoma", "vgasys", "vgas1", "vgas8", "cvgasys", "hvgasys", "jvgasys", "svgasys",
                                          "sserif", "ssee", "ssef", "cour", "coue", "small", "smae", "jsmalle")

    /** File name prefixes in each environment's C:\windows\Fonts. */
    private val PREFIX_PREFIXES = listOf("verdana", "georgia", "trebuc", "comic", "impact", "ariblk", "andalemo")

    val REPLACEMENTS: Map<String, String> = linkedMapOf(
        "System" to "Liberation Sans",
        "MS Sans Serif" to "Liberation Sans",
        "Small Fonts" to "Liberation Sans",
        "Fixedsys" to "Liberation Mono",
        "Terminal" to "Liberation Mono",
        "Courier" to "Liberation Mono",
        "MS Serif" to "Liberation Serif",
        "Verdana" to "Liberation Sans",
        "Georgia" to "Liberation Serif",
        "Trebuchet MS" to "Liberation Sans",
        "Comic Sans MS" to "Liberation Sans",
        "Impact" to "Liberation Sans",
        "Arial Black" to "Liberation Sans",
        "Andale Mono" to "Liberation Mono",
    )

    /** Idempotent and cheap: safe to call on every launch. */
    fun cleanRuntime(rootDir: File) = deleteByPrefix(File(rootDir, "opt/wine/share/wine/fonts"), RUNTIME_PREFIXES, ".fon", ".ttf")

    fun cleanEnvironment(containerDir: File) = deleteByPrefix(File(containerDir, ".wine/drive_c/windows/Fonts"), PREFIX_PREFIXES, ".ttf")

    private fun deleteByPrefix(dir: File, prefixes: List<String>, vararg extensions: String) {
        dir.listFiles()?.forEach { f ->
            val n = f.name.lowercase()
            if (extensions.any { n.endsWith(it) } && prefixes.any { n.startsWith(it) }) f.delete()
        }
    }
}
