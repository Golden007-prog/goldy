package `in`.goldenskaraoke.sankalp

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Zero-lag (<50ms) full Android phone voice controller.
 * Executes safe OS actions locally without hitting any cloud LLM,
 * routes Kindle/Browser sentence questions + Camera product vision + Call autopilot cleanly,
 * and enforces hard PAYMENT_GUARD_STOP on Pay/UPI/OTP/PIN/Place Order buttons.
 */
object PhoneVoiceController {

    private val STOP_PHRASES = listOf("goldy stop", "stop goldy", "goldy ruk", "stop listening", "ruko goldy", "shut up goldy")
    private val SENSITIVE_TAP_RE = Regex("\\b(pay|upi|pin|otp|place order|proceed to pay|cvv|send money|transfer|confirm payment)\\b", RegexOption.IGNORE_CASE)

    fun isEmergencyStop(transcript: String): Boolean {
        val q = transcript.lowercase().trim()
        return STOP_PHRASES.any { q.contains(it) }
    }

    fun isKindleSentenceQuestion(transcript: String): Boolean {
        val q = transcript.lowercase()
        return q.contains("understand this sentence") ||
            q.contains("can't understand") ||
            q.contains("cannot understand") ||
            q.contains("explain this sentence") ||
            q.contains("what does this sentence mean") ||
            q.contains("is sentence ka matlab") ||
            q.contains("read this page")
    }

    fun isCameraProductQuestion(transcript: String): Boolean {
        val q = transcript.lowercase()
        return q.contains("open camera") ||
            q.contains("what is this product") ||
            q.contains("what is this") ||
            q.contains("how to use this") ||
            q.contains("scan this") ||
            q.contains("see this") ||
            q.contains("ye kya hai")
    }

    sealed class CommandOutcome {
        data class HandledLocally(val message: String) : CommandOutcome()
        data class NeedsKindleExplain(val spokenSentence: String) : CommandOutcome()
        data class NeedsCameraVision(val question: String) : CommandOutcome()
        data class NeedsAssistant(val query: String) : CommandOutcome()
        data object EmergencyStop : CommandOutcome()
    }

