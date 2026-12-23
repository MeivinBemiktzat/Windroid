package com.windroid.engine

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.util.TypedValue
import android.widget.TextView
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Small live readout shown over a running program: memory used by the program (all its Wine
 * processes), free memory on the phone, CPU use of the program, frames per second of the busiest
 * window, battery level and temperature, with a small CPU graph of the last minute.
 * Tap it to switch between the full and the compact view.
 * Reads only this app's own processes (/proc/<pid> of the same user), refreshed every second.
 */
@SuppressLint("ViewConstructor", "SetTextI18n")
class ResourceMeterView(context: Context) : TextView(context) {
    private var lastCpuTicks = -1L
    private var lastTime = 0L
    private val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private val history = History(60)
    private var compact = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_COMPACT, false)
    private val graphHeight = 14 * resources.displayMetrics.density
    private val graphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * resources.displayMetrics.density; color = Color.rgb(79, 195, 247)
    }
    private val graphFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(70, 79, 195, 247) }
    private val path = Path()
    private val ticker = object : Runnable {
        override fun run() { update(); postDelayed(this, 1000) }
    }

    init {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        val pad = (6 * resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, pad / 2 + graphHeight.toInt() + pad / 2)
        background = GradientDrawable().apply { cornerRadius = pad.toFloat(); setColor(Color.argb(170, 0, 0, 0)) }
        textDirection = TEXT_DIRECTION_LOCALE
        contentDescription = context.getString(com.winlator.R.string.wd_overlay_meter)
        setOnClickListener {
            compact = !compact
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_COMPACT, compact).apply()
            update()
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); frames.clear(); post(ticker) }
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
        val fps = if (lastTime > 0 && now > lastTime) (takeFrames() * 1000.0 / (now - lastTime)).toInt() else { takeFrames(); 0 }
        lastCpuTicks = ticks; lastTime = now
        history.add(cpu.toFloat())

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it != Int.MIN_VALUE }?.let { it / 10.0 }
        val level = battery?.let { b ->
            val l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val s = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (l >= 0 && s > 0) l * 100 / s else null
        }
        text = buildString {
            append(context.getString(com.winlator.R.string.wd_meter_cpu, cpu.toInt()))
            append("  ·  ").append(context.getString(com.winlator.R.string.wd_ses_meter_fps, fps))
            if (!compact) {
                append("  ·  ").append(context.getString(com.winlator.R.string.wd_meter_program, rssKb / 1024))
                append("  ·  ").append(context.getString(com.winlator.R.string.wd_meter_free, mi.availMem / (1024 * 1024), mi.totalMem / (1024 * 1024)))
                if (level != null) append("  ·  ").append(context.getString(com.winlator.R.string.wd_ses_meter_battery, level))
                if (temp != null) { append("  ·  "); append(context.getString(com.winlator.R.string.wd_meter_temp, temp)) }
            }
        }
        if (mi.lowMemory) setTextColor(Color.rgb(255, 183, 77)) else setTextColor(Color.WHITE)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val values = history.values()
        if (values.size < 2) return
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val bottom = height - paddingTop.toFloat() / 2 - 1
        val top = bottom - graphHeight
        val step = (right - left) / (history.capacity - 1)
        val startX = right - step * (values.size - 1)
        path.reset()
        values.forEachIndexed { i, v ->
            val x = startX + step * i
            val y = bottom - (v / 100f) * (bottom - top)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, graphPaint)
        path.lineTo(right, bottom); path.lineTo(startX, bottom); path.close()
        canvas.drawPath(path, graphFill)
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

    /** A fixed-size ring of the latest samples (pure, unit-tested). */
    class History(val capacity: Int) {
        private val data = FloatArray(capacity)
        private var count = 0
        private var next = 0
        fun add(v: Float) { data[next] = v; next = (next + 1) % capacity; if (count < capacity) count++ }
        fun values(): List<Float> = List(count) { i -> data[(next - count + i + capacity) % capacity] }
    }

    companion object {
        private const val PREFS = "windroid_overlay"
        private const val KEY_COMPACT = "meter_compact"
        private val frames = ConcurrentHashMap<Int, AtomicInteger>()

        /** Called for every window content update; the busiest window's count is the FPS. */
        @JvmStatic
        fun onWindowFrame(windowId: Int) {
            if (frames.size > 256) frames.clear()
            frames.getOrPut(windowId) { AtomicInteger() }.incrementAndGet()
        }

        private fun takeFrames(): Int {
            val max = frames.values.maxOfOrNull { it.getAndSet(0) } ?: 0
            if (frames.size > 64) frames.clear()
            return max
        }
    }
}
