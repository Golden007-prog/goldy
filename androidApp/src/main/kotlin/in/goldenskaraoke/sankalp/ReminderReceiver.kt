package `in`.goldenskaraoke.sankalp

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import java.util.UUID

/** An explicit broadcast survives activity teardown and process eviction. Alarms expire on reboot. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION || !intent.hasExtra(ID)) return
        if (!ReminderPolicy.canDeliver(intent.getStringExtra(OWNER), currentOwner(context))) return
        val title = intent.getStringExtra(TITLE) ?: return
        val body = intent.getStringExtra(BODY) ?: return
        NotificationHelper.postReminder(context, intent.getIntExtra(ID, 0), title, body)
    }

    companion object {
        private const val ACTION = "in.goldenskaraoke.sankalp.REMINDER"
        private const val OWNER = "owner"
        private const val ID = "id"
        private const val TITLE = "title"
        private const val BODY = "body"

        fun currentOwner(context: Context): String? {
            val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            if (prefs.getString("auth_access_token", null).isNullOrBlank()) return null
            return prefs.getString("auth_user_id", null)?.takeIf { it.isNotBlank() }
        }

        fun schedule(context: Context, id: Int, title: String, body: String, delayMinutes: Int): Boolean {
            val app = context.applicationContext
            val owner = currentOwner(app) ?: return false
            if (!ReminderPolicy.safeText(title) || !ReminderPolicy.safeText(body)) return false
            if (delayMinutes == 0) return NotificationHelper.postReminder(app, id, title, body)
            val trigger = ReminderPolicy.triggerAt(SystemClock.elapsedRealtime(), delayMinutes) ?: return false
            if (!NotificationHelper.canPostReminder(app)) return false
            val alarm = app.getSystemService(AlarmManager::class.java) ?: return false
            val intent = Intent(app, ReminderReceiver::class.java).apply {
                action = ACTION
                // UI list indices can recur. Keep each request distinct without exposing account IDs in the URI.
                data = Uri.parse("goldy-reminder:${UUID.randomUUID()}")
                putExtra(OWNER, owner)
                putExtra(ID, id)
                putExtra(TITLE, title.take(160))
                putExtra(BODY, body.take(1024))
            }
            return try {
                val pending = PendingIntent.getBroadcast(
                    app, id, intent, PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
                )
                alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pending)
                true
            } catch (_: SecurityException) {
                false
            } catch (_: IllegalStateException) {
                // Some devices cap the number of pending alarms per app.
                false
            }
        }
    }
}
