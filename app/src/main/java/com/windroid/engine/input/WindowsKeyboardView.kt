package com.windroid.engine.input

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer

/**
 * On-screen Windows keyboard: every key a Windows program may need (Esc, F1-F12, Tab, Ctrl, Alt,
 * arrows, Home/End, PgUp/PgDn, Delete), in English or Hebrew (Israeli layout). Ctrl/Alt/Shift
 * stay pressed for the next key (tap again to release). In Hebrew, letters are typed as Hebrew
 * text; with Ctrl or Alt held they act as shortcuts (Ctrl+S stays Ctrl+S).
 */
@SuppressLint("ViewConstructor")
class WindowsKeyboardView @JvmOverloads constructor(
    context: Context,
    private val xServer: XServer,
    hebrewInitially: Boolean = false,
    private val haptics: Boolean = true,
    private val onLanguageChanged: (Boolean) -> Unit = {},
) : LinearLayout(context) {
    private class Key(val label: String, val code: XKeycode, val weight: Float = 1f, val he: String? = null)

    private var hebrew = hebrewInitially
    private var languageView: TextView? = null
    private var repeating: Runnable? = null
    private val latched = LinkedHashSet<XKeycode>()
    private val modifierViews = HashMap<XKeycode, TextView>()
    private val letterViews = ArrayList<Pair<TextView, Key>>()

    private fun k(label: String, name: String, weight: Float = 1f, he: String? = null) = Key(label, XKeycode.valueOf(name), weight, he)

    private val rows: List<List<Key>> = listOf(
        listOf(k("Esc", "KEY_ESC", 1.2f)) + (1..12).map { k("F$it", "KEY_F$it") } + k("Del", "KEY_DEL", 1.2f),
        listOf(k("`", "KEY_GRAVE", he = ";")) + (1..9).map { k("$it", "KEY_$it") } + listOf(k("0", "KEY_0"), k("-", "KEY_MINUS"), k("=", "KEY_EQUAL"), k("⌫", "KEY_BKSP", 1.6f)),
        listOf(k("Tab", "KEY_TAB", 1.4f)) + "qwertyuiop".toList().zip(listOf("/", "'", "ק", "ר", "א", "ט", "ו", "ן", "ם", "פ")).map { (c, h) -> k("$c", "KEY_" + c.uppercaseChar(), he = h) } +
            listOf(k("[", "KEY_BRACKET_LEFT", he = "]"), k("]", "KEY_BRACKET_RIGHT", he = "[")),
        listOf(k("Caps", "KEY_CAPS_LOCK", 1.6f)) + "asdfghjkl".toList().zip(listOf("ש", "ד", "ג", "כ", "ע", "י", "ח", "ל", "ך")).map { (c, h) -> k("$c", "KEY_" + c.uppercaseChar(), he = h) } +
            listOf(k(";", "KEY_SEMICOLON", he = "ף"), k("'", "KEY_APOSTROPHE", he = ","), k("Enter", "KEY_ENTER", 1.8f)),
        listOf(k("Shift", "KEY_SHIFT_L", 2f)) + "zxcvbnm".toList().zip(listOf("ז", "ס", "ב", "ה", "נ", "מ", "צ")).map { (c, h) -> k("$c", "KEY_" + c.uppercaseChar(), he = h) } +
            listOf(k(",", "KEY_COMMA", he = "ת"), k(".", "KEY_PERIOD", he = "ץ"), k("/", "KEY_SLASH", he = "."), k("↑", "KEY_UP"), k("Shift", "KEY_SHIFT_R", 1.4f)),
        listOf(k("Ctrl", "KEY_CTRL_L", 1.4f), k("Alt", "KEY_ALT_L", 1.2f), Key("EN/עב", XKeycode.KEY_NONE, 1.4f), k("Space", "KEY_SPACE", 4f),
            k("Home", "KEY_HOME"), k("End", "KEY_END"), k("PgUp", "KEY_PRIOR"), k("PgDn", "KEY_NEXT"), k("←", "KEY_LEFT"), k("↓", "KEY_DOWN"), k("→", "KEY_RIGHT")),
    )

    init {
        orientation = VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundColor(Color.argb(235, 32, 34, 40))
        val pad = dp(4)
        setPadding(pad, pad, pad, pad)
        addView(shortcutRow(), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        for (row in rows) {
            val line = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (key in row) line.addView(keyView(key), LayoutParams(0, dp(38), key.weight).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        refreshLabels()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun background(pressed: Boolean, latched: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        setColor(when { latched -> Color.rgb(2, 136, 209); pressed -> Color.rgb(96, 100, 110); else -> Color.rgb(62, 65, 74) })
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun keyView(key: Key): TextView = TextView(context).apply {
        text = key.label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (key.label.length > 3) 11f else 14f)
        typeface = Typeface.DEFAULT_BOLD
        background = background(false, false)
        contentDescription = key.label
        if (key.code in MODIFIERS) modifierViews[key.code] = this
        if (key.he != null) letterViews += this to key
        if (key.code == XKeycode.KEY_NONE) languageView = this
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.background = background(true, key.code in latched); onKeyDown(key) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    onKeyUp(key)
                    v.background = background(false, key.code in latched || (key.code == XKeycode.KEY_NONE && hebrew))
                }
            }
            true
        }
    }

    /** Quick shortcuts above the keys: one tap sends the whole combination. */
    private fun shortcutRow(): View {
        val line = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (text in SHORTCUTS) {
            val combo = KeyCombo.parse(text) ?: continue
            line.addView(TextView(context).apply {
                this.text = combo.label
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(200, 220, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                background = GradientDrawable().apply { cornerRadius = dp(6).toFloat(); setColor(Color.rgb(44, 47, 56)) }
                contentDescription = combo.label
                setOnClickListener { if (haptics) performHapticFeedback(HAPTIC_FEEDBACK); releaseLatched(); send(xServer, combo) }
            }, LayoutParams(0, dp(30), 1f).apply { setMargins(dp(2), dp(1), dp(2), dp(1)) })
        }
        return line
    }

    private fun stopRepeat() {
        repeating?.let { removeCallbacks(it) }
        repeating = null
    }

    /** Held keys repeat like on a real keyboard: after a short pause, about 20 times a second. */
    private fun startRepeat(action: () -> Unit) {
        stopRepeat()
        val r = object : Runnable {
            override fun run() { action(); postDelayed(this, REPEAT_INTERVAL_MS) }
        }
        repeating = r
        postDelayed(r, REPEAT_DELAY_MS)
    }

    override fun onDetachedFromWindow() {
        stopRepeat()
        super.onDetachedFromWindow()
    }

    private fun onKeyDown(key: Key) {
        if (haptics) performHapticFeedback(HAPTIC_FEEDBACK)
        stopRepeat()
        when {
            key.code == XKeycode.KEY_NONE -> { hebrew = !hebrew; refreshLabels(); onLanguageChanged(hebrew) }
            key.code in MODIFIERS -> {
                if (!latched.remove(key.code)) latched += key.code
                modifierViews.forEach { (code, view) -> view.background = background(false, code in latched) }
            }
            hebrew && key.he != null && latched.none { it == XKeycode.KEY_CTRL_L || it == XKeycode.KEY_ALT_L } -> {
                xServer.keyboard.typeText(key.he)
                if (latched.isEmpty()) startRepeat { xServer.keyboard.typeText(key.he) }
                releaseLatched()
            }
            else -> {
                latched.forEach { xServer.injectKeyPress(it) }
                xServer.injectKeyPress(key.code)
                if (GestureLogic.repeats(key.code)) startRepeat { xServer.injectKeyRelease(key.code); xServer.injectKeyPress(key.code) }
            }
        }
    }

    private fun onKeyUp(key: Key) {
        stopRepeat()
        if (key.code == XKeycode.KEY_NONE || key.code in MODIFIERS) return
        if (hebrew && key.he != null && latched.none { it == XKeycode.KEY_CTRL_L || it == XKeycode.KEY_ALT_L }) return
        xServer.injectKeyRelease(key.code)
        releaseLatched()
    }

    private fun releaseLatched() {
        latched.reversed().forEach { xServer.injectKeyRelease(it) }
        latched.clear()
        modifierViews.forEach { (code, view) -> view.background = background(false, false) }
    }

    private fun refreshLabels() {
        letterViews.forEach { (view, key) -> view.text = if (hebrew) key.he else key.label }
        languageView?.let { v ->
            // The language in use, clearly: "עב" on a blue key in Hebrew, "EN" otherwise.
            v.text = if (hebrew) "🌐 עב" else "🌐 EN"
            v.background = background(false, hebrew)
            v.contentDescription = context.getString(if (hebrew) com.winlator.R.string.wd_ses_kb_hebrew else com.winlator.R.string.wd_ses_kb_english)
        }
    }

    companion object {
        private const val HAPTIC_FEEDBACK = android.view.HapticFeedbackConstants.KEYBOARD_TAP
        private const val REPEAT_DELAY_MS = 450L
        private const val REPEAT_INTERVAL_MS = 50L
        private val SHORTCUTS = listOf("Ctrl+Z", "Ctrl+C", "Ctrl+V", "Ctrl+X", "Ctrl+A", "Ctrl+S", "Ctrl+F", "Alt+Tab", "Alt+F4", "Insert", "PrtSc")
        private val MODIFIERS = setOf(XKeycode.KEY_CTRL_L, XKeycode.KEY_ALT_L, XKeycode.KEY_SHIFT_L, XKeycode.KEY_SHIFT_R)

        /** Sends a whole combination (modifiers down, key down, then all up). */
        fun send(xServer: XServer, combo: KeyCombo) {
            combo.modifiers.forEach { xServer.injectKeyPress(it) }
            xServer.injectKeyPress(combo.key)
            xServer.injectKeyRelease(combo.key)
            combo.modifiers.reversed().forEach { xServer.injectKeyRelease(it) }
        }
    }
}
