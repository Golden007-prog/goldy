package `in`.goldenskaraoke.sankalp

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Watches incoming WhatsApp & WhatsApp Business voice call notifications.
 * When Goldy Call Autopilot is enabled, triggers the Answer PendingIntent immediately,
 * blocks user's mic, and hands over to GoldyClonedCallAutopilot.
 */
class GoldyNotificationListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var isConnected: Boolean = false
        private val CALL_PACKAGES = setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.google.android.dialer",
            "com.samsung.android.incallui"
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.initContext(applicationContext)
        isConnected = true
    }

    override fun onListenerDisconnected() {
        isConnected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in CALL_PACKAGES) return
        val notif = sbn.notification ?: return
        val isCall = notif.category == Notification.CATEGORY_CALL ||
            notif.extras.getString(Notification.EXTRA_TEXT).orEmpty().contains("Incoming", ignoreCase = true)
        if (!isCall) return

        GoldyClonedCallAutopilot.loadConfig(this)
        if (!GoldyClonedCallAutopilot.isAutopilotEnabled) return

        val caller = notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().ifBlank { "WhatsApp Caller" }
        // Trigger WhatsApp notification Answer action automatically if present
        notif.actions?.firstOrNull {
            val lbl = it.title?.toString()?.lowercase().orEmpty()
            lbl.contains("answer") || lbl.contains("accept") || lbl.contains("pick")
        }?.let { action ->
            runCatching { action.actionIntent?.send() }
        }

        val source = if (pkg.contains("whatsapp")) "WhatsApp Voice" else "SIM Call"
        GoldyClonedCallAutopilot.handleIncomingCall(
            context = this,
            source = source,
            callerName = caller,
            callerSampleSpeech = "",
            simulateOnly = false
        )
    }
}
