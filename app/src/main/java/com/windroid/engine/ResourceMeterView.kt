package com.windroid.engine

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.util.TypedValue
import android.widget.TextView
import java.io.File

/**
 * Small live readout shown over a running program: memory used by the program (all its Wine
 * processes), free memory on the phone, CPU use of the program, and the battery temperature.
 * Reads only this app's own processes (/proc/<pid> of the same user), refreshed every second.
 */
@SuppressLint("ViewConstructor", "SetTextI18n")
class ResourceMeterView(context: Context) : TextView(context) {
    private var lastCpuTicks = -1L
    private var lastTime = 0L
    private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private val ticker = object : Runnable {
        override fun run() { update(); postDelayed(this, 1000) }
    }

    init {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        val pad = (6 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 2)
        background = GradientDrawable().apply { cornerRadius = pad.toFloat(); setColor(Color.argb(170, 0, 0, 0)) }
        textDirection = TEXT_DIRECTION_LOCALE
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(ticker) }
    override fun onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow() }

    private fun update() {
        val pids = ownPids()
        val rssKb = pids.sumOf { pid -> statusValueKb(pid, "VmRSS") }
        val ticks = pids.sumOf { cpuTicks(it) }
        val now = android.os.SystemClock.elapsedRealtime()
        val cpu = if (lastCpuTicks >= 0 && now > lastTime) {
            // Clock ticks are 1/100 s on Android.
            ((ticks - lastCpuTicks) * 10.0 / (now - lastTime) * 100.0 / cores).coerceIn(0.0, 100.0)
        } else 0.0
        lastCpuTicks = ticks; lastTime = now

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10.0 }

        text = buildString {
            append(context.getString(com.winlator.R.string.wd_meter_program, rssKb / 1024))
            append("  ·  ")
            append(context.getString(com.winlator.R.string.wd_meter_free, mi.availMem / (1024 * 1024), mi.totalMem / (1024 * 1024)))
            append("  ·  ")
            append(context.getString(com.winlator.R.string.wd_meter_cpu, cpu.toInt()))
            if (temp != null) { append("  ·  "); append(context.getString(com.winlator.R.string.wd_meter_temp, temp)) }
        }
    }

    /** Processes of this app (the engine and the Windows programs it runs). */
    private fun ownPids(): List<Int> {
        val uid = android.os.Process.myUid()
        return File("/proc").listFiles()?.mapNotNull { it.name.toIntOrNull() }?.filter { pid ->
            runCatching { File("/proc/$pid/status").useLines { lines -> lines.first { it.startsWith("Uid:") } }.split(Regex("\\s+"))[1].toInt() == uid }.getOrDefault(false)
        } ?: emptyList()
    }

    private fun statusValueKb(pid: Int, key: String): Long = runCatching {
        File("/proc/$pid/status").useLines { lines -> lines.first { it.startsWith("$key:") } }.split(Regex("\\s+"))[1].toLong()
    }.getOrDefault(0L)

    private fun cpuTicks(pid: Int): Long = runCatching {
        val stat = File("/proc/$pid/stat").readText()
        val fields = stat.substringAfterLast(')').trim().split(' ')
        fields[11].toLong() + fields[12].toLong()   // utime + stime
    }.getOrDefault(0L)
}
