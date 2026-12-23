package com.windroid.launcher

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import com.windroid.programs.Library
import com.windroid.programs.ProgramRepository
import com.windroid.ui.MainActivity
import com.windroid.ui.ProgramLauncher
import com.winlator.R
import java.io.File
import java.util.concurrent.Executors

/**
 * Home-screen widget with the most recently used programs; tapping one starts it the same way
 * as a launcher shortcut (RunProgramActivity). Updated by [LibraryShortcuts] when the library changes.
 */
class RecentProgramsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        worker.execute {
            try { render(context.applicationContext, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        private val worker = Executors.newSingleThreadExecutor()
        private val SLOTS = intArrayOf(R.id.wd_widget_slot0, R.id.wd_widget_slot1, R.id.wd_widget_slot2, R.id.wd_widget_slot3)
        private val ICONS = intArrayOf(R.id.wd_widget_icon0, R.id.wd_widget_icon1, R.id.wd_widget_icon2, R.id.wd_widget_icon3)
        private val LABELS = intArrayOf(R.id.wd_widget_label0, R.id.wd_widget_label1, R.id.wd_widget_label2, R.id.wd_widget_label3)

        /** Blocking: redraws every placed widget. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, RecentProgramsWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val repo = ProgramRepository(File(context.filesDir, "programs"))
            val all = repo.all()
            val programs = Library.recent(all, SLOTS.size).ifEmpty { all.sortedByDescending { it.addedAt }.take(SLOTS.size) }
            val views = RemoteViews(context.packageName, R.layout.wd_widget_recent)
            val openApp = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.wd_widget_title, openApp)
            views.setOnClickPendingIntent(R.id.wd_widget_empty, openApp)
            views.setViewVisibility(R.id.wd_widget_empty, if (programs.isEmpty()) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.wd_widget_row, if (programs.isEmpty()) View.GONE else View.VISIBLE)
            SLOTS.indices.forEach { i ->
                val p = programs.getOrNull(i)
                if (p == null) { views.setViewVisibility(SLOTS[i], View.INVISIBLE); return@forEach }
                views.setViewVisibility(SLOTS[i], View.VISIBLE)
                views.setTextViewText(LABELS[i], p.name)
                views.setContentDescription(SLOTS[i], context.getString(R.string.wd_lib_run_named, p.name))
                val icon = BitmapFactory.decodeFile(repo.iconFile(p.id).path)?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }
                if (icon != null) views.setImageViewBitmap(ICONS[i], icon) else views.setImageViewResource(ICONS[i], R.mipmap.ic_launcher)
                val run = PendingIntent.getActivity(
                    context, 100 + i, ProgramLauncher.runIntent(context, p.id),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                views.setOnClickPendingIntent(SLOTS[i], run)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
