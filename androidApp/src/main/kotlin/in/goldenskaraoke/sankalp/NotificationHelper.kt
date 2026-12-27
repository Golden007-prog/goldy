package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat

object NotificationHelper {
    const val CHANNEL_ID = "skydive_overlay_hud"
    const val REMINDER_CHANNEL_ID = "goldy_life_reminders"
    const val NOTIF_ID = 1008

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Goldy Hands-Free Assistant",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Keeps Goldy's slim edge bar responsive over other apps."
                    }
                )
            }
            if (nm.getNotificationChannel(REMINDER_CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        REMINDER_CHANNEL_ID,
                        "Goldy Reminders",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Daily study, workout, offer alerts, and family greeting reminders."
                    }
                )
            }
        }
    }

    fun buildNotification(context: Context, text: String = "Goldy Hands-Free active · Tap Stop to pause"): Notification {
        ensureChannel(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            context,
            1,
            Intent(context, SkydiveOverlayService::class.java).setAction(SkydiveOverlayService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Goldy Assistant")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .addAction(R.drawable.ic_cursor, "Cursor", CursorTileService.pending(context))
            .build()
    }

    fun canPostReminder(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return nm.areNotificationsEnabled() &&
            nm.getNotificationChannel(REMINDER_CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun dismissReminder(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(REMINDER_CHANNEL_ID, id)
    }

    fun dismissReminders(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.activeNotifications.filter { it.notification.channelId == REMINDER_CHANNEL_ID }
            .forEach { nm.cancel(it.tag, it.id) }
    }

    fun postReminder(context: Context, id: Int, title: String, body: String, route: String? = null): Boolean {
        if (!canPostReminder(context)) return false
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            context,
            id,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                action = "in.goldenskaraoke.sankalp.REMINDER.$id"
                putExtra(ReminderReceiver.ROUTE, route)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(context, REMINDER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        return try {
            nm.notify(REMINDER_CHANNEL_ID, id, notif)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
