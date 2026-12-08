package com.windroid.engine

import android.content.Context
import android.content.Intent
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Collects what went wrong while a program ran (engine process) and saves it next to the program
 * (programs/<id>/last-run.json). When there is something to explain, the program's page opens
 * with the explanation and the fix after the program closes.
 */
object RunReport {
    const val EXTRA_SHOW_PROBLEMS = "windroid_show_problems"
    private val found = ConcurrentLinkedQueue<ProblemDetector.Problem>()

    fun file(context: Context, programId: String) = File(context.filesDir, "programs/$programId/last-run.json")

    @JvmStatic
    fun onOutputLine(line: String) {
        if (found.size >= 20) return
        ProblemDetector.parseLine(line)?.let { if (it !in found) found.add(it) }
    }

    /** Saves the report; returns the intent that shows it, or null when the run had no problems. */
    @JvmStatic
    fun finish(context: Context, programId: String, containerRootDir: File): Intent? {
        if (programId.isEmpty()) return null
        val all = found.toList() + (WdHelper.readStatus(containerRootDir)?.let { ProblemDetector.fromStatus(it) } ?: emptyList())
        val problems = ProblemDetector.combine(all)
        ProblemDetector.save(file(context, programId), problems)
        if (problems.isEmpty()) return null
        return Intent().setClassName(context, "com.windroid.ui.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_SHOW_PROBLEMS, programId)
    }

    fun load(context: Context, programId: String): List<ProblemDetector.Problem> = ProblemDetector.load(file(context, programId))

    fun clear(context: Context, programId: String) { file(context, programId).delete() }
}
