package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Path
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.platform.encodeUrlParam
import `in`.goldenskaraoke.sankalp.platform.normalizeWhatsAppDigits
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Goldy v4.1.0 Zero-Lag (<50ms) Full Android Phone Voice Controller.
 * Executes all 92,160+ basic voice action intents locally via BasicActions90kEngine
 * (open any app with 3-tier fuzzy+package+web fallback, YouTube search/play/shorts,
 * live voice typing & editing, alarms/timers, calls/WhatsApp/SMS, maps, gestures,
 * volume/media keys, torch/camera/selfie, quick settings panels, status readouts),
 * while strictly enforcing PAYMENT_GUARD_STOP on sensitive buttons and password/OTP fields.
 */
object PhoneVoiceController {

    private val SENSITIVE_TAP_RE = Regex(
        "\\b(pay|upi|pin|otp|place order|proceed to pay|cvv|send money|transfer|confirm payment|checkout|debit)\\b",
        RegexOption.IGNORE_CASE
    )

    fun isEmergencyStop(transcript: String): Boolean = BasicActions90kEngine.isEmergencyStop(transcript)

    fun isKindleSentenceQuestion(transcript: String): Boolean {
        val intent = BasicActions90kEngine.parseBasicIntent(transcript)
        return intent is BasicVoiceIntent.ScreenReadOrExplain && intent.mode == "explain_sentence"
    }

    fun isCameraProductQuestion(transcript: String): Boolean {
        val intent = BasicActions90kEngine.parseBasicIntent(transcript)
        return intent is BasicVoiceIntent.HardwareCameraTorch && intent.op == "goldy_vision"
    }

    sealed class CommandOutcome {
        data class HandledLocally(val message: String) : CommandOutcome()
        data object ArmDictationMode : CommandOutcome()
        data class NeedsKindleExplain(val spokenSentence: String) : CommandOutcome()
        data class NeedsCameraVision(val question: String) : CommandOutcome()
        data class NeedsAssistant(val query: String) : CommandOutcome()
        data object EmergencyStop : CommandOutcome()
    }

    fun executeDictatedPayload(context: Context, spokenText: String): String {
        val clean = spokenText.trim()
        if (clean.isEmpty()) return "Nothing heard to type."
        val a11y = SankalpAccessibilityService.instance
        if (a11y != null) {
            return a11y.typeTextIntoActiveOrVisibleField(clean, append = false, submitAfter = false).second
        }
        copyToClipboard(context, clean)
        return "Copied \"$clean\" — turn on Touchless Screen Control to type directly."
    }

