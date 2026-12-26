package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.platform.NoticeAccess
import android.app.Notification
import android.app.PendingIntent
import android.os.Build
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
        NoticeAccess.attach(this)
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
        NoticeAccess.detach(this)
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

    private fun noticeChanged(sbn: StatusBarNotification?) {
        if (sbn == null) return
        // A digest refresh must never interrupt incoming-call handling.
        runCatching { NoticeAccess.onChanged(this, sbn.packageName, sbn.user == android.os.Process.myUserHandle()) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        noticeChanged(sbn)
        val key = sbn?.key ?: return
        GoldyClonedCallAutopilot.onCallEnded(this, key)
        if (simCallKey == key) simCallKey = null
    }

    private fun voiceAnswer(sbn: StatusBarNotification): PendingIntent? {
        val notif = sbn.notification ?: return null
        if (sbn.packageName !in CALL_PACKAGES || notif.category != Notification.CATEGORY_CALL) return null
        if (Build.VERSION.SDK_INT >= 34 && notif.extras.containsKey(Notification.EXTRA_CALL_TYPE) &&
            notif.extras.getInt(Notification.EXTRA_CALL_TYPE) != Notification.CallStyle.CALL_TYPE_INCOMING) return null
        val description = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (description.contains("video", ignoreCase = true)) return null
        // If the app does not identify this as a voice-only call, leave its answer button to the user.
        if (Build.VERSION.SDK_INT >= 31 && notif.extras.containsKey(Notification.EXTRA_CALL_IS_VIDEO)) {
            if (notif.extras.getBoolean(Notification.EXTRA_CALL_IS_VIDEO, true)) return null
        } else if (!description.contains("voice call", ignoreCase = true) &&
            !description.contains("audio call", ignoreCase = true)) return null
        return notif.actions?.singleOrNull {
            it.title?.toString()?.trim()?.lowercase() in ANSWER_LABELS
        }?.actionIntent?.takeIf {
            it.creatorPackage == sbn.packageName && it.creatorUserHandle == sbn.user &&
                (Build.VERSION.SDK_INT < 29 || it.creatorUid == sbn.uid)
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        noticeChanged(sbn)
        if (sbn == null || !isConnected || sbn.packageName !in CALL_PACKAGES) return
        val answer = voiceAnswer(sbn)
        if (answer == null) {
            GoldyClonedCallAutopilot.onCallEnded(this, sbn.key)
            return
        }
        val caller = sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val source = if (sbn.packageName.contains("whatsapp")) "WhatsApp Voice" else "SIM Call"
        GoldyClonedCallAutopilot.handleIncomingCall(
            context = this,
            source = source,
            callerName = caller,
            callerSampleSpeech = "",
            simulateOnly = false,
            callKey = sbn.key
        ) {
            check(isConnected)
            val current = activeNotifications.single { it.key == sbn.key && it.packageName == sbn.packageName }
            check(current.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty() == caller)
            check(voiceAnswer(current) == answer)
            answer.send()
            if (source == "SIM Call") simCallKey = sbn.key
        }
    }
}
