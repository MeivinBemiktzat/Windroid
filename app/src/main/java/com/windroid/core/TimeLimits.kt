package com.windroid.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/**
 * Daily time limits per program. Usage is counted by the running session (engine/UsageTracker,
 * engine process) into programs/<id>/usage.json; the limit itself is in ProgramPrefs.
 * [remainingMinutes] is the one call the session or the launcher needs.
 */
object TimeLimits {
    // ---- pure logic (unit-tested)

    /** "2026-12-23" for [millis] in [zone]. */
    fun dayKey(millis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val c = Calendar.getInstance(zone).apply { timeInMillis = millis }
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    /** Whole minutes left today, never negative; null when there is no limit. */
    fun remaining(limitMinutes: Int, usedMillis: Long): Int? {
        if (limitMinutes <= 0) return null
        val left = limitMinutes * 60_000L - usedMillis.coerceAtLeast(0)
        return if (left <= 0) 0 else ((left + 59_999) / 60_000).toInt()
    }

    /** Today's usage after adding [addMillis] at [now]; a new day starts from zero. */
    fun accumulate(storedDay: String?, storedMillis: Long, addMillis: Long, now: Long, zone: TimeZone = TimeZone.getDefault()): Pair<String, Long> {
        val today = dayKey(now, zone)
        val base = if (storedDay == today) storedMillis.coerceAtLeast(0) else 0
        return today to (base + addMillis.coerceIn(0, 24 * 3_600_000L))
    }

    fun formatMinutes(minutes: Int): String = if (minutes >= 60) String.format(java.util.Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60) else minutes.toString()

    // ---- storage

    private fun file(context: Context, programId: String) = File(context.filesDir, "programs/$programId/usage.json")

    /** Milliseconds the program ran today. */
    fun usedTodayMillis(context: Context, programId: String, now: Long = System.currentTimeMillis()): Long = runCatching {
        val f = file(context, programId)
        if (!f.isFile) return 0
        val o = JSONObject(f.readText())
        if (o.optString("day") == dayKey(now)) o.optLong("ms") else 0
    }.getOrDefault(0)

    @Synchronized
    fun addUsage(context: Context, programId: String, millis: Long, now: Long = System.currentTimeMillis()) {
        if (programId.isEmpty() || millis <= 0) return
        val f = file(context, programId)
        if (f.parentFile?.isDirectory != true) return
        val old = runCatching { JSONObject(f.readText()) }.getOrNull()
        val (day, total) = accumulate(old?.optString("day"), old?.optLong("ms") ?: 0, millis, now)
        runCatching { f.writeText(JSONObject().put("day", day).put("ms", total).toString()) }
    }

    fun resetToday(context: Context, programId: String) { file(context, programId).delete() }

    /** Gives [minutes] more for today (takes them off today's usage). */
    @Synchronized
    fun grantExtraMinutes(context: Context, programId: String, minutes: Int, now: Long = System.currentTimeMillis()) {
        val used = usedTodayMillis(context, programId, now)
        val left = (used - minutes * 60_000L).coerceAtLeast(0)
        runCatching { file(context, programId).writeText(JSONObject().put("day", dayKey(now)).put("ms", left).toString()) }
    }

    fun limitMinutes(context: Context, programId: String): Int = ProgramPrefs.load(context, programId).dailyLimitMinutes

    /** Minutes the program may still run today, or null if it has no limit. */
    @JvmStatic
    fun remainingMinutes(context: Context, programId: String): Int? =
        remaining(limitMinutes(context, programId), usedTodayMillis(context, programId))
}
