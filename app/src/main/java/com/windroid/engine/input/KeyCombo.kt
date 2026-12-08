package com.windroid.engine.input

import com.winlator.xserver.XKeycode

/**
 * A key combination written the way people write it: "Ctrl+S", "Alt+F4", "Ctrl+Shift+Esc", "F5".
 * Used by the floating key buttons and the on-screen Windows keyboard. Pure: unit-tested.
 */
data class KeyCombo(val modifiers: List<XKeycode>, val key: XKeycode, val label: String) {
    companion object {
        private val MODIFIERS = mapOf(
            "ctrl" to XKeycode.KEY_CTRL_L, "control" to XKeycode.KEY_CTRL_L,
            "alt" to XKeycode.KEY_ALT_L, "shift" to XKeycode.KEY_SHIFT_L,
        )

        private val NAMED = buildMap {
            put("esc", XKeycode.KEY_ESC); put("escape", XKeycode.KEY_ESC)
            put("tab", XKeycode.KEY_TAB); put("enter", XKeycode.KEY_ENTER); put("return", XKeycode.KEY_ENTER)
            put("backspace", XKeycode.KEY_BKSP); put("bksp", XKeycode.KEY_BKSP)
            put("del", XKeycode.KEY_DEL); put("delete", XKeycode.KEY_DEL); put("ins", XKeycode.KEY_INSERT); put("insert", XKeycode.KEY_INSERT)
            put("home", XKeycode.KEY_HOME); put("end", XKeycode.KEY_END)
            put("pgup", XKeycode.KEY_PRIOR); put("pageup", XKeycode.KEY_PRIOR); put("pgdn", XKeycode.KEY_NEXT); put("pagedown", XKeycode.KEY_NEXT)
            put("up", XKeycode.KEY_UP); put("down", XKeycode.KEY_DOWN); put("left", XKeycode.KEY_LEFT); put("right", XKeycode.KEY_RIGHT)
            put("space", XKeycode.KEY_SPACE); put("prtsc", XKeycode.KEY_PRTSCN); put("printscreen", XKeycode.KEY_PRTSCN)
            put("capslock", XKeycode.KEY_CAPS_LOCK)
            put("-", XKeycode.KEY_MINUS); put("=", XKeycode.KEY_EQUAL); put("+", XKeycode.KEY_EQUAL)
            put(",", XKeycode.KEY_COMMA); put(".", XKeycode.KEY_PERIOD); put("/", XKeycode.KEY_SLASH)
            put(";", XKeycode.KEY_SEMICOLON); put("'", XKeycode.KEY_APOSTROPHE); put("`", XKeycode.KEY_GRAVE)
            put("[", XKeycode.KEY_BRACKET_LEFT); put("]", XKeycode.KEY_BRACKET_RIGHT); put("\\", XKeycode.KEY_BACKSLASH)
            for (i in 1..12) put("f$i", XKeycode.valueOf("KEY_F$i"))
            for (c in 'a'..'z') put(c.toString(), XKeycode.valueOf("KEY_" + c.uppercaseChar()))
            for (d in '0'..'9') put(d.toString(), XKeycode.valueOf("KEY_$d"))
        }

        /** Parses "Ctrl+Shift+S"; null when it is not a valid combination. */
        fun parse(text: String): KeyCombo? {
            val t = text.trim()
            if (t.isEmpty()) return null
            // "Ctrl++" means Ctrl and the plus key.
            val parts = if (t.endsWith("++")) t.dropLast(2).split('+') + "+" else t.split('+')
            val names = parts.map { it.trim().lowercase() }
            if (names.isEmpty() || names.any { it.isEmpty() }) return null
            val mods = names.dropLast(1).map { MODIFIERS[it] ?: return null }.distinct()
            val key = NAMED[names.last()] ?: MODIFIERS[names.last()]?.takeIf { mods.isEmpty() } ?: return null
            return KeyCombo(mods, key, normalizedLabel(names))
        }

        private fun normalizedLabel(names: List<String>): String = names.joinToString("+") { n ->
            when {
                n == "ctrl" || n == "control" -> "Ctrl"
                n == "alt" -> "Alt"
                n == "shift" -> "Shift"
                n.length == 1 -> n.uppercase()
                n.startsWith("f") && n.drop(1).toIntOrNull() != null -> n.uppercase()
                n == "esc" || n == "escape" -> "Esc"
                n == "pgup" || n == "pageup" -> "PgUp"
                n == "pgdn" || n == "pagedown" -> "PgDn"
                else -> n.replaceFirstChar { it.uppercase() }
            }
        }

        /** Suggestions offered when adding key buttons. */
        val COMMON = listOf("Ctrl+S", "Ctrl+Z", "Ctrl+Y", "Ctrl+C", "Ctrl+V", "Ctrl+X", "Ctrl+A", "Ctrl+F", "Ctrl+P",
                            "Esc", "Enter", "Tab", "Alt+Tab", "Alt+F4", "F1", "F5", "Delete", "Ctrl+Shift+Esc")
    }
}

/** Unicode text -> X keysyms: Latin-1 keysyms equal the character; others use X's Unicode keysym range. */
object Keysyms {
    @JvmStatic
    fun forCodePoint(cp: Int): Int = if (cp in 0x20..0xFF) cp else 0x01000000 or cp
}
