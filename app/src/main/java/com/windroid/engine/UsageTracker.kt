package com.windroid.engine

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.windroid.core.TimeLimits
import com.winlator.R

/**
 * Counts how long each program runs (engine process), once a minute, for the daily time limits.
 * Shows a gentle notice five minutes before the limit and when it is reached; it never closes the
 * program by itself (unsaved work stays safe), the next start is blocked instead.
 */
object UsageTracker {
    private val handler = Handler(Looper.getMainLooper())
    private var programId = ""
    private var lastTick = 0L
    private var warned5 = false
    private var warned0 = false
    private var appContext: Context? = null

    private val tick = object : Runnable {
        override fun run() {
            flush()
            handler.postDelayed(this, 60_000)
        }
    }

    @JvmStatic
    fun start(activity: Activity, id: String) {
        stop(activity)
        if (id.isEmpty()) return
        appContext = activity.applicationContext
        programId = id
        lastTick = SystemClock.elapsedRealtime()
        val left = TimeLimits.remainingMinutes(activity, id)
        warned5 = left != null && left <= 5
        warned0 = left != null && left <= 0
        handler.postDelayed(tick, 60_000)
    }

    @JvmStatic
    fun stop(context: Context) {
        handler.removeCallbacks(tick)
        if (programId.isNotEmpty()) flush()
        programId = ""
    }

    private fun flush() {
        val context = appContext ?: return
        val id = programId.takeIf { it.isNotEmpty() } ?: return
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastTick
        lastTick = now
        Thread {
            TimeLimits.addUsage(context, id, elapsed)
            val left = TimeLimits.remainingMinutes(context, id) ?: return@Thread
            val text = when {
                left <= 0 && !warned0 -> { warned0 = true; context.getString(R.string.wd_set_time_up_now) }
                left in 1..5 && !warned5 -> { warned5 = true; context.getString(R.string.wd_set_time_left_warning, left) }
                else -> null
            }
            if (text != null) handler.post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        }.start()
    }
}
