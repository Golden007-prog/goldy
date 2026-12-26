package `in`.goldenskaraoke.sankalp

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import org.json.JSONObject
import java.util.UUID

/** Appointment data stays in private storage. Alarm intents carry only an opaque revision and a numeric ID. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val pending = goAsync()
                Thread {
                    try { restore(app) } finally { pending.finish() }
                }.start()
            }
            ACTION -> {
                val revision = intent.data?.schemeSpecificPart ?: return
                if (intent.hasExtra(ID)) deliver(app, intent.getIntExtra(ID, 0), revision)
            }
        }
    }

    private data class Appointment(
        val owner: String, val id: Int, val due: Long, val token: String,
        val title: String, val body: String, val route: String?
    ) {
        val key get() = "$owner:$id"

        fun encode(): String = JSONObject().apply {
            put("owner", owner)
            put("id", id)
            put("due", due)
            put("token", token)
            put("title", title)
            put("body", body)
            put("route", route.orEmpty())
        }.toString()
    }

    companion object {
        private const val ACTION = "in.goldenskaraoke.sankalp.REMINDER"
        private const val ID = "id"
        private const val STORE = "goldy_pending_alerts"
        const val ROUTE = "goldy_goal_route"

        fun currentOwner(context: Context): String? {
            val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            if (prefs.getString("auth_access_token", null).isNullOrBlank()) return null
            return prefs.getString("auth_user_id", null)?.takeIf { it.isNotBlank() }
        }

        private fun decode(raw: String?): Appointment? = runCatching {
            val obj = JSONObject(raw ?: return null)
            Appointment(obj.getString("owner"), obj.getInt("id"), obj.getLong("due"), obj.getString("token"),
                obj.getString("title"), obj.getString("body"), obj.optString("route").takeIf { it.isNotEmpty() })
                .takeIf { it.owner.isNotBlank() && it.token.isNotBlank() && it.due > 0 &&
                    ReminderPolicy.safeText(it.title) && ReminderPolicy.safeText(it.body) &&
                    (it.route == null || ReminderPolicy.destination(it.route) != null) }
        }.getOrNull()

        private fun pending(context: Context, item: Appointment, lookup: Boolean): PendingIntent? {
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION
                data = Uri.parse("goldy-reminder:${item.token}")
                putExtra(ID, item.id)
            }
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
            return PendingIntent.getBroadcast(context, item.id, intent,
                if (lookup) flags or PendingIntent.FLAG_NO_CREATE else flags)
        }

        fun preciseTiming(context: Context): Boolean = android.os.Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

        fun restoreAsync(context: Context) {
            val app = context.applicationContext
            Thread({ restore(app) }, "GoldyReminderRestore").start()
        }

        private fun arm(context: Context, item: Appointment): Boolean = runCatching {
            val alarm = context.getSystemService(AlarmManager::class.java) ?: return false
            val trigger = pending(context, item, lookup = false) ?: return false
            if (preciseTiming(context)) {
                try {
                    alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.due, trigger)
                    return@runCatching true
                } catch (_: SecurityException) {
                    // Access can change after canScheduleExactAlarms(). Keep the inexact fallback.
                }
            }
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.due, trigger)
            true
        }.getOrDefault(false)

        private fun disarm(context: Context, item: Appointment) {
            runCatching {
                val trigger = pending(context, item, lookup = true) ?: return
                context.getSystemService(AlarmManager::class.java)?.cancel(trigger)
                trigger.cancel()
            }
        }

        @Synchronized
        fun schedule(context: Context, id: Int, title: String, body: String, delayMinutes: Int, route: String? = null): Boolean {
            if (route != null && ReminderPolicy.destination(route) == null) return false
            val app = context.applicationContext
            if (currentOwner(app) == null) return false
            if (!ReminderPolicy.safeText(title) || !ReminderPolicy.safeText(body)) return false
            if (delayMinutes == 0) return NotificationHelper.postReminder(app, id, title, body, route)
            val due = ReminderPolicy.triggerAt(System.currentTimeMillis(), delayMinutes) ?: return false
            if (!NotificationHelper.canPostReminder(app)) return false
            return scheduleAt(app, id, title, body, due, route)
        }

        @Synchronized
        fun scheduleAt(context: Context, id: Int, title: String, body: String, due: Long, route: String?): Boolean {
            val app = context.applicationContext
            val owner = currentOwner(app) ?: return false
            if (due <= System.currentTimeMillis() || !NotificationHelper.canPostReminder(app)) return false
            if (route != null && ReminderPolicy.destination(route) == null) return false
            if (!ReminderPolicy.safeText(title) || !ReminderPolicy.safeText(body)) return false
            val item = Appointment(owner, id, due, UUID.randomUUID().toString(), title.take(160), body.take(1024), route)
            val prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val old = decode(prefs.getString(item.key, null))
            // Arm first. A rejected replacement must leave the original reminder in place.
            if (!arm(app, item)) return false
            if (!ReminderPolicy.canDeliver(owner, currentOwner(app)) ||
                !prefs.edit().putString(item.key, item.encode()).commit()) {
                disarm(app, item)
                prefs.edit().putString(item.key, old?.encode()).apply()
                return false
            }
            if (old != null) disarm(app, old)
            NotificationHelper.dismissReminder(app, id)
            return true
        }

        @Synchronized
        fun cancel(context: Context, id: Int) {
            val app = context.applicationContext
            val owner = currentOwner(app) ?: return
            val prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val key = "$owner:$id"
            val item = decode(prefs.getString(key, null))
            if (item != null && item.key == key && ReminderPolicy.canDeliver(item.owner, currentOwner(app))) {
                prefs.edit().remove(key).commit()
                disarm(app, item)
            }
            if (owner == currentOwner(app)) NotificationHelper.dismissReminder(app, id)
        }

        @Synchronized
        private fun deliver(app: Context, id: Int, revision: String) {
            val owner = currentOwner(app) ?: return
            val prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            val key = "$owner:$id"
            val item = decode(prefs.getString(key, null)) ?: return
            // A canceled/replaced intent may already be queued when AlarmManager.cancel runs.
            if (item.key != key || !ReminderPolicy.isCurrent(item.owner, currentOwner(app), item.token, revision)) return
            prefs.edit().remove(key).apply()
            NotificationHelper.postReminder(app, id, item.title, item.body, item.route)
        }

        private fun restore(app: Context) {
            val prefs = app.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            for (key in prefs.all.keys) synchronized(this) {
                val item = decode(prefs.getString(key, null))
                if (item == null || item.key != key || item.due <= System.currentTimeMillis() - 3_600_000L) {
                    prefs.edit().remove(key).apply()
                } else if (item.due > System.currentTimeMillis()) {
                    // A user may sign in again before the alert. Delivery always re-checks the owner.
                    arm(app, item)
                }
            }
        }
    }
}
