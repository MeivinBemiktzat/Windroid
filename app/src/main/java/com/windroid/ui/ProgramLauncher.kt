package com.windroid.ui

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.windroid.core.DeviceInfo
import com.windroid.engine.EngineSession
import com.windroid.engine.RuntimeInstaller
import com.windroid.programs.Program
import com.windroid.programs.ProgramManager
import com.winlator.R
import com.winlator.XServerDisplayActivity

/** Starts programs, enforcing "engine ready" and "one program session at a time". */
object ProgramLauncher {
    sealed class Result {
        object Started : Result()
        object EngineNotReady : Result()
        object DeviceUnsupported : Result()
        object Missing : Result()
        data class OtherRunning(val name: String) : Result()
        /** settings: the program is locked; ask for the PIN (AppLock.markProgramUnlocked), then start again. */
        object NeedsPin : Result()
        /** settings: today's time limit for the program is used up. */
        data class TimeUp(val limitMinutes: Int) : Result()
    }

    /** Blocking (disk access); call from a background thread, then start the returned intent. */
    fun prepare(context: Context, manager: ProgramManager, program: Program?, presetId: String? = null, openFile: java.io.File? = null): Pair<Result, Intent?> {
        val device = DeviceInfo.detect(context)
        if (!device.supportsEngine) return Result.DeviceUnsupported to null
        if (program == null || !java.io.File(program.unixPath).isFile) return Result.Missing to null
        if (RuntimeInstaller.state(context) != RuntimeInstaller.State.READY) return Result.EngineNotReady to null
        val running = EngineSession.running(context)
        if (running != null) {
            return if (running.programId == program.id) Result.Started to returnToRunningIntent(context)
            else Result.OtherRunning(running.name) to null
        }
        if (com.windroid.core.AppLock.programNeedsUnlock(context, program.id)) return Result.NeedsPin to null
        if (com.windroid.core.TimeLimits.remainingMinutes(context, program.id) == 0) return Result.TimeUp(com.windroid.core.TimeLimits.limitMinutes(context, program.id)) to null
        val preset = presetId?.let { id -> program.presets.firstOrNull { it.id == id } }
        val intent = manager.launchIntent(program, device, preset, openFile) ?: return Result.Missing to null
        return Result.Started to intent
    }

    fun returnToRunningIntent(context: Context): Intent =
        Intent(context, XServerDisplayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Intent used by launcher shortcuts and program-launcher APKs. */
    fun runIntent(context: Context, programId: String, presetId: String? = null): Intent =
        Intent(context, RunProgramActivity::class.java)
            .setAction(RunProgramActivity.ACTION_RUN_PROGRAM)
            .putExtra(ProgramManager.EXTRA_PROGRAM_ID, programId)
            .apply { if (presetId != null) putExtra(ProgramManager.EXTRA_PRESET_ID, presetId) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Pins a home-screen shortcut that starts the program with one of its presets. */
    fun pinPreset(context: Context, manager: ProgramManager, program: Program, preset: com.windroid.programs.LaunchPreset): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val bitmap = BitmapFactory.decodeFile(manager.repository.iconFile(program.id).path)
        val icon = if (bitmap != null) IconCompat.createWithBitmap(bitmap) else IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val label = "${program.name}: ${preset.name}"
        val info = ShortcutInfoCompat.Builder(context, "preset-" + program.id + "-" + preset.id)
            .setShortLabel(label.take(24)).setLongLabel(label.take(60)).setIcon(icon)
            .setIntent(runIntent(context, program.id, preset.id))
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }

    /** Pins a home-screen shortcut (works on launchers that support pinning; no install needed). */
    fun pinShortcut(context: Context, manager: ProgramManager, program: Program): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val bitmap = BitmapFactory.decodeFile(manager.repository.iconFile(program.id).path)
        val icon = if (bitmap != null) IconCompat.createWithBitmap(bitmap) else IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val info = ShortcutInfoCompat.Builder(context, "program-" + program.id)
            .setShortLabel(program.name.take(24))
            .setLongLabel(program.name)
            .setIcon(icon)
            .setIntent(runIntent(context, program.id))
            .build()
        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }
}
