package `in`.goldenskaraoke.sankalp

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager

/** Only an explicit answer action on an incoming call can start a takeover. */
@Suppress("DEPRECATION") // PhoneStateListener also supports the app's API 26–30 devices.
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
        private val ANSWER_LABELS = setOf(
            "answer", "answer call", "accept", "accept call", "pick up", "pick up call",
            "कॉल स्वीकार करें", "जवाब दें", "स्वीकार करें", "কল ধরুন", "উত্তর দিন"
        )
    }

    private var simCallKey: String? = null
    private var phoneListener: PhoneStateListener? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.initContext(applicationContext)
        isConnected = true
        if (phoneListener == null) {
            val listener = object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (state == TelephonyManager.CALL_STATE_IDLE) {
                        simCallKey?.let { GoldyClonedCallAutopilot.onCallEnded(this@GoldyNotificationListenerService, it) }
                        simCallKey = null
                    }
                }
            }
            // The call notification's removal and a bounded timeout cover denied phone-state access.
            runCatching {
                getSystemService(TelephonyManager::class.java)?.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                phoneListener = listener
            }
        }
    }

    private fun releaseCall() {
        isConnected = false
        GoldyClonedCallAutopilot.stop(this)
        phoneListener?.let {
            runCatching { getSystemService(TelephonyManager::class.java)?.listen(it, PhoneStateListener.LISTEN_NONE) }
        }
        phoneListener = null
        simCallKey = null
    }

    override fun onListenerDisconnected() {
        releaseCall()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        releaseCall()
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        GoldyClonedCallAutopilot.onCallEnded(this, key)
        if (simCallKey == key) simCallKey = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in CALL_PACKAGES) return
        val notif = sbn.notification ?: return
        if (notif.category != Notification.CATEGORY_CALL) {
            GoldyClonedCallAutopilot.onCallEnded(this, sbn.key)
            return
        }
        val answer = notif.actions?.firstOrNull {
            it.title?.toString()?.trim()?.lowercase() in ANSWER_LABELS
        }?.actionIntent ?: return
        if (answer.creatorPackage != pkg) return
        val caller = notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val source = if (pkg.contains("whatsapp")) "WhatsApp Voice" else "SIM Call"
        GoldyClonedCallAutopilot.handleIncomingCall(
            context = this,
            source = source,
            callerName = caller,
            callerSampleSpeech = "",
            simulateOnly = false,
            callKey = sbn.key
        ) {
            answer.send()
            if (source == "SIM Call") simCallKey = sbn.key
        }
    }
}
