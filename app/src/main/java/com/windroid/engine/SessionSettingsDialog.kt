package com.windroid.engine

import android.app.Activity
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.winlator.R
import kotlin.math.roundToInt

/**
 * "Settings for this program" while it runs: each change applies at once and is remembered for
 * the next time the program opens.
 */
object SessionSettingsDialog {
    /** Pointer speed steps shown on the slider (multipliers). */
    val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f)

    fun speedIndex(speed: Float): Int = SPEEDS.indices.minByOrNull { kotlin.math.abs(SPEEDS[it] - speed) } ?: 3

    fun show(activity: Activity, initial: SessionOptions, programName: String, onChange: (SessionOptions) -> Unit) {
        var options = initial
        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), activity.resources.displayMetrics).toInt()
        fun set(o: SessionOptions) { options = o; onChange(o) }
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(4), dp(20), dp(8)) }

        fun section(textRes: Int) {
            column.addView(TextView(activity).apply {
                setText(textRes); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); alpha = 0.75f
                setPadding(0, dp(12), 0, dp(2))
            })
        }

        fun switch(textRes: Int, value: Boolean, change: (SessionOptions, Boolean) -> SessionOptions) {
            column.addView(Switch(activity).apply {
                setText(textRes); isChecked = value
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setPadding(0, dp(8), 0, dp(8))
                setOnCheckedChangeListener { _, checked -> set(change(options, checked)) }
            })
        }

        /** A row that cycles through choices on each tap ("Volume keys: Page Up / Page Down"). */
        fun <T> choice(textRes: Int, values: List<T>, current: T, label: (T) -> Int, change: (SessionOptions, T) -> SessionOptions) {
            var index = values.indexOf(current).coerceAtLeast(0)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10)); isClickable = true
                val tv = TypedValue(); activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
            }
            row.addView(TextView(activity).apply { setText(textRes); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val value = TextView(activity).apply {
                setText(label(values[index])); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(android.graphics.Color.rgb(79, 195, 247))
            }
            row.addView(value)
            row.setOnClickListener {
                index = (index + 1) % values.size
                value.setText(label(values[index]))
                set(change(options, values[index]))
            }
            column.addView(row)
        }

        section(R.string.wd_ses_set_section_screen)
        choice(R.string.wd_ses_set_back, SessionOptions.BackAction.entries, options.backAction, {
            when (it) { SessionOptions.BackAction.ASK -> R.string.wd_ses_back_ask; SessionOptions.BackAction.MENU -> R.string.wd_ses_back_menu_short; SessionOptions.BackAction.ESC -> R.string.wd_ses_back_esc_short }
        }) { o, v -> o.copy(backAction = v) }
        switch(R.string.wd_ses_set_keep_screen_on, options.keepScreenOn) { o, v -> o.copy(keepScreenOn = v) }
        switch(R.string.wd_ses_set_background, options.runInBackground) { o, v -> o.copy(runInBackground = v) }
        column.addView(TextView(activity).apply {
            setText(R.string.wd_ses_set_background_hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f
        })
        switch(R.string.wd_ses_set_battery, options.batteryWarning) { o, v -> o.copy(batteryWarning = v) }

        section(R.string.wd_ses_set_section_touch)
        choice(R.string.wd_ses_set_touch_mode, SessionOptions.TouchMode.entries, options.touchMode, {
            when (it) { SessionOptions.TouchMode.DEFAULT -> R.string.wd_ses_touch_default; SessionOptions.TouchMode.DIRECT -> R.string.wd_ses_touch_direct; SessionOptions.TouchMode.TOUCHPAD -> R.string.wd_ses_touch_touchpad }
        }) { o, v -> o.copy(touchMode = v) }
        val speedLabel = TextView(activity).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setPadding(0, dp(8), 0, 0) }
        fun showSpeed(s: Float) { speedLabel.text = activity.getString(R.string.wd_ses_set_pointer_speed, (s * 100).roundToInt()) }
        showSpeed(options.pointerSpeed)
        column.addView(speedLabel)
        column.addView(SeekBar(activity).apply {
            max = SPEEDS.size - 1
            progress = speedIndex(options.pointerSpeed)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) { if (fromUser) { showSpeed(SPEEDS[p]); set(options.copy(pointerSpeed = SPEEDS[p])) } }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        })
        switch(R.string.wd_ses_set_show_cursor, options.showCursor) { o, v -> o.copy(showCursor = v) }
        switch(R.string.wd_ses_set_touch_circles, options.touchCircles) { o, v -> o.copy(touchCircles = v) }
        choice(R.string.wd_ses_set_volume_keys, SessionOptions.VolumeKeys.entries, options.volumeKeys, { volumeLabel(it) }) { o, v -> o.copy(volumeKeys = v) }

        section(R.string.wd_ses_set_section_tools)
        switch(R.string.wd_ses_set_fade_tools, options.fadeTools) { o, v -> o.copy(fadeTools = v) }
        switch(R.string.wd_ses_set_hide_tools, options.toolsHidden) { o, v -> o.copy(toolsHidden = v) }
        switch(R.string.wd_ses_set_haptics, options.haptics) { o, v -> o.copy(haptics = v) }
        column.addView(TextView(activity).apply {
            setText(R.string.wd_ses_gestures_help); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); alpha = 0.7f
            setPadding(0, dp(12), 0, 0)
        })

        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.wd_ses_settings_title, programName))
            .setView(ScrollView(activity).apply { addView(column); isVerticalScrollBarEnabled = true; overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS })
            .setPositiveButton(R.string.wd_close, null)
            .show()
    }

    fun volumeLabel(v: SessionOptions.VolumeKeys) = when (v) {
        SessionOptions.VolumeKeys.NONE -> R.string.wd_ses_volume_none
        SessionOptions.VolumeKeys.PAGE -> R.string.wd_ses_volume_page
        SessionOptions.VolumeKeys.ARROWS -> R.string.wd_ses_volume_arrows
        SessionOptions.VolumeKeys.WHEEL -> R.string.wd_ses_volume_wheel
    }
}