    fun executeLocalOrRoute(context: Context, rawTranscript: String): CommandOutcome {
        val intent = BasicActions90kEngine.parseBasicIntent(rawTranscript)
            ?: return CommandOutcome.NeedsAssistant(rawTranscript)

        val a11y = SankalpAccessibilityService.instance
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        return when (intent) {
            is BasicVoiceIntent.EmergencyStop -> CommandOutcome.EmergencyStop

            is BasicVoiceIntent.StartDictationMode -> CommandOutcome.ArmDictationMode

            is BasicVoiceIntent.TypeText -> {
                if (a11y != null) {
                    val (_, msg) = a11y.typeTextIntoActiveOrVisibleField(intent.text, intent.append, intent.submitAfter)
                    CommandOutcome.HandledLocally(msg)
                } else {
                    copyToClipboard(context, intent.text)
                    CommandOutcome.HandledLocally("Copied \"${intent.text}\" — enable Touchless Screen Control to auto-type.")
                }
            }

            is BasicVoiceIntent.EditFieldAction -> {
                if (a11y == null) {
                    CommandOutcome.HandledLocally("Enable Touchless Screen Control to edit text by voice.")
                } else {
                    CommandOutcome.HandledLocally(a11y.performFieldEditAction(intent.op))
                }
            }

            is BasicVoiceIntent.OpenApp -> {
                val ok = launchAppThreeTier(context, intent.cleanAppName, intent.packageHint, intent.fallbackWebUrl)
                if (ok) CommandOutcome.HandledLocally("Opening ${intent.cleanAppName}.")
                else CommandOutcome.HandledLocally("Couldn't find ${intent.cleanAppName} on this phone.")
            }

            is BasicVoiceIntent.YouTubeSearchOrPlay -> {
                openYouTube(context, intent.query, intent.shortsOnly)
                val msg = when {
                    intent.shortsOnly -> "Opening YouTube Shorts."
                    intent.query.isNotBlank() -> "Searching YouTube for ${intent.query}."
                    else -> "Opening YouTube."
                }
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.WebOrStoreSearch -> {
                openWebOrStoreSearch(context, intent.engine, intent.query)
                CommandOutcome.HandledLocally("Searching ${intent.engine.replaceFirstChar { it.uppercase() }} for ${intent.query}.")
            }

            is BasicVoiceIntent.NavigateMaps -> {
                openMapsNavigation(context, intent.destination)
                CommandOutcome.HandledLocally("Opening directions to ${intent.destination}.")
            }

            is BasicVoiceIntent.PlaceCall -> {
                val msg = placeCallSmart(context, intent.target, intent.speakerphone)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.SendMessage -> {
                val msg = sendMessageSmart(context, intent.channel, intent.recipient, intent.message)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.SetAlarmOrTimer -> {
                val msg = setAlarmOrTimer(context, intent)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.CreateReminderOrNote -> {
                val msg = createReminderOrNote(context, intent)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.SystemGlobal -> {
                val msg = performGlobalKey(a11y, intent.action)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.GestureMove -> {
                val msg = performGestureMove(a11y, intent.direction)
                CommandOutcome.HandledLocally(msg)
            }

            is BasicVoiceIntent.ClickOnScreen -> {
                if (intent.paymentBlocked || BasicActions90kEngine.isSensitiveTapLabel(intent.targetLabel)) {
                    CommandOutcome.HandledLocally("Paused safely before '${intent.targetLabel}'. Please confirm personally.")
                } else {
                    val ok = clickNodeByLabel(a11y?.rootInActiveWindow, intent.targetLabel, intent.longPress)
                    if (ok) CommandOutcome.HandledLocally("${if (intent.longPress) "Held" else "Tapped"} ${intent.targetLabel}.")
                    else CommandOutcome.HandledLocally("Could not find '${intent.targetLabel}' on screen.")
                }
            }

            is BasicVoiceIntent.AudioMediaControl -> {
                CommandOutcome.HandledLocally(handleAudioMedia(context, audio, intent.op, intent.percent))
            }

            is BasicVoiceIntent.HardwareCameraTorch -> when (intent.op) {
                "torch_on" -> {
                    setTorch(context, true)
                    CommandOutcome.HandledLocally("Flashlight turned on.")
                }
                "torch_off" -> {
                    setTorch(context, false)
                    CommandOutcome.HandledLocally("Flashlight turned off.")
                }
                "goldy_vision" -> CommandOutcome.NeedsCameraVision(intent.question)
                "selfie" -> {
                    val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra("android.intent.extras.CAMERA_FACING", 1)
                        putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(i) }
                    CommandOutcome.HandledLocally("Opening selfie camera.")
                }
                "video_camera" -> {
                    val i = Intent(MediaStore.ACTION_VIDEO_CAPTURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(i) }
                    CommandOutcome.HandledLocally("Opening video camera.")
                }
                else -> CommandOutcome.NeedsCameraVision(rawTranscript)
            }

            is BasicVoiceIntent.OpenSettingsPanel -> {
                openSettingsPanel(context, intent.panel)
                CommandOutcome.HandledLocally("Opening ${intent.panel.replace('_', ' ')} settings.")
            }

            is BasicVoiceIntent.ReadDeviceStatus -> {
                CommandOutcome.HandledLocally(readDeviceStatus(context, intent.metric))
            }

            is BasicVoiceIntent.ScreenReadOrExplain -> when (intent.mode) {
                "explain_sentence" -> CommandOutcome.NeedsKindleExplain(intent.spokenText)
                "read_screen" -> {
                    val summary = a11y?.readVisibleScreenText().orEmpty()
                    if (summary.isBlank()) CommandOutcome.HandledLocally("Enable Touchless Screen Control to read screens aloud.")
                    else CommandOutcome.HandledLocally(summary)
                }
                else -> CommandOutcome.NeedsAssistant(rawTranscript)
            }
        }
    }

    private fun launchAppThreeTier(
        context: Context,
        cleanAppName: String,
        packageHint: String?,
        fallbackWebUrl: String?
    ): Boolean {
        val pm = context.packageManager

        // Tier 1: Direct package hint (including safety lookup for YouTube even if hint missing)
        val pkgToTry = packageHint ?: when (cleanAppName.lowercase()) {
            "youtube", "yt" -> "com.google.android.youtube"
            "whatsapp" -> "com.whatsapp"
            "instagram", "insta" -> "com.instagram.android"
            "spotify" -> "com.spotify.music"
            "maps", "google maps" -> "com.google.android.apps.maps"
            "chrome" -> "com.android.chrome"
            else -> null
        }
        if (!pkgToTry.isNullOrBlank()) {
            val launch = pm.getLaunchIntentForPackage(pkgToTry)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val ok = runCatching { context.startActivity(launch) }.isSuccess
                if (ok) return true
            }
        }

        // Tier 2: Bidirectional normalized & fuzzy launcher label match
        val needle = normalizeAppToken(cleanAppName)
        if (needle.isNotBlank()) {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
            val scored = apps.mapNotNull { info ->
                val rawLabel = info.loadLabel(pm).toString()
                val label = normalizeAppToken(rawLabel)
                val score = when {
                    label == needle -> 100
                    label.startsWith(needle) -> 85
                    label.contains(needle) -> 70
                    needle.length >= 4 && needle.contains(label) && label.length >= 3 -> 55
                    else -> 0
                }
                if (score > 0) score to info else null
            }.maxByOrNull { it.first }

            if (scored != null) {
                val launch = pm.getLaunchIntentForPackage(scored.second.activityInfo.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    val ok = runCatching { context.startActivity(launch) }.isSuccess
                    if (ok) return true
                }
            }
        }

        // Tier 3: Web fallback URL if app isn't installed or hidden
        if (!fallbackWebUrl.isNullOrBlank()) {
            return runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackWebUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
        }
        return false
    }

    private fun normalizeAppToken(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun openYouTube(context: Context, query: String, shortsOnly: Boolean) {
        val ytPkg = "com.google.android.youtube"
        val intent = when {
            shortsOnly -> Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com/shorts")).apply {
                setPackage(ytPkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            query.isNotBlank() -> Intent(Intent.ACTION_SEARCH).apply {
                setPackage(ytPkg)
                putExtra("query", query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            else -> context.packageManager.getLaunchIntentForPackage(ytPkg)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) {
            val url = when {
                shortsOnly -> "https://m.youtube.com/shorts"
                query.isNotBlank() -> "https://www.youtube.com/results?search_query=${encodeUrlParam(query)}"
                else -> "https://m.youtube.com"
            }
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun openWebOrStoreSearch(context: Context, engine: String, query: String) {
        val enc = encodeUrlParam(query)
        val uri = when (engine.lowercase()) {
            "amazon" -> "https://www.amazon.in/s?k=$enc"
            "flipkart" -> "https://www.flipkart.com/search?q=$enc"
            "myntra" -> "https://www.myntra.com/$enc"
            "spotify" -> "https://open.spotify.com/search/$enc"
            "play store" -> "market://search?q=$enc"
            "maps" -> "geo:0,0?q=$enc"
            "swiggy" -> "https://www.swiggy.com/search?query=$enc"
            "zomato" -> "https://www.zomato.com/search?q=$enc"
            else -> "https://www.google.com/search?q=$enc"
        }
        val ok = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok && uri.startsWith("market://")) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun openMapsNavigation(context: Context, destination: String) {
        val enc = encodeUrlParam(destination)
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$enc")).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(navIntent) }.isFailure) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun lookupContactPhone(context: Context, nameOrNumber: String): String? {
        val digits = nameOrNumber.filter { it.isDigit() || it == '+' }
        if (digits.length >= 6 && nameOrNumber.none { it.isLetter() }) return digits
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null
        }
        return runCatching {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val proj = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                uri, proj,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$nameOrNumber%"),
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(1) else null
            }
        }.getOrNull()
    }

    private fun placeCallSmart(context: Context, target: String, speaker: Boolean): String {
        val phone = lookupContactPhone(context, target)
        if (phone.isNullOrBlank()) {
            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return "Opened dialer — grant Contacts permission or pick $target."
        }
        val clean = phone.filter { it.isDigit() || it == '+' }
        val hasCallPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        runCatching {
            context.startActivity(Intent(action, Uri.parse("tel:$clean")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (speaker) {
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = true
                }
            }, 900L)
        }
        return if (hasCallPerm) "Calling $target${if (speaker) " on speaker" else ""}." else "Ready to dial $target."
    }

    private fun sendMessageSmart(context: Context, channel: String, recipient: String, message: String): String {
        val phone = lookupContactPhone(context, recipient).orEmpty()
        return if (channel == "sms") {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${phone.filter { it.isDigit() || it == '+' }}")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(i) }
            "Opened SMS to $recipient."
        } else {
            val digits = normalizeWhatsAppDigits(phone)
            val enc = encodeUrlParam(message)
            val url = if (digits.isNotBlank()) "https://wa.me/$digits?text=$enc" else "https://wa.me/?text=$enc"
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            "Opened WhatsApp draft for $recipient."
        }
    }

    private fun setAlarmOrTimer(context: Context, intent: BasicVoiceIntent.SetAlarmOrTimer): String {
        if (intent.label == "SHOW_ALARMS") {
            runCatching { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return "Opening your alarms."
        }
        return if (intent.isTimer) {
            val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, intent.durationSeconds.coerceAtLeast(1))
                putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(i) }
            "Setting a ${formatDuration(intent.durationSeconds)} timer."
        } else {
            val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, intent.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, intent.minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(i) }
            val ampm = if (intent.hour >= 12) "PM" else "AM"
            val h12 = if (intent.hour % 12 == 0) 12 else intent.hour % 12
            "Setting alarm for $h12:${intent.minute.toString().padStart(2, '0')} $ampm."
        }
    }

    private fun formatDuration(secs: Int): String = when {
        secs >= 3600 -> "${secs / 3600} hour"
        secs >= 60 -> "${secs / 60} minute"
        else -> "$secs second"
    }

    private fun createReminderOrNote(context: Context, intent: BasicVoiceIntent.CreateReminderOrNote): String {
        return if (intent.isCalendar) {
            val start = System.currentTimeMillis() + intent.delayMinutes * 60_000L
            val cal = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, intent.title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 30 * 60_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(cal) }
            "Opened Calendar to save \"${intent.title}\"."
        } else {
            val id = (System.currentTimeMillis() % 10000).toInt()
            val prefs = context.getSharedPreferences("goldy_v3_reminders", Context.MODE_PRIVATE)
            prefs.edit().putString("note_$id", intent.title).apply()
            NotificationHelper.postReminder(context, id, "Goldy Reminder", intent.title)
            if (intent.delayMinutes > 0) "Saved reminder: ${intent.title} (${intent.delayMinutes}m)."
            else "Saved note: ${intent.title}."
        }
    }

    private fun performGlobalKey(a11y: SankalpAccessibilityService?, action: String): String {
        if (a11y == null) return "Enable Touchless Screen Control for phone navigation."
        val ok = when (action) {
            "home" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "back" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "recents" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            "switch_app" -> {
                a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                Handler(Looper.getMainLooper()).postDelayed({
                    a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                }, 160L)
                true
            }
            "notifications" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            "quick_settings" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
            } else false
            "lock_screen" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
            } else false
            "split_screen" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            "power_menu" -> a11y.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            else -> false
        }
        return if (ok) "Done: ${action.replace('_', ' ')}." else "Action not supported on this screen."
    }

    private fun performGestureMove(a11y: SankalpAccessibilityService?, dir: String): String {
        if (a11y == null) return "Enable Touchless Screen Control to scroll by voice."
        when (dir) {
            "scroll_down" -> performSwipe(a11y, 0.5f, 0.78f, 0.5f, 0.25f)
            "scroll_up" -> performSwipe(a11y, 0.5f, 0.25f, 0.5f, 0.78f)
            "scroll_top" -> repeat(3) { i ->
                Handler(Looper.getMainLooper()).postDelayed({ performSwipe(a11y, 0.5f, 0.22f, 0.5f, 0.85f, 180L) }, i * 240L)
            }
            "scroll_bottom" -> repeat(3) { i ->
                Handler(Looper.getMainLooper()).postDelayed({ performSwipe(a11y, 0.5f, 0.84f, 0.5f, 0.18f, 180L) }, i * 240L)
            }
            "swipe_left" -> performSwipe(a11y, 0.86f, 0.5f, 0.14f, 0.5f)
            "swipe_right" -> performSwipe(a11y, 0.14f, 0.5f, 0.86f, 0.5f)
            "next_reel" -> performSwipe(a11y, 0.5f, 0.82f, 0.5f, 0.16f, 190L)
            "prev_reel" -> performSwipe(a11y, 0.5f, 0.18f, 0.5f, 0.84f, 190L)
            "refresh" -> performSwipe(a11y, 0.5f, 0.22f, 0.5f, 0.75f, 340L)
        }
        return when (dir) {
            "scroll_down" -> "Scrolling down."
            "scroll_up" -> "Scrolling up."
            "next_reel" -> "Next video."
            "prev_reel" -> "Previous video."
            "refresh" -> "Refreshing page."
            else -> "Done."
        }
    }

    private fun handleAudioMedia(context: Context, audio: AudioManager, op: String, pct: Int): String = when (op) {
        "start_talking" -> {
            GoldyClonedCallAutopilot.onUserStartTalking(context)
            "Your mic is live now."
        }
        "volume_up" -> {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "Volume raised."
        }
        "volume_down" -> {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "Volume lowered."
        }
        "volume_max" -> {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
            "Volume set to max."
        }
        "volume_set" -> {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val v = (max * pct / 100f).toInt().coerceIn(0, max)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, AudioManager.FLAG_SHOW_UI)
            "Volume set to $pct%."
        }
        "mute" -> {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            "Audio muted."
        }
        "unmute" -> {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            "Audio unmuted."
        }
        "media_pause" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PAUSE); "Paused." }
        "media_play" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PLAY); "Playing." }
        "media_next" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT); "Skipped to next." }
        "media_prev" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS); "Previous track." }
        else -> "Done."
    }

    private fun dispatchMediaKey(audio: AudioManager, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun openSettingsPanel(context: Context, panel: String) {
        val action = when (panel) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "internet" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "dnd" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    private fun readDeviceStatus(context: Context, metric: String): String = when (metric) {
        "battery" -> {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            "Battery is $pct%${if (charging) " and charging" else ""}."
        }
        "time" -> "It is ${SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())}."
        "date" -> "Today is ${SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())}."
        "network" -> {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "You are offline right now."
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Connected to Wi-Fi."
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Connected to mobile data."
                else -> "Internet is connected."
            }
        }
        else -> "Phone status looks good."
    }

    private fun copyToClipboard(context: Context, text: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Goldy", text))
        }
    }

    private fun performSwipe(a11y: SankalpAccessibilityService, x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 260L) {
        val dm = a11y.resources.displayMetrics
        val path = Path().apply {
            moveTo(x1 * dm.widthPixels, y1 * dm.heightPixels)
            lineTo(x2 * dm.widthPixels, y2 * dm.heightPixels)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        a11y.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun setTorch(context: Context, on: Boolean) {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return
            cm.setTorchMode(id, on)
        }
    }

    fun clickNodeByLabel(root: AccessibilityNodeInfo?, targetLabel: String, longPress: Boolean = false): Boolean {
        if (root == null) return false
        val needle = targetLabel.lowercase().trim()
        var found: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 15 || found != null) return
            val txt = (node.text ?: node.contentDescription)?.toString()?.lowercase().orEmpty()
            if (txt.isNotBlank() && txt.contains(needle) && !SENSITIVE_TAP_RE.containsMatchIn(txt)) {
                found = if (node.isClickable || (longPress && node.isLongClickable)) node else node.parent
                return
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        val act = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        return found?.performAction(act) == true
    }
}
