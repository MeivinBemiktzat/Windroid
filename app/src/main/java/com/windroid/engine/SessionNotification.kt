package com.windroid.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.winlator.R
import com.winlator.XServerDisplayActivity

/**
 * The notification shown while a program runs ("Return" / "Close program"), and the one shown when
 * a program closed unexpectedly ("Run again"). When Android does not allow notifications, nothing
 * is shown and nothing else changes.
 */
object SessionNotification {
    const val ACTION_CLOSE = "com.windroid.action.CLOSE_PROGRAM"
    private const val CHANNEL_RUNNING = "windroid_session"
    private const val CHANNEL_ENDED = "windroid_session_ended"
    private const val ID_RUNNING = 0x5E55
    private const val ID_ENDED = 0x5E56

    @Volatile private var programName: String? = null
    @Volatile private var startedAt = 0L

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = manager(context)
        if (nm.getNotificationChannel(CHANNEL_RUNNING) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_RUNNING, context.getString(R.string.wd_ses_channel_running), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            })
        }
        if (nm.getNotificationChannel(CHANNEL_ENDED) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ENDED, context.getString(R.string.wd_ses_channel_ended), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun canNotify(context: Context) = runCatching { manager(context).areNotificationsEnabled() }.getOrDefault(false)

    private fun returnIntent(context: Context): PendingIntent = PendingIntent.getActivity(context, 1,
        Intent(context, XServerDisplayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun closeIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 2,
        Intent(ACTION_CLOSE).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** The running-program notification (also used by the background-protection service). */
    @JvmStatic
    fun build(context: Context): Notification? {
        val name = programName ?: return null
        ensureChannels(context)
        return NotificationCompat.Builder(context, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.icon_notification)
            .setContentTitle(name)
            .setContentText(context.getString(R.string.wd_ses_notification_running))
            .setWhen(startedAt).setUsesChronometer(true).setShowWhen(true)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(returnIntent(context))
            .addAction(0, context.getString(R.string.wd_ses_return), returnIntent(context))
            .addAction(0, context.getString(R.string.wd_ses_close_program), closeIntent(context))
            .build()
    }

    /** Shows the running notification (unless the background-protection service already shows it). */
    fun show(context: Context, name: String, start: Long, viaForegroundService: Boolean) {
        programName = name
        startedAt = start
        manager(context).cancel(ID_ENDED)
        if (viaForegroundService || !canNotify(context)) return
        build(context)?.let { runCatching { manager(context).notify(ID_RUNNING, it) } }
    }

    fun hide(context: Context) {
        programName = null
        runCatching { manager(context).cancel(ID_RUNNING) }
    }

    /** "<program> closed unexpectedly" with a "Run again" button that starts the same session again. */
    fun showEndedUnexpectedly(context: Context, name: String, relaunch: Intent) {
        if (!canNotify(context)) return
        ensureChannels(context)
        val again = PendingIntent.getActivity(context, 3, Intent(relaunch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, CHANNEL_ENDED)
            .setSmallIcon(R.drawable.icon_notification)
            .setContentTitle(context.getString(R.string.wd_ses_ended_title, name))
            .setContentText(context.getString(R.string.wd_ses_ended_body))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.wd_ses_ended_body)))
            .setAutoCancel(true)
            .setContentIntent(again)
            .addAction(0, context.getString(R.string.wd_ses_run_again), again)
            .build()
        runCatching { manager(context).notify(ID_ENDED, n) }
    }
}
