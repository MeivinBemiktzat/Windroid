package com.windroid.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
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
 *  - a small floating button (drag it anywhere; its place is remembered per program) that opens the
 *    tools menu: keyboards, typing text, key buttons, zoom, resource meter, screenshot, files,
 *    second screen, session settings, activity log, the advanced menu and closing the program;
 *  - the program's key buttons (Ctrl+S, F5, ...): a tap sends the combination, holding keeps it pressed;
 *  - the on-screen Windows keyboard;
 *  - the resource meter, a zoom indicator (tap to return to 100%) and short notices with an action.
 * "PC mode" (a physical mouse/keyboard is connected) hides all of it except the floating button.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ProgramOverlay(
    context: Context,
    private val xServer: XServer,
    private val renderer: GLRenderer,
    keyButtons: List<String>,
    private val programName: String,
    private val sessionStart: Long,
    initialOptions: SessionOptions,
    private val host: Host,
) : FrameLayout(context) {
    /** What the tools menu asks the session to do. */
    interface Host {
        fun openMenu()
        fun closeProgram()
        fun takeScreenshot()
        fun shareLastFile()
        fun sendFileToProgram()
        fun typeText()
        fun openSessionSettings()
        fun openActivityLog()
        fun hasSecondScreen(): Boolean
        fun isOnSecondScreen(): Boolean
        fun toggleSecondScreen()
        fun optionsChanged(options: SessionOptions)
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val handle = TextView(context)
    private val toolbar = MaxHeightScrollView(context)
    private val toolList = LinearLayout(context)
    private val timerView = TextView(context)
    private val keyBar = LinearLayout(context)
    private val keyBarScroll = HorizontalScrollView(context)
    private val bottom = LinearLayout(context)
    private val zoomChip = TextView(context)
    private val banner = LinearLayout(context)
    private val bannerText = TextView(context)
    private val bannerAction = TextView(context)
    private var keyboard: WindowsKeyboardView? = null
    private val phoneKeyboard = PhoneKeyboardInput(context, xServer)
    private var meter: ResourceMeterView? = null
    private val combos = keyButtons.mapNotNull { KeyCombo.parse(it) }
    private var secondScreenRow: View? = null
    private var lastInteraction = SystemClock.uptimeMillis()
    private var handleAlpha = 0.8f
    private val hideBanner = Runnable { banner.animate().alpha(0f).setDuration(200).withEndAction { banner.visibility = GONE }.start() }

    var options: SessionOptions = initialOptions
        set(value) {
            val wasHidden = field.toolsHidden
            field = value
            if (value.toolsHidden != wasHidden) applyHidden()
            touch()
        }

    var pcMode = false
        set(value) {
            field = value
            if (value) { hideKeyboard(); setKeyBar(false); toolbar.visibility = GONE }
            else if (combos.isNotEmpty() && prefs.getBoolean(KEY_BAR_VISIBLE, true)) setKeyBar(true)
        }

    val isKeyboardShown get() = keyboard != null

    private val ticker = object : Runnable {
        override fun run() {
            updateZoomChip()
            if (toolbar.visibility == VISIBLE) timerView.text = context.getString(R.string.wd_ses_running_for, UsageLog.clock(System.currentTimeMillis() - sessionStart))
            // The floating button fades after a few quiet seconds, so it hides less of the program.
            val idle = SystemClock.uptimeMillis() - lastInteraction > FADE_AFTER_MS
            val target = if (options.fadeTools && idle && toolbar.visibility != VISIBLE) 0.3f else 0.8f
            if (target != handleAlpha) { handleAlpha = target; handle.animate().alpha(target).setDuration(300).start() }
            postDelayed(this, 500)
        }
    }

    init {
        layoutDirection = LAYOUT_DIRECTION_LTR
        addView(phoneKeyboard, LayoutParams(1, 1))

        bottom.orientation = LinearLayout.VERTICAL
        addView(bottom, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        keyBar.orientation = LinearLayout.HORIZONTAL
        keyBar.setPadding(dp(4), dp(2), dp(4), dp(2))
        for (combo in combos) keyBar.addView(keyChip(combo))
        keyBarScroll.isHorizontalScrollBarEnabled = false
        keyBarScroll.addView(keyBar)
        keyBarScroll.visibility = GONE
        bottom.addView(keyBarScroll, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })

        buildToolbar()
        addView(toolbar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        zoomChip.apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(Color.argb(200, 2, 136, 209), 16)
            visibility = GONE
            contentDescription = context.getString(R.string.wd_ses_zoom_reset)
            setOnClickListener { haptic(); renderer.setMagnifierZoom(1.0f); updateZoomChip() }
        }
        addView(zoomChip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { setMargins(dp(8), dp(8), 0, 0) })

        banner.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Color.argb(235, 40, 43, 50), 20)
            setPadding(dp(16), dp(8), dp(8), dp(8))
            visibility = GONE
            layoutDirection = LAYOUT_DIRECTION_LOCALE
            isClickable = true
        }
        bannerText.apply { setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); textDirection = TEXT_DIRECTION_LOCALE; maxWidth = dp(420) }
        bannerAction.apply {
            setTextColor(Color.rgb(129, 212, 250)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(6), dp(10), dp(6))
        }
        banner.addView(bannerText)
        banner.addView(bannerAction)
        addView(banner, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(64) })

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
        applyHidden()
        post { placeHandle(options.handleX, options.handleY) }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); removeCallbacks(hideBanner); super.onDetachedFromWindow() }

    /** Rotation / split screen: keep the button where it was, relative to the new size. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw > 0 && oldh > 0 && (w != oldw || h != oldh)) post { placeHandle(options.handleX, options.handleY) }
    }

    /** Touches outside our own views go through to the program. */
    override fun onTouchEvent(event: MotionEvent) = false

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun rounded(color: Int, radiusDp: Int) = GradientDrawable().apply { cornerRadius = dp(radiusDp).toFloat(); setColor(color) }

    private fun haptic(kind: Int = HapticFeedbackConstants.KEYBOARD_TAP) { if (options.haptics) performHapticFeedback(kind) }

    private fun touch() { lastInteraction = SystemClock.uptimeMillis() }

    /** A key button: tap = the whole combination; hold = keeps it pressed until the finger lifts. */
    private fun keyChip(combo: KeyCombo) = TextView(context).apply {
        text = combo.label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(6), dp(12), dp(6))
        val normal = rounded(Color.argb(200, 45, 48, 56), 16)
        val pressed = rounded(Color.argb(230, 2, 136, 209), 16)
        background = normal
        contentDescription = combo.label
        layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { setMargins(dp(3), 0, dp(3), 0) }
        var down = false
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    haptic(); touch(); down = true; v.background = pressed
                    combo.modifiers.forEach { xServer.injectKeyPress(it) }
                    xServer.injectKeyPress(combo.key)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (down) {
                    down = false; v.background = normal
                    xServer.injectKeyRelease(combo.key)
                    combo.modifiers.reversed().forEach { xServer.injectKeyRelease(it) }
                    if (e.actionMasked == MotionEvent.ACTION_UP) v.performClick()
                }
            }
            true
        }
    }

    private fun buildToolbar() {
        toolList.orientation = LinearLayout.VERTICAL
        toolList.setPadding(dp(4), dp(4), dp(4), dp(4))
        toolbar.visibility = GONE
        toolbar.background = rounded(Color.argb(232, 32, 34, 40), 14)
        toolbar.isVerticalScrollBarEnabled = true
        toolbar.addView(toolList)

        // Header: the program's name and how long it has been running.
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutDirection = LAYOUT_DIRECTION_LOCALE
        }
        header.addView(TextView(context).apply {
            text = programName; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            textDirection = TEXT_DIRECTION_FIRST_STRONG; maxWidth = dp(240)
        })
        timerView.apply { setTextColor(Color.rgb(170, 176, 188)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f) }
        header.addView(timerView)
        toolList.addView(header)
        divider()

        tool("⌨", R.string.wd_overlay_windows_keyboard) { toggleKeyboard() }
        tool("א", R.string.wd_overlay_phone_keyboard) { hideKeyboard(); phoneKeyboard.show() }
        tool("✎", R.string.wd_ses_type_text) { host.typeText() }
        if (combos.isNotEmpty()) tool("⇧", R.string.wd_overlay_key_buttons) { setKeyBar(keyBarScroll.visibility != VISIBLE, remember = true) }
        tool("🔍", R.string.wd_overlay_zoom) { toggleZoom() }
        tool("▦", R.string.wd_overlay_meter) { setMeter(meter == null, remember = true) }
        divider()
        tool("📷", R.string.wd_ses_screenshot) { host.takeScreenshot() }
        tool("↗", R.string.wd_ses_share_last_file) { host.shareLastFile() }
        tool("↙", R.string.wd_ses_send_file) { host.sendFileToProgram() }
        secondScreenRow = tool("🖵", R.string.wd_ses_second_screen) { host.toggleSecondScreen() }
        divider()
        tool("⚙", R.string.wd_ses_settings) { host.openSessionSettings() }
        tool("🕘", R.string.wd_ses_activity_log) { host.openActivityLog() }
        tool("◌", R.string.wd_ses_hide_tools) { setToolsHidden(true) }
        tool("☰", R.string.wd_overlay_menu) { host.openMenu() }
        tool("✕", R.string.wd_ses_close_program) { host.closeProgram() }
    }

    private fun divider() {
        toolList.addView(View(context).apply { setBackgroundColor(Color.argb(40, 255, 255, 255)) },
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1).apply { setMargins(dp(8), dp(3), dp(8), dp(3)) })
    }

    private fun tool(icon: String, labelRes: Int, onClick: () -> Unit): View {
        val label = context.getString(labelRes)
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(12), dp(6))
            isClickable = true
            background = TypedValue().let { tv ->
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                context.getDrawable(tv.resourceId)
            }
            contentDescription = label
            setOnClickListener { haptic(); touch(); toolbar.visibility = GONE; onClick() }
        }
        row.addView(TextView(context).apply {
            text = icon; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }, LinearLayout.LayoutParams(dp(30), LayoutParams.WRAP_CONTENT))
        row.addView(TextView(context).apply {
            text = label; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); textDirection = TEXT_DIRECTION_LOCALE
        })
        toolList.addView(row)
        return row
    }

    private fun openToolbar() {
        timerView.text = context.getString(R.string.wd_ses_running_for, UsageLog.clock(System.currentTimeMillis() - sessionStart))
        secondScreenRow?.let { row ->
            row.visibility = if (host.hasSecondScreen() || host.isOnSecondScreen()) VISIBLE else GONE
            ((row as LinearLayout).getChildAt(1) as TextView).setText(
                if (host.isOnSecondScreen()) R.string.wd_ses_back_to_phone else R.string.wd_ses_second_screen)
        }
        toolbar.maxHeight = (height - dp(16)).coerceAtLeast(dp(120))
        toolbar.scrollTo(0, 0)
        toolbar.visibility = VISIBLE
        toolbar.post { placeToolbar() }
    }

    fun toggleKeyboard() {
        if (keyboard != null) { hideKeyboard(); return }
        phoneKeyboard.hide()
        toolbar.visibility = GONE
        keyboard = WindowsKeyboardView(context, xServer, options.keyboardHebrew, options.haptics) { hebrew ->
            options = options.copy(keyboardHebrew = hebrew)
            host.optionsChanged(options)
        }.also { bottom.addView(it, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        renderer.setScreenOffsetYRelativeToCursor(true)
    }

    fun hideKeyboard() {
        keyboard?.let { bottom.removeView(it); renderer.setScreenOffsetYRelativeToCursor(false) }
        keyboard = null
    }

    /** Shows the floating button again after "Hide tools". */
    fun setToolsHidden(hidden: Boolean) {
        if (options.toolsHidden == hidden) return
        options = options.copy(toolsHidden = hidden)
        host.optionsChanged(options)
        if (hidden) showBanner(context.getString(R.string.wd_ses_tools_hidden_hint), null, null)
    }

    private fun applyHidden() {
        val hidden = options.toolsHidden
        handle.visibility = if (hidden) GONE else VISIBLE
        if (hidden) toolbar.visibility = GONE
    }

    private fun toggleZoom() {
        renderer.setMagnifierZoom(if (renderer.magnifierZoom > 1.05f) 1.0f else 2.0f)
        updateZoomChip()
    }

    private fun updateZoomChip() {
        val zoom = renderer.magnifierZoom
        if (zoom > 1.05f) {
            zoomChip.text = context.getString(R.string.wd_ses_zoom_level, "%.1f".format(java.util.Locale.US, zoom))
            zoomChip.visibility = VISIBLE
        } else zoomChip.visibility = GONE
    }

    private fun setKeyBar(visible: Boolean, remember: Boolean = false) {
        keyBarScroll.visibility = if (visible && combos.isNotEmpty()) VISIBLE else GONE
        if (remember) prefs.edit().putBoolean(KEY_BAR_VISIBLE, visible).apply()
    }

    private fun setMeter(visible: Boolean, remember: Boolean = false) {
        if (visible && meter == null) {
            meter = ResourceMeterView(context).also { addView(it, indexOfChild(toolbar), LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(4) }) }
        } else if (!visible) {
            meter?.let { removeView(it) }
            meter = null
        }
        if (remember) prefs.edit().putBoolean(METER_VISIBLE, visible).apply()
    }

    /** A short notice at the bottom, with an optional action ("Share", "Open"). */
    fun showBanner(text: CharSequence, actionLabel: CharSequence?, action: (() -> Unit)?) {
        removeCallbacks(hideBanner)
        bannerText.text = text
        if (actionLabel != null && action != null) {
            bannerAction.text = actionLabel
            bannerAction.visibility = VISIBLE
            bannerAction.setOnClickListener { haptic(); removeCallbacks(hideBanner); hideBanner.run(); action() }
        } else bannerAction.visibility = GONE
        banner.animate().cancel()
        banner.alpha = 1f
        banner.visibility = VISIBLE
        banner.bringToFront()
        postDelayed(hideBanner, if (action != null) 7000 else 4000)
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
        toolbar.x = (if (onRight) handle.x - tw - dp(6) else handle.x + handle.width + dp(6)).coerceIn(0f, (width - tw).toFloat().coerceAtLeast(0f))
        toolbar.y = handle.y.coerceAtMost((height - th).toFloat()).coerceAtLeast(0f)
    }

    private inner class HandleDrag : OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0f
        private var startY = 0f
        private var dragging = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            touch()
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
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
                    handleAlpha = 0.8f
                    if (dragging) {
                        // Snap to the nearest side so it never covers the middle of the program.
                        val rx = if (v.x + v.width / 2f > width / 2f) 1f else 0f
                        val ry = if (height > v.height) v.y / (height - v.height) else 0f
                        placeHandle(rx, ry)
                        options = options.copy(handleX = rx, handleY = ry)
                        host.optionsChanged(options)
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                        if (toolbar.visibility == VISIBLE) toolbar.visibility = GONE else openToolbar()
                    }
                }
            }
            return true
        }
    }

    /** A ScrollView that never grows taller than [maxHeight] (the tools menu on small screens). */
    private class MaxHeightScrollView(context: Context) : ScrollView(context) {
        var maxHeight = Int.MAX_VALUE
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST))
        }
    }

    companion object {
        private const val PREFS = "windroid_overlay"
        private const val KEY_BAR_VISIBLE = "key_bar_visible"
        private const val METER_VISIBLE = "meter_visible"
        private const val FADE_AFTER_MS = 4000L
    }
}