    fun executeLocalOrRoute(context: Context, rawTranscript: String): CommandOutcome {
        val q = rawTranscript.lowercase()
            .replace("hey goldy", "")
            .replace("hi goldy", "")
            .replace("ok goldy", "")
            .replace("goldy", "")
            .trim()
            .removePrefix(",")
            .trim()

        if (isEmergencyStop(rawTranscript) || q == "stop") {
            return CommandOutcome.EmergencyStop
        }
        if (q.isBlank()) {
            return CommandOutcome.HandledLocally("Listening — how can I help?")
        }
        if (isCameraProductQuestion(rawTranscript)) {
            return CommandOutcome.NeedsCameraVision(rawTranscript)
        }
        if (isKindleSentenceQuestion(rawTranscript)) {
            return CommandOutcome.NeedsKindleExplain(rawTranscript)
        }

        val a11y = SankalpAccessibilityService.instance
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Navigation commands (0ms local)
        when {
            q == "go home" || q == "home" -> {
                a11y?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                return CommandOutcome.HandledLocally("Going home.")
            }
            q == "go back" || q == "back" -> {
                a11y?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                return CommandOutcome.HandledLocally("Going back.")
            }
            q.contains("notification") -> {
                a11y?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
                return CommandOutcome.HandledLocally("Opening notifications.")
            }
            q.contains("recent apps") || q.contains("recents") -> {
                a11y?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
                return CommandOutcome.HandledLocally("Showing recent apps.")
            }
            q.contains("scroll down") || q.contains("next page") || q.contains("swipe down") -> {
                performSwipe(a11y, 0.5f, 0.78f, 0.5f, 0.28f)
                return CommandOutcome.HandledLocally("Scrolling down.")
            }
            q.contains("scroll up") || q.contains("previous page") || q.contains("swipe up") -> {
                performSwipe(a11y, 0.5f, 0.28f, 0.5f, 0.78f)
                return CommandOutcome.HandledLocally("Scrolling up.")
            }
            q.contains("swipe left") -> {
                performSwipe(a11y, 0.85f, 0.5f, 0.15f, 0.5f)
                return CommandOutcome.HandledLocally("Swiped left.")
            }
            q.contains("swipe right") -> {
                performSwipe(a11y, 0.15f, 0.5f, 0.85f, 0.5f)
                return CommandOutcome.HandledLocally("Swiped right.")
            }
            q.contains("volume up") || q.contains("louder") -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                return CommandOutcome.HandledLocally("Volume increased.")
            }
            q.contains("volume down") || q.contains("quieter") -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                return CommandOutcome.HandledLocally("Volume lowered.")
            }
            q.contains("mute") -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                return CommandOutcome.HandledLocally("Audio muted.")
            }
            q.contains("flashlight on") || q.contains("torch on") -> {
                setTorch(context, true)
                return CommandOutcome.HandledLocally("Flashlight turned on.")
            }
            q.contains("flashlight off") || q.contains("torch off") -> {
                setTorch(context, false)
                return CommandOutcome.HandledLocally("Flashlight turned off.")
            }
            q.startsWith("start talking") || q.contains("unmute my mic") -> {
                GoldyClonedCallAutopilot.onUserStartTalking(context)
                return CommandOutcome.HandledLocally("Your mic is live now.")
            }
            q.startsWith("open ") -> {
                val target = q.removePrefix("open ").trim()
                val launched = launchInstalledAppByName(context, target)
                return if (launched) CommandOutcome.HandledLocally("Opening $target.")
                else CommandOutcome.NeedsAssistant(rawTranscript)
            }
            q.startsWith("tap ") || q.startsWith("click ") || q.startsWith("press ") -> {
                val label = q.removePrefix("tap ").removePrefix("click ").removePrefix("press ").trim()
                if (SENSITIVE_TAP_RE.containsMatchIn(label)) {
                    return CommandOutcome.HandledLocally("Paused safely before '$label'. Please confirm personally.")
                }
                val ok = clickNodeByLabel(a11y?.rootInActiveWindow, label)
                return if (ok) CommandOutcome.HandledLocally("Tapped $label.")
                else CommandOutcome.HandledLocally("Could not find '$label' on screen.")
            }
            q.startsWith("call ") -> {
                val who = q.removePrefix("call ").trim()
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
                return CommandOutcome.NeedsAssistant("Call $who")
            }
        }
        return CommandOutcome.NeedsAssistant(rawTranscript)
    }

    private fun performSwipe(a11y: SankalpAccessibilityService?, x1: Float, y1: Float, x2: Float, y2: Float) {
        if (a11y == null) return
        val dm = a11y.resources.displayMetrics
        val path = Path().apply {
            moveTo(x1 * dm.widthPixels, y1 * dm.heightPixels)
            lineTo(x2 * dm.widthPixels, y2 * dm.heightPixels)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 260L)
        a11y.dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun setTorch(context: Context, on: Boolean) {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return
            cm.setTorchMode(id, on)
        }
    }

    private fun launchInstalledAppByName(context: Context, appQuery: String): Boolean {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val match = apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase()
            label == appQuery || label.contains(appQuery)
        } ?: return false
        val pkg = match.activityInfo.packageName
        val launch = pm.getLaunchIntentForPackage(pkg) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }
        return true
    }

    fun clickNodeByLabel(root: AccessibilityNodeInfo?, targetLabel: String): Boolean {
        if (root == null) return false
        val needle = targetLabel.lowercase()
        var found: AccessibilityNodeInfo? = null
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || found != null) return
            val txt = (node.text ?: node.contentDescription)?.toString()?.lowercase().orEmpty()
            if (txt.isNotBlank() && txt.contains(needle) && !SENSITIVE_TAP_RE.containsMatchIn(txt)) {
                found = if (node.isClickable) node else node.parent
                return
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return found?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }
}
