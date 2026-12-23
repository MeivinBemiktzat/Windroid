package com.windroid.engine

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Activity log: one record per program session (when it started, how long it ran, how long it took
 * to load and how it ended). Stored only on the device (files/usage-log.json), never sent anywhere.
 *
 * While a session runs, a small "live" file is refreshed every minute; if the engine is killed
 * (out of memory, swiped away) the next start finds it and records the session as interrupted.
 */
object UsageLog {
    const val MAX_RECORDS = 400

    enum class Outcome { NORMAL, ERROR, CRASHED, INTERRUPTED }

    data class Record(
        val programId: String,
        val name: String,
        val start: Long,
        val durationMs: Long,
        val loadMs: Long = 0,
        val exitCode: Long? = null,
        val outcome: Outcome = Outcome.NORMAL,
    )

    data class Totals(val programId: String, val name: String, val totalMs: Long, val sessions: Int, val lastStart: Long)

    fun file(context: Context) = File(context.filesDir, "usage-log.json")
    private fun liveFile(context: Context) = File(context.filesDir, "usage-live.json")

    // ── Pure parts ─────────────────────────────────────────────────────────────

    fun toJson(records: List<Record>): String = JSONArray().apply {
        records.forEach { r ->
            put(JSONObject().put("id", r.programId).put("name", r.name).put("start", r.start).put("duration", r.durationMs)
                .put("load", r.loadMs).put("outcome", r.outcome.name).apply { r.exitCode?.let { put("exit", it) } })
        }
    }.toString()

    fun fromJson(text: String?): List<Record> {
        val array = runCatching { JSONArray(text ?: return emptyList()) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Record(
                programId = id,
                name = o.optString("name"),
                start = o.optLong("start"),
                durationMs = o.optLong("duration").coerceAtLeast(0),
                loadMs = o.optLong("load").coerceAtLeast(0),
                exitCode = if (o.has("exit")) o.optLong("exit") else null,
                outcome = runCatching { Outcome.valueOf(o.optString("outcome")) }.getOrDefault(Outcome.NORMAL),
            )
        }
    }

    /** Newest first, at most [MAX_RECORDS]. */
    fun appended(records: List<Record>, record: Record): List<Record> = (listOf(record) + records).sortedByDescending { it.start }.take(MAX_RECORDS)

    /** Total time per program, the most used first. The name is the most recent one seen. */
    fun totals(records: List<Record>): List<Totals> = records.groupBy { it.programId }.map { (id, list) ->
        val latest = list.maxByOrNull { it.start }!!
        Totals(id, latest.name, list.sumOf { it.durationMs }, list.size, latest.start)
    }.sortedWith(compareByDescending<Totals> { it.totalMs }.thenByDescending { it.lastStart })

    /**
     * How a session ended, from the program's exit code (wdhelper status): NTSTATUS error codes
     * (0xC0000000 and up) and breakpoints are crashes; a failure to start or another non-zero code
     * is an error (many programs return small non-zero codes on purpose, so those count as errors only).
     */
    fun outcomeOf(exitCode: Long?, startFailed: Boolean): Outcome = when {
        startFailed -> Outcome.ERROR
        exitCode == null || exitCode == 0L -> Outcome.NORMAL
        exitCode >= 0xC0000000L || exitCode == 0x80000003L -> Outcome.CRASHED
        else -> Outcome.ERROR
    }

    /** Hours, minutes, seconds of a duration. */
    fun parts(ms: Long): Triple<Long, Long, Long> {
        val s = (ms.coerceAtLeast(0) + 500) / 1000
        return Triple(s / 3600, (s % 3600) / 60, s % 60)
    }

    /** "1:05:09" / "5:09": a running timer. */
    fun clock(ms: Long): String {
        val (h, m, s) = parts(ms)
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** Load time in seconds with one decimal under 10 s ("3.4"), whole seconds above. */
    fun seconds(ms: Long): String = if (ms < 10_000) "%.1f".format(java.util.Locale.US, ms / 1000.0) else ((ms + 500) / 1000).toString()

    // ── Storage ────────────────────────────────────────────────────────────────

    @Synchronized
    fun load(context: Context): List<Record> {
        val f = file(context)
        return if (f.isFile) fromJson(runCatching { f.readText() }.getOrNull()) else emptyList()
    }

    @Synchronized
    fun append(context: Context, record: Record) = write(context, appended(load(context), record))

    @Synchronized
    fun clear(context: Context) { file(context).delete() }

    @Synchronized
    fun clear(context: Context, programId: String) = write(context, load(context).filterNot { it.programId == programId })

    fun forProgram(context: Context, programId: String): List<Record> = load(context).filter { it.programId == programId }

    private fun write(context: Context, records: List<Record>) {
        val f = file(context)
        runCatching {
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(toJson(records))
            if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
        }
    }

    /** Marks a session as running (refreshed by [heartbeat]). */
    fun markLive(context: Context, programId: String, name: String, start: Long, loadMs: Long) {
        runCatching {
            liveFile(context).writeText(JSONObject().put("id", programId).put("name", name).put("start", start)
                .put("alive", System.currentTimeMillis()).put("load", loadMs).toString())
        }
    }

    fun clearLive(context: Context) { liveFile(context).delete() }

    /**
     * A session whose engine stopped without closing it (killed by Android, crashed): records it as
     * interrupted and returns it, or null. Called when the next session starts.
     */
    @JvmStatic
    fun recoverInterrupted(context: Context): Record? {
        val f = liveFile(context)
        if (!f.isFile) return null
        val o = runCatching { JSONObject(f.readText()) }.getOrNull()
        f.delete()
        val id = o?.optString("id")?.takeIf { it.isNotEmpty() } ?: return null
        val start = o.optLong("start")
        val record = Record(id, o.optString("name"), start, (o.optLong("alive") - start).coerceAtLeast(0), o.optLong("load"), null, Outcome.INTERRUPTED)
        append(context, record)
        return record
    }
}
