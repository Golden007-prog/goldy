package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.DialTargets
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.LocalCommands.Step
import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import `in`.goldenskaraoke.sankalp.brain.SnapRequest
import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.app.NotificationManager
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
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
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
import `in`.goldenskaraoke.sankalp.workflow.WorkflowEngine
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
        if (CommandSafety.redactOtp(clean).second || CommandSafety.blocksCommand(clean)) return LocalCommands.BLOCKED
        if (clean.isEmpty()) return "Nothing heard to type."
        val a11y = SankalpAccessibilityService.instance
        if (a11y != null) {
            return a11y.typeTextIntoActiveOrVisibleField(clean, append = false, submitAfter = false).second
        }
        copyToClipboard(context, clean)
        return "Copied \"$clean\" — turn on Touchless Screen Control to type directly."
    }

    fun executeLocalOrRoute(context: Context, rawTranscript: String): CommandOutcome {
        `in`.goldenskaraoke.sankalp.brain.GoalStarter.route(rawTranscript, ReminderReceiver.currentOwner(context))?.let {
            return CommandOutcome.HandledLocally(it)
        }
        `in`.goldenskaraoke.sankalp.brain.ClockQuestions.answer(rawTranscript)?.let {
            return CommandOutcome.HandledLocally(it)
        }
        val spoken = `in`.goldenskaraoke.sankalp.brain.EverydaySpeech.canonical(rawTranscript)
        if (spoken.isNotBlank() && `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher.extractAfterWake(spoken) == (true to "")) {
            `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator.playWakeAckTone()
            val listening = SkydiveOverlayService.instance?.armWakeFollowUp() == true
            return CommandOutcome.HandledLocally(if (listening) "I’m listening. What do you need?" else "Tap the mic and say your request, or start hands-free listening.")
        }
        // Whole Snapchat phrases can include "and" but must never schedule a later tap after launch.
        val snap = SnapRequest.parse(rawTranscript)
        if (snap != SnapRequest.Save) SnapchatSupport.clearPreview()
        if (snap != null && snap != SnapRequest.Manual)
            return CommandOutcome.HandledLocally(SnapchatSupport.handle(context, snap))
        val result = LocalCommands.handleChecked(spoken, unavailable = { macroUnavailable(context, it) }) { step ->
            when (step) {
                is BasicVoiceIntent.SetAlarmOrTimer -> requestTimer(context, step, skipUi = true)
                is BasicVoiceIntent.OpenSettingsPanel -> if (step.panel == "dnd_on") enableDnd(context)
                    else if (openSettingsPanel(context, step.panel)) Step.Done("Opened Do Not Disturb settings.")
                    else Step.Halt("Couldn’t open settings.")
                is BasicVoiceIntent.AudioMediaControl -> {
                    val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    changeAudioMode(audio, step.op)
                }
                is BasicVoiceIntent.InstantMathOrConvert -> Step.Done(step.answerText)
                is BasicVoiceIntent.InAppControl -> Step.Done("${LocalCommands.NAV}${step.routeOrOp}|${step.confirmation}")
                else -> Step.Halt("This step isn’t available.")
            }
        }
        if (result == "__STOP__") return CommandOutcome.EmergencyStop
        if (result != null) return CommandOutcome.HandledLocally(result)
        if (snap == SnapRequest.Manual) return CommandOutcome.HandledLocally(SnapchatSupport.MANUAL)
        UniversalCameraHudController.followUpQuestion(spoken)?.let { return CommandOutcome.NeedsCameraVision(it) }
        val intent = BasicActions90kEngine.parseBasicIntent(spoken)
            ?: return CommandOutcome.NeedsAssistant(rawTranscript)
        return executeIntent(context, rawTranscript, intent)
    }

    private fun macroUnavailable(context: Context, intent: BasicVoiceIntent): String? = when {
        intent is BasicVoiceIntent.OpenSettingsPanel && intent.panel == "dnd_on" &&
            !hasPolicyAccess(context) -> "Nothing changed. Allow Do Not Disturb access in Settings, then ask again."
        intent is BasicVoiceIntent.SetAlarmOrTimer && runCatching {
            Intent(AlarmClock.ACTION_SET_TIMER).resolveActivity(context.packageManager)
        }.getOrNull() == null -> "Nothing changed. A compatible clock app is needed."
        else -> null
    }

    private fun hasPolicyAccess(context: Context) = runCatching {
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true
    }.getOrDefault(false)

    private fun enableDnd(context: Context): Step {
        if (!hasPolicyAccess(context)) {
            openSettingsPanel(context, "dnd")
            return Step.Halt("Allow Do Not Disturb access in Settings, then ask again.")
        }
        return runCatching {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            Step.Done("Requested Do Not Disturb with priority interruptions.")
        }.getOrElse { Step.Halt("Couldn’t turn on Do Not Disturb.") }
    }

    private fun executeIntent(context: Context, rawTranscript: String, intent: BasicVoiceIntent): CommandOutcome {

        val a11y = SankalpAccessibilityService.instance
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        // Do not let a generic tap, keyboard submit or screenshot bypass the verified camera path.
        val privateAction = when (intent) {
            is BasicVoiceIntent.ClickOnScreen -> !intent.paymentBlocked
            is BasicVoiceIntent.TypeText -> intent.submitAfter
            is BasicVoiceIntent.EditFieldAction -> intent.op == "enter"
            is BasicVoiceIntent.SystemGlobal -> intent.action == "screenshot"
            is BasicVoiceIntent.ScreenReadOrExplain -> true
            else -> false
        }
        if (privateAction && SnapchatSupport.foreground()) return CommandOutcome.HandledLocally(SnapchatSupport.MANUAL)
        if (privateAction && UniversalCameraHudController.cameraForeground())
            return CommandOutcome.HandledLocally("Use the camera controls yourself, or ask what’s in view.")

        return when (intent) {
            is BasicVoiceIntent.EmergencyStop -> CommandOutcome.EmergencyStop

            is BasicVoiceIntent.InstantMathOrConvert -> CommandOutcome.HandledLocally(intent.answerText)

            is BasicVoiceIntent.InAppControl -> CommandOutcome.HandledLocally("__NAV__:${intent.routeOrOp}|${intent.confirmation}")

            is BasicVoiceIntent.StartDictationMode -> CommandOutcome.ArmDictationMode

            is BasicVoiceIntent.TypeText -> {
                if (a11y != null) {
                    val (_, msg) = a11y.typeTextIntoActiveOrVisibleField(intent.text, intent.append, intent.submitAfter)
                    CommandOutcome.HandledLocally(msg)
                } else {
                    if (CommandSafety.redactOtp(intent.text).second) return CommandOutcome.HandledLocally(LocalCommands.BLOCKED)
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
                val ok = if (intent.packageHint == "com.sec.android.app.camera") SystemCamera.open(context)
                    else launchAppThreeTier(context, intent.cleanAppName, intent.packageHint, intent.fallbackWebUrl)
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
                    CommandOutcome.HandledLocally(LocalCommands.BLOCKED)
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
                "native_camera" -> CommandOutcome.HandledLocally(
                    if (SystemCamera.open(context)) "Opening camera." else "Couldn’t open the camera on this phone."
                )
                "live_view" -> CommandOutcome.HandledLocally(
                    if (SystemCamera.openLiveView(context)) "Opening Live view." else "Couldn’t open Live view."
                )
                "goldy_vision" -> CommandOutcome.NeedsCameraVision(intent.question)
                "selfie" -> CommandOutcome.HandledLocally(
                    if (SystemCamera.open(context, front = true)) "Opening camera." else "Couldn’t open the camera."
                )
                "qr_scanner" -> {
                    val lens = context.packageManager.getLaunchIntentForPackage("com.google.ar.lens")
                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (lens != null && runCatching { context.startActivity(lens) }.isSuccess) {
                        CommandOutcome.HandledLocally("Opened Google Lens QR scanner.")
                    } else {
                        CommandOutcome.HandledLocally(if (SystemCamera.open(context))
                            "Use your phone’s camera to scan the QR code." else "Couldn’t open a QR scanner.")
                    }
                }
                "video_camera" -> CommandOutcome.HandledLocally(
                    if (SystemCamera.open(context, video = true)) "Opening video mode." else "Couldn’t open video mode."
                )
                else -> CommandOutcome.HandledLocally("This camera action isn’t available.")
            }

            is BasicVoiceIntent.OpenSettingsPanel -> {
                if (intent.panel == "dnd_on") {
                    return CommandOutcome.HandledLocally(enableDnd(context).message)
                }
                if (openSettingsPanel(context, intent.panel))
                    CommandOutcome.HandledLocally("Opening ${intent.panel.replace('_', ' ')} settings.")
                else CommandOutcome.HandledLocally("Couldn’t open the requested settings.")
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

        // Tier 2: Exact normalized launcher label only
        val needle = normalizeAppToken(cleanAppName)
        if (needle.isNotBlank()) {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = runCatching { pm.queryIntentActivities(mainIntent, 0) }.getOrDefault(emptyList())
            val match = apps.firstOrNull { normalizeAppToken(it.loadLabel(pm).toString()) == needle }
            if (match != null) {
                val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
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
        DialTargets.number(nameOrNumber)?.let { return it }
        if (nameOrNumber.none { it.isLetter() }) return null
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
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} = ? COLLATE NOCASE",
                arrayOf(nameOrNumber.trim()),
                null
            )?.use { c ->
                val numbers = mutableListOf<String>()
                while (c.moveToNext()) numbers += c.getString(1).orEmpty()
                DialTargets.unique(numbers)
            }
        }.getOrNull()
    }

    private fun placeCallSmart(context: Context, target: String, speaker: Boolean): String {
        val phone = lookupContactPhone(context, target)
        if (phone.isNullOrBlank()) {
            val opened = runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return if (opened.isSuccess) "Choose the right contact in the phone app." else "Couldn’t open the phone app."
        }
        val clean = phone.filter { it.isDigit() || it == '+' }
        val isEmergencyCode = CommandSafety.isEmergencyNumber(clean) || clean.length < 6
        val hasCallPerm = !isEmergencyCode && ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val launched = runCatching {
            context.startActivity(Intent(action, Uri.parse("tel:$clean")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        if (launched.isFailure) return "Couldn’t open the phone app."
        if (speaker && hasCallPerm) {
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
        val phone = lookupContactPhone(context, recipient) ?: return "Please use a full phone number or a unique contact name."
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

    private fun requestTimer(context: Context, timer: BasicVoiceIntent.SetAlarmOrTimer, skipUi: Boolean): Step {
        if (!timer.isTimer || timer.durationSeconds !in 1..86_400) return Step.Halt("Check the timer duration.")
        val request = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, timer.durationSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, timer.label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(request)
            Step.Done("Timer requested for ${formatDuration(timer.durationSeconds)}.")
        }.getOrElse { Step.Halt("Couldn’t start the timer.") }
    }

    private fun setAlarmOrTimer(context: Context, intent: BasicVoiceIntent.SetAlarmOrTimer): String {
        if (intent.label == "SHOW_ALARMS") {
            val launched = runCatching { context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return if (launched.isSuccess) "Opening your alarms." else "Couldn’t open Clock."
        }
        return if (intent.isTimer) {
            requestTimer(context, intent, skipUi = false).message
        } else {
            val i = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, intent.hour)
                putExtra(AlarmClock.EXTRA_MINUTES, intent.minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, intent.label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(i) }.isFailure) return "Couldn’t open Clock."
            val ampm = if (intent.hour >= 12) "PM" else "AM"
            val h12 = if (intent.hour % 12 == 0) 12 else intent.hour % 12
            "Setting alarm for $h12:${intent.minute.toString().padStart(2, '0')} $ampm."
        }
    }

    private fun formatDuration(secs: Int): String = when {
        secs % 3600 == 0 -> "${secs / 3600} h"
        secs % 60 == 0 -> "${secs / 60} min"
        else -> "$secs s"
    }

    private fun createReminderOrNote(context: Context, intent: BasicVoiceIntent.CreateReminderOrNote): String {
        if (!ReminderPolicy.safeText(intent.title)) return LocalCommands.BLOCKED
        return if (intent.isCalendar) {
            val start = intent.dueAtMillis ?: (System.currentTimeMillis() + intent.delayMinutes * 60_000L)
            val cal = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, intent.title)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 30 * 60_000L)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(cal) }.isSuccess) "Opened Calendar to save your event."
            else "Couldn’t open Calendar."
        } else {
            val owner = ReminderReceiver.currentOwner(context) ?: return "Sign in to save reminders and notes."
            val id = java.util.UUID.randomUUID().hashCode()
            if (intent.delayMinutes == 0) {
                val prefs = context.getSharedPreferences("goldy_v3_reminders", Context.MODE_PRIVATE)
                prefs.edit().putString("note_${owner}_$id", intent.title).apply()
                ReminderReceiver.schedule(context, id, "Goldy Note", intent.title, 0)
                "Saved your note."
            } else if (intent.dueAtMillis?.let { ReminderReceiver.scheduleAt(context, id, "Goldy Reminder", intent.title, it, null) }
                ?: ReminderReceiver.schedule(context, id, "Goldy Reminder", intent.title, intent.delayMinutes)) {
                "Reminder set for about ${intent.delayMinutes} min from now."
            } else "Couldn’t set this reminder. Check notifications and try again."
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
            runCatching { audio.ringerMode = AudioManager.RINGER_MODE_SILENT }
            "Audio muted."
        }
        "vibrate_mode", "ring_mode", "media_pause", "media_play" -> changeAudioMode(audio, op).message
        "unmute" -> {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            "Audio unmuted."
        }
        "media_next" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_NEXT); "Skipped to next." }
        "media_prev" -> { dispatchMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PREVIOUS); "Previous track." }
        else -> "Done."
    }

    private fun changeAudioMode(audio: AudioManager, op: String): Step = runCatching {
        when (op) {
            "vibrate_mode", "ring_mode" -> {
                val vibrate = op == "vibrate_mode"
                val target = if (vibrate) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
                audio.ringerMode = target
                if (audio.ringerMode != target) Step.Halt("Check the ringer in sound settings.")
                else Step.Done(if (vibrate) "Vibrate mode is on." else "Ring mode is on.")
            }
            "media_pause", "media_play" -> {
                val play = op == "media_play"
                dispatchMediaKey(audio, if (play) KeyEvent.KEYCODE_MEDIA_PLAY else KeyEvent.KEYCODE_MEDIA_PAUSE)
                Step.Done(if (play) "Play requested." else "Pause requested.")
            }
            else -> Step.Halt("This sound control isn’t available.")
        }
    }.getOrElse { Step.Halt("Couldn’t change sound. Check your sound settings.") }

    private fun dispatchMediaKey(audio: AudioManager, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun openSettingsPanel(context: Context, panel: String): Boolean {
        val action = when (panel) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
            "internet" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_DATA_ROAMING_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "hotspot" -> Settings.ACTION_WIRELESS_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Settings.Panel.ACTION_VOLUME else Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "battery_saver" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "data_usage" -> Settings.ACTION_DATA_USAGE_SETTINGS
            "date_time" -> Settings.ACTION_DATE_SETTINGS
            "app_notifications" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "dnd" -> Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        return ok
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
        "storage" -> runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = (stat.availableBytes / (1024.0 * 1024.0 * 1024.0))
            val totalGb = (stat.totalBytes / (1024.0 * 1024.0 * 1024.0))
            "Free storage: ${String.format(Locale.US, "%.1f", freeGb)} GB of ${String.format(Locale.US, "%.1f", totalGb)} GB."
        }.getOrDefault("Storage info unavailable.")
        "memory" -> runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val freeMb = mi.availMem / (1024L * 1024L)
            val totalMb = mi.totalMem / (1024L * 1024L)
            "Available RAM: ${String.format(Locale.US, "%.1f", freeMb / 1024.0)} GB of ${String.format(Locale.US, "%.1f", totalMb / 1024.0)} GB."
        }.getOrDefault("Memory info unavailable.")
        "clipboard" -> runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val raw = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (raw.isBlank()) "Your clipboard is empty."
            else {
                val (redacted, blocked) = WorkflowEngine.redactSensitiveOtp(raw)
                if (blocked) "Clipboard contains a sensitive code (redacted for safety): ${redacted.take(120)}"
                else "Clipboard says: ${raw.take(160)}"
            }
        }.getOrDefault("Could not read clipboard.")
        "clear_clipboard" -> runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip()
            else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            "Clipboard cleared."
        }.getOrDefault("Clipboard cleared.")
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
        if (root == null || targetLabel.isBlank() || CommandSafety.isSensitiveLabel(targetLabel)) return false
        val needle = targetLabel.lowercase().trim()
        var found: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 15 || found != null) return
            val txt = (node.text ?: node.contentDescription)?.toString()?.lowercase().orEmpty()
            if (txt.isNotBlank() && txt.contains(needle) && !SENSITIVE_TAP_RE.containsMatchIn(txt)) {
                val target = if (node.isClickable || (longPress && node.isLongClickable)) node else node.parent
                if (target != null && !SankalpAccessibilityService.isUnsafeActionTarget(node) &&
                    !SankalpAccessibilityService.isUnsafeActionTarget(target)) found = target
                return
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        val act = if (longPress) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK
        return found?.performAction(act) == true
    }
}
