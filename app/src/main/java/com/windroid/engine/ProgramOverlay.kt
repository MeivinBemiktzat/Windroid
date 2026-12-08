package com.windroid.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.windroid.engine.input.KeyCombo
import com.windroid.engine.input.PhoneKeyboardInput
import com.windroid.engine.input.WindowsKeyboardView
import com.winlator.R
import com.winlator.renderer.GLRenderer
import com.winlator.xserver.XServer
import kotlin.math.abs

/**
 * Everything Windroid draws over a running program:
 *  - a small floating button (drag it anywhere) that opens a toolbar:
 *    Windows keyboard, phone keyboard (Hebrew with niqqud), key buttons, zoom, resource meter, menu;
 *  - the program's key buttons (Ctrl+S, F5, ...), one tap sends the combination;
 *  - the on-screen Windows keyboard;
 *  - the resource meter.
 * "PC mode" (a physical mouse/keyboard is connected) hides all of it except the floating button.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ProgramOverlay(
    context: Context,
    private val xServer: XServer,
    private val renderer: GLRenderer,
    keyButtons: List<String>,
    private val openMenu: () -> Unit,
) : FrameLayout(context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val handle = TextView(context)
    private val toolbar = LinearLayout(context)
    private val keyBar = LinearLayout(context)
    private val keyBarScroll = HorizontalScrollView(context)
    private val bottom = LinearLayout(context)
    private var keyboard: WindowsKeyboardView? = null
    private val phoneKeyboard = PhoneKeyboardInput(context, xServer)
    private var meter: ResourceMeterView? = null
    private val combos = keyButtons.mapNotNull { KeyCombo.parse(it) }

    var pcMode = false
        set(value) {
            field = value
            if (value) { hideKeyboard(); setKeyBar(false); toolbar.visibility = GONE }
            else if (combos.isNotEmpty() && prefs.getBoolean(KEY_BAR_VISIBLE, true)) setKeyBar(true)
        }

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        addView(phoneKeyboard, LayoutParams(1, 1))

        bottom.orientation = LinearLayout.VERTICAL
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        keyBar.orientation = LinearLayout.HORIZONTAL
        keyBar.setPadding(dp(4), dp(2), dp(4), dp(2))
        for (combo in combos) keyBar.addView(chip(combo.label) { WindowsKeyboardView.send(xServer, combo) })
        keyBarScroll.isHorizontalScrollBarEnabled = false
        keyBarScroll.addView(keyBar)
        keyBarScroll.visibility = GONE
        bottom.addView(keyBarScroll, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })

        toolbar.orientation = LinearLayout.VERTICAL
        toolbar.visibility = GONE
        toolbar.background = rounded(Color.argb(225, 32, 34, 40), 14)
        toolbar.setPadding(dp(4), dp(4), dp(4), dp(4))
        tool("⌨", R.string.wd_overlay_windows_keyboard) { toggleKeyboard() }
        tool("א", R.string.wd_overlay_phone_keyboard) { hideKeyboard(); phoneKeyboard.show() }
        if (combos.isNotEmpty()) tool("⇧", R.string.wd_overlay_key_buttons) { setKeyBar(keyBarScroll.visibility != VISIBLE, remember = true) }
        tool("🔍", R.string.wd_overlay_zoom) { toggleZoom() }
        tool("▦", R.string.wd_overlay_meter) { setMeter(meter == null, remember = true) }
        tool("☰", R.string.wd_overlay_menu) { toolbar.visibility = GONE; openMenu() }
        addView(toolbar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        handle.text = "⋮⋮"
        handle.gravity = Gravity.CENTER
        handle.setTextColor(Color.WHITE)
        handle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        handle.typeface = Typeface.DEFAULT_BOLD
        handle.background = rounded(Color.argb(150, 2, 136, 209), 22)
        handle.alpha = 0.8f
        handle.contentDescription = context.getString(R.string.wd_overlay_tools)
        handle.setOnTouchListener(HandleDrag())
        addView(handle, LayoutParams(dp(44), dp(44)))

        if (combos.isNotEmpty() && prefs.getBoolean(KEY_BAR_VISIBLE, true)) setKeyBar(true)
        if (prefs.getBoolean(METER_VISIBLE, false)) setMeter(true)
        post { placeHandle(prefs.getFloat(HANDLE_X, 1f), prefs.getFloat(HANDLE_Y, 0.35f)) }
    }

    /** Touches outside our own views go through to the program. */
    override fun onTouchEvent(event: MotionEvent) = false

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply { cornerRadius = dp(radiusDp).toFloat(); setColor(color) }

    private fun chip(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = rounded(Color.argb(200, 45, 48, 56), 16)
        layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) }
        setOnClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
    }

    private fun tool(icon: String, labelRes: Int, onClick: () -> Unit) {
        val label = context.getString(labelRes)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(12), dp(6))
            isClickable = true
            background = android.util.TypedValue().let { tv ->
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                context.getDrawable(tv.resourceId)
            }
            contentDescription = label
            setOnClickListener { onClick() }
        }
        row.addView(TextView(context).apply {
            text = icon; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }, LinearLayout.LayoutParams(dp(30), LayoutParams.WRAP_CONTENT))
        row.addView(TextView(context).apply {
            text = label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); textDirection = TEXT_DIRECTION_LOCALE
        })
        toolbar.addView(row)
    }

    private fun toggleKeyboard() {
        if (keyboard != null) { hideKeyboard(); return }
        phoneKeyboard.hide()
        toolbar.visibility = GONE
        keyboard = WindowsKeyboardView(context, xServer).also { bottom.addView(it, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        renderer.setScreenOffsetYRelativeToCursor(true)
    }

    private fun hideKeyboard() {
        keyboard?.let { bottom.removeView(it); renderer.setScreenOffsetYRelativeToCursor(false) }
        keyboard = null
    }

    private fun toggleZoom() {
        toolbar.visibility = GONE
        renderer.setMagnifierZoom(if (renderer.magnifierZoom > 1.05f) 1.0f else 2.0f)
    }

    private fun setKeyBar(visible: Boolean, remember: Boolean = false) {
        keyBarScroll.visibility = if (visible && combos.isNotEmpty()) VISIBLE else GONE
        if (remember) prefs.edit().putBoolean(KEY_BAR_VISIBLE, visible).apply()
    }

    private fun setMeter(visible: Boolean, remember: Boolean = false) {
        if (visible && meter == null) {
            meter = ResourceMeterView(context).also { addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(4) }) }
        } else if (!visible) {
            meter?.let { removeView(it) }
            meter = null
        }
        if (remember) prefs.edit().putBoolean(METER_VISIBLE, visible).apply()
    }

    /** Puts the floating button at a relative position (0..1) and the toolbar next to it. */
    private fun placeHandle(rx: Float, ry: Float) {
        val maxX = (width - handle.width).coerceAtLeast(0)
        val maxY = (height - handle.height).coerceAtLeast(0)
        handle.x = (rx.coerceIn(0f, 1f) * maxX)
        handle.y = (ry.coerceIn(0f, 1f) * maxY)
        placeToolbar()
    }

    private fun placeToolbar() {
        val onRight = handle.x > width / 2f
        val tw = toolbar.width.takeIf { it > 0 } ?: dp(220)
        val th = toolbar.height.takeIf { it > 0 } ?: dp(260)
        toolbar.x = if (onRight) handle.x - tw - dp(6) else handle.x + handle.width + dp(6)
        toolbar.y = handle.y.coerceAtMost((height - th).toFloat()).coerceAtLeast(0f)
    }

    private inner class HandleDrag : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var dragging = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = v.x; startY = v.y; dragging = false; v.alpha = 1f
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > dp(8) || abs(dy) > dp(8))) dragging = true
                    if (dragging) {
                        v.x = (startX + dx).coerceIn(0f, (width - v.width).toFloat())
                        v.y = (startY + dy).coerceIn(0f, (height - v.height).toFloat())
                        if (toolbar.visibility == VISIBLE) placeToolbar()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.alpha = 0.8f
                    if (dragging) {
                        // Snap to the nearest side so it never covers the middle of the program.
                        val rx = if (v.x + v.width / 2f > width / 2f) 1f else 0f
                        val ry = if (height > v.height) v.y / (height - v.height) else 0f
                        placeHandle(rx, ry)
                        prefs.edit().putFloat(HANDLE_X, rx).putFloat(HANDLE_Y, ry).apply()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        toolbar.visibility = if (toolbar.visibility == VISIBLE) GONE else VISIBLE
                        toolbar.post { placeToolbar() }
                    }
                }
            }
            return true
        }
    }

    companion object {
        private const val PREFS = "windroid_overlay"
        private const val HANDLE_X = "handle_x"
        private const val HANDLE_Y = "handle_y"
        private const val KEY_BAR_VISIBLE = "key_bar_visible"
        private const val METER_VISIBLE = "meter_visible"
    }
}
