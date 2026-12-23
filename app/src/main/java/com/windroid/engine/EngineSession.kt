package com.windroid.engine

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Process
import com.windroid.programs.ProgramManager
import java.io.File

/**
 * Tracks which program the engine process (":engine") is running. The engine runs one program
 * session at a time (one X server, one Wine runtime); the UI process reads this to offer
 * "switch to the running program" instead of starting a second, conflicting session.
 */
object EngineSession {
    private fun stateFile(context: Context) = File(context.filesDir, "engine-session")

    data class Running(val programId: String, val name: String, val pid: Int)

    @JvmStatic
    fun onStart(activity: Activity, intent: Intent) {
        val id = intent.getStringExtra(ProgramManager.EXTRA_PROGRAM_ID) ?: ""
        val name = intent.getStringExtra(ProgramManager.EXTRA_PROGRAM_NAME) ?: ""
        stateFile(activity).writeText("$id\n${Process.myPid()}\n$name")
        if (name.isNotEmpty()) applyTaskDescription(activity, id, name)
        UsageTracker.start(activity, id)
    }

    @JvmStatic
    fun onExit(context: Context) {
        UsageTracker.stop(context)
        stateFile(context).delete()
    }

    /** The program currently running in the engine process, or null. */
    fun running(context: Context): Running? {
        val file = stateFile(context)
        if (!file.isFile) return null
        val lines = file.readText().split('\n')
        if (lines.size < 2) return null
        val pid = lines[1].toIntOrNull() ?: return null
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val alive = am.runningAppProcesses?.any { it.pid == pid && it.processName.endsWith(":engine") } == true
        if (!alive) {
            file.delete()
            return null
        }
        return Running(lines[0], lines.getOrElse(2) { "" }, pid)
    }

    /** Shows the program's own name and icon in Android's recent-apps screen. */
    @Suppress("DEPRECATION")
    private fun applyTaskDescription(activity: Activity, programId: String, name: String) {
        val icon = runCatching {
            BitmapFactory.decodeFile(File(activity.filesDir, "programs/$programId/icon.png").path)
        }.getOrNull()
        val description = if (Build.VERSION.SDK_INT >= 33 && icon == null) {
            ActivityManager.TaskDescription.Builder().setLabel(name).build()
        } else {
            ActivityManager.TaskDescription(name, icon)
        }
        activity.setTaskDescription(description)
    }
}
