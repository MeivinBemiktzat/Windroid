package com.windroid.launcher

import android.content.Context
import android.graphics.BitmapFactory
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.windroid.programs.Library
import com.windroid.programs.Program
import com.windroid.programs.ProgramRepository
import com.windroid.ui.ProgramLauncher
import com.winlator.R
import java.io.File

/**
 * Keeps what Android shows outside the app in step with the library: the dynamic shortcuts of
 * the most recently used programs (long-press on Windroid's icon) and the home-screen widget.
 */
object LibraryShortcuts {
    const val RECENT_COUNT = 4
    private const val PREFIX = "recent-"
    @Volatile private var lastSignature: String? = null

    /** Blocking (reads icons); call from a background thread after the library changed. */
    fun update(context: Context, programs: List<Program>? = null) {
        val app = context.applicationContext
        val repo = ProgramRepository(File(app.filesDir, "programs"))
        val list = programs ?: repo.all()
        val recent = Library.recent(list.filter { !it.setupPending || it.launchCount == 0 }, RECENT_COUNT)
            .ifEmpty { list.sortedByDescending { it.addedAt }.take(RECENT_COUNT) }
        val signature = recent.joinToString("|") { it.id + ":" + it.name + ":" + repo.iconFile(it.id).lastModified() }
        if (signature != lastSignature) {
            runCatching { setDynamic(app, repo, recent) }.onSuccess { lastSignature = signature }
        }
        runCatching { RecentProgramsWidget.updateAll(app) }
    }

    private fun setDynamic(context: Context, repo: ProgramRepository, recent: List<Program>) {
        val max = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(1)
        val shortcuts = recent.take(minOf(RECENT_COUNT, max)).mapIndexed { rank, p ->
            val bmp = BitmapFactory.decodeFile(repo.iconFile(p.id).path)
            ShortcutInfoCompat.Builder(context, PREFIX + p.id)
                .setShortLabel(p.name.take(24).ifEmpty { "?" })
                .setLongLabel(p.name.take(60).ifEmpty { "?" })
                .setIcon(if (bmp != null) IconCompat.createWithBitmap(bmp) else IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(ProgramLauncher.runIntent(context, p.id))
                .setRank(rank)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    /** A program was removed: its shortcuts (recent, pinned, presets) stop working with a clear message. */
    fun onRemoved(context: Context, program: Program) {
        val ids = listOf(PREFIX + program.id, "program-" + program.id) + program.presets.map { "preset-" + program.id + "-" + it.id }
        runCatching { ShortcutManagerCompat.removeDynamicShortcuts(context, ids) }
        runCatching { ShortcutManagerCompat.disableShortcuts(context, ids, context.getString(R.string.wd_lib_shortcut_removed)) }
        lastSignature = null
    }

    /** A program was renamed or its icon changed: pinned shortcuts get the new name. */
    fun onChanged(context: Context, program: Program) {
        lastSignature = null
        val repo = ProgramRepository(File(context.applicationContext.filesDir, "programs"))
        val bmp = BitmapFactory.decodeFile(repo.iconFile(program.id).path)
        val info = ShortcutInfoCompat.Builder(context, "program-" + program.id)
            .setShortLabel(program.name.take(24).ifEmpty { "?" }).setLongLabel(program.name.take(60).ifEmpty { "?" })
            .setIcon(if (bmp != null) IconCompat.createWithBitmap(bmp) else IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(ProgramLauncher.runIntent(context, program.id))
            .build()
        runCatching { ShortcutManagerCompat.updateShortcuts(context, listOf(info)) }
    }
}
