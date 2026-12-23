package com.windroid.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.winlator.R
import java.io.File

/**
 * Shown over the screen while a program starts: its icon and name, what is happening, how long it
 * took last time (with a progress bar based on it), and after a while ways out: show the screen
 * anyway, or close. Disappears when the program's first window appears.
 */
@SuppressLint("ViewConstructor", "SetTextI18n")
class LoadingView(
    context: Context,
    iconFile: File?,
    name: String,
    private val lastLoadMs: Long,
    private val onShowAnyway: () -> Unit,
    private val onClose: () -> Unit,
) : FrameLayout(context) {
    private val startedAt = SystemClock.elapsedRealtime()
    private val status = TextView(context)
    private val elapsed = TextView(context)
    private val hint = TextView(context)
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal)
    private val buttons = LinearLayout(context)
    private val ticker = object : Runnable {
        override fun run() { tick(); postDelayed(this, 250) }
    }

    init {
        setBackgroundColor(Color.rgb(18, 20, 26))
        isClickable = true
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val bitmap = iconFile?.takeIf { it.isFile }?.let { runCatching { BitmapFactory.decodeFile(it.path) }.getOrNull() }
        column.addView(ImageView(context).apply {
            if (bitmap != null) setImageBitmap(bitmap) else setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = name
        }, LinearLayout.LayoutParams(dp(72), dp(72)))
        column.addView(TextView(context).apply {
            text = name
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            textDirection = TEXT_DIRECTION_FIRST_STRONG
            maxLines = 2
        }, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        status.apply {
            text = context.getString(R.string.wd_ses_loading)
            setTextColor(Color.rgb(200, 205, 215))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
        }
        column.addView(status, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        progress.isIndeterminate = lastLoadMs <= 0
        progress.max = 1000
        column.addView(progress, LinearLayout.LayoutParams(dp(240), LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        elapsed.apply { setTextColor(Color.rgb(150, 156, 168)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); gravity = Gravity.CENTER }
        column.addView(elapsed, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        hint.apply {
            setTextColor(Color.rgb(150, 156, 168)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); gravity = Gravity.CENTER
            visibility = GONE
        }
        column.addView(hint, LinearLayout.LayoutParams(dp(320), LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        buttons.orientation = LinearLayout.HORIZONTAL
        buttons.gravity = Gravity.CENTER
        buttons.visibility = GONE
        buttons.addView(button(R.string.wd_ses_show_anyway) { onShowAnyway() })
        buttons.addView(button(R.string.wd_ses_close_program) { onClose() })
        column.addView(buttons, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) })
        addView(column, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        tick()
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun button(label: Int, onClick: () -> Unit) = Button(context).apply {
        text = context.getString(label)
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.argb(255, 48, 52, 62)) }
        setPadding(dp(16), 0, dp(16), 0)
        layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { setMargins(dp(6), 0, dp(6), 0) }
        setOnClickListener { onClick() }
    }

    /** Replaces the status line ("Preparing .NET…", "Starting…"). */
    fun setStatus(textRes: Int) { status.text = context.getString(textRes) }

    /** Milliseconds since the loading screen appeared. */
    fun elapsedMs() = SystemClock.elapsedRealtime() - startedAt

    private fun tick() {
        val ms = elapsedMs()
        elapsed.text = buildString {
            append(context.getString(R.string.wd_ses_loading_elapsed, UsageLog.seconds(ms)))
            if (lastLoadMs > 0) append("  ·  ").append(context.getString(R.string.wd_ses_loading_last, UsageLog.seconds(lastLoadMs)))
        }
        if (lastLoadMs > 0) {
            // Eases towards 95% around the last load time, then creeps on: never "done" before the window shows.
            val ratio = ms.toDouble() / lastLoadMs
            val p = if (ratio < 1) ratio * 0.9 else 0.9 + 0.09 * (1 - 1 / ratio)
            progress.progress = (p * 1000).toInt().coerceIn(0, 990)
        }
        val slow = ms > maxOf(15_000L, lastLoadMs * 2)
        hint.visibility = if (slow) VISIBLE else GONE
        if (slow) hint.text = context.getString(R.string.wd_ses_loading_slow)
        buttons.visibility = if (ms > maxOf(12_000L, lastLoadMs * 3 / 2 + 3_000)) VISIBLE else GONE
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    /** Blocks touches to the program underneath while loading. */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent) = true

    fun dismiss() {
        removeCallbacks(ticker)
        animate().alpha(0f).setDuration(220).withEndAction { (parent as? android.view.ViewGroup)?.removeView(this) }.start()
    }
}
