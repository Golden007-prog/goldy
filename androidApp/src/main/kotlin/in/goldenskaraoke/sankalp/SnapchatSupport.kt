package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.SnapRequest

/** Only named, enabled camera controls can be used. A different layout requires manual operation. */
internal object SnapchatControls {
    const val PACKAGE = "com.snapchat.android"
    enum class Role { Shutter, Flip, Flash, Save, TextTool, Draw, Ambiguous }

    private val shutters = setOf("camera_capture_button", "capture_button", "camera_shutter_button", "shutter_button")
    private val saves = setOf("preview_save_button", "save_button", "save_snap_button", "snap_save_button")
    private val shutterLabels = setOf("take a snap", "take a photo", "take photo", "capture photo", "camera shutter",
        "take a picture", "tap to take a snap", "फ़ोटो खींचें", "फोटो खींचें", "छवि कैप्चर करें",
        "ছবি তুলুন", "படம் எடு", "புகைப்படம் எடு", "ఫోటో తీయండి", "फोटो काढा", "ફોટો લો")
    private val saveLabels = setOf("save snap", "save photo", "save to camera roll", "save to memories",
        "save this snap", "स्नैप सेव करें", "স্ন্যাপ সেভ করুন", "படத்தைச் சேமி", "ఫోటో సేవ్ చేయండి")

    fun role(resource: String?, description: String?): Role? {
        if (resource != null && !resource.startsWith("$PACKAGE:id/")) return null
        val id = resource?.substringAfterLast('/')
        val label = description?.trim()?.lowercase().orEmpty()
        if (id in shutters || label in shutterLabels) {
            return if ((id == null && label in shutterLabels) ||
                (id in shutters && (label in shutterLabels || label == "shutter" || label == "capture"))) Role.Shutter
            else Role.Ambiguous
        }
        if (id in saves || label in saveLabels) {
            return if ((id == null && label in saveLabels) ||
                (id in saves && (label in saveLabels || label == "save"))) Role.Save else Role.Ambiguous
        }
        return when (label) {
            "flip camera", "switch camera", "switch cameras", "कैमरा बदलें", "ক্যামেরা বদলান",
            "கேமராவை மாற்று", "కెమెరా మార్చండి", "कॅमेरा बदला", "કૅમેરો બદલો" -> Role.Flip
            "flash", "flash off", "flash on", "auto flash", "turn flash on", "turn flash off", "फ़्लैश", "ফ্ল্যাশ",
            "ஃபிளாஷ்", "ఫ్లాష్", "फ्लॅश", "ફ્લેશ" -> Role.Flash
            "add text", "text tool", "add a caption", "टेक्स्ट जोड़ें", "টেক্সট যোগ করুন" -> Role.TextTool
            "draw", "drawing tool", "draw on snap", "ड्रॉ करें", "আঁকুন" -> Role.Draw
            else -> null
        }
    }

    fun target(request: SnapRequest, roles: List<Role>): Int? {
        if (Role.Ambiguous in roles) return null
        val wanted = when (request) {
            SnapRequest.Photo -> {
                if (roles.count { it == Role.Flip } != 1 || roles.count { it == Role.Flash } != 1 || Role.Save in roles ||
                    Role.TextTool in roles || Role.Draw in roles) return null
                Role.Shutter
            }
            SnapRequest.Save -> {
                if (roles.count { it == Role.TextTool } != 1 || roles.count { it == Role.Draw } != 1 || Role.Shutter in roles ||
                    Role.Flip in roles || Role.Flash in roles) return null
                Role.Save
            }
            else -> return null
        }
        return roles.indices.singleOrNull { roles[it] == wanted }
    }

    class Preview(private val owner: String, val window: Int, private val started: Long) {
        companion object { const val VALID_MS = 45_000L }
        fun matches(account: String, activeWindow: Int, now: Long) =
            owner.isNotBlank() && account == owner && window >= 0 && activeWindow == window &&
                started >= 0L && now >= started && now - started <= VALID_MS
    }
}

internal object SnapchatSupport {
    private const val APP = SnapchatControls.PACKAGE
    private const val CAMERA_HELP = "I couldn’t verify the Snapchat camera. Use the shutter in Snapchat."
    private const val SAVE_HELP = "Review the snap and use Save in Snapchat."
    const val MANUAL = "Choose what to save, send or post yourself in Snapchat."

    @Volatile private var preview: SnapchatControls.Preview? = null
    private var detach: (() -> Unit)? = null

    @Synchronized
    fun clearPreview() {
        preview = null
        detach?.invoke()
        detach = null
    }

    /** Saving can only follow our own shutter, in the same uninterrupted session. */
    @Synchronized
    private fun rememberPreview(context: Context, owner: String, window: Int) {
        clearPreview()
        val app = context.applicationContext
        val pending = SnapchatControls.Preview(owner, window, SystemClock.elapsedRealtime())
        val timeout = Runnable { if (preview === pending) clearPreview() }
        val handler = Handler(Looper.getMainLooper())
        val lock = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (preview === pending) clearPreview()
            }
        }
        // A missing screen-off signal is a reason to leave Save to the user.
        if (runCatching {
            ContextCompat.registerReceiver(app, lock, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isFailure) return
        preview = pending
        detach = {
            handler.removeCallbacks(timeout)
            runCatching { app.unregisterReceiver(lock) }
            Unit
        }
        if (!handler.postDelayed(timeout, SnapchatControls.Preview.VALID_MS)) clearPreview()
    }

    fun onWindowChanged(pkg: String, windowId: Int) {
        if (preview != null && (pkg != APP || preview?.window != windowId)) clearPreview()
    }

    fun foreground() = runCatching {
        SankalpAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString() == APP
    }.getOrDefault(false)

    private fun unlocked(context: Context): Boolean {
        val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return false
        return !keyguard.isDeviceLocked && !keyguard.isKeyguardLocked &&
            context.getSystemService(PowerManager::class.java)?.isInteractive == true
    }

    private fun launch(context: Context, request: SnapRequest): String {
        clearPreview()
        val intent = context.packageManager.getLaunchIntentForPackage(APP)
            ?: return "Snapchat isn’t available on this phone."
        if (intent.component?.packageName != APP) return "Open Snapchat from your home screen."
        intent.setPackage(APP)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return if (request == SnapRequest.Photo && SankalpAccessibilityService.instance == null)
            "Opening Snapchat. Use its camera shutter when you’re ready."
        else if (request == SnapRequest.Photo)
            "Opening Snapchat. When its camera is ready, say “Hey Goldy, take a Snapchat photo” again."
        else "Opening Snapchat."
    }

    private fun trustedVoice(context: Context, owner: String) =
        context === SkydiveOverlayService.instance && owner == ReminderReceiver.currentOwner(context) &&
            SkydiveOverlayService.isRunning && Settings.canDrawOverlays(context) &&
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
            context.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE).getBoolean("always_listen_v43", false) &&
            VoiceIdentityVerifier.isReadyForHandsFree(context) && unlocked(context) &&
            GoldyClonedCallAutopilot.activeSession() == null &&
            context.getSystemService(AudioManager::class.java)?.mode == AudioManager.MODE_NORMAL

    private fun verifiedRoot(service: SankalpAccessibilityService): AccessibilityNodeInfo? {
        if (service !== SankalpAccessibilityService.instance) return null
        val root = service.rootInActiveWindow ?: return null
        if (!root.refresh() || root.packageName?.toString() != APP || !root.isVisibleToUser) return null
        val window = root.window ?: return null
        if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isActive || !window.isFocused ||
            window.id < 0 || window.id != root.windowId || window.isInPictureInPictureMode ||
            (Build.VERSION.SDK_INT >= 30 && window.displayId != 0)) return null
        return root
    }

    /** Examine only control metadata. No screenshots, conversation text, recipient lookup, gestures or parent clicks. */
    private fun button(root: AccessibilityNodeInfo, request: SnapRequest): AccessibilityNodeInfo? {
        val roles = mutableListOf<SnapchatControls.Role>()
        val buttons = mutableListOf<AccessibilityNodeInfo>()
        var remaining = 256
        fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (--remaining < 0 || depth > 20 || node.windowId != root.windowId || node.packageName?.toString() != APP) return false
            if (!node.isVisibleToUser) return true
            if (node.isPassword || node.isEditable) return false
            if (node.isClickable && node.isEnabled && node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }) {
                val control = when (node.className?.toString()) {
                    "android.widget.Button", "android.widget.ImageButton" -> true
                    "android.widget.ImageView", "android.view.View" -> node.viewIdResourceName != null
                    else -> false
                }
                if (control) SnapchatControls.role(node.viewIdResourceName, node.contentDescription?.toString())?.let {
                    roles += it
                    buttons += node
                }
            }
            for (index in 0 until node.childCount) {
                if (!visit(node.getChild(index) ?: return false, depth + 1)) return false
            }
            return true
        }
        if (!visit(root, 0)) return null
        return buttons[SnapchatControls.target(request, roles) ?: return null]
    }

    fun handle(context: Context, request: SnapRequest): String {
        val pending = preview.takeIf { request == SnapRequest.Save }
        clearPreview()
        if (request == SnapRequest.Streaks) return LocalCommands.NAV + SnapRequest.STREAKS_ROUTE + "|"
        if (request == SnapRequest.Manual) return MANUAL
        val help = if (request == SnapRequest.Save) SAVE_HELP else CAMERA_HELP
        return runCatching {
            val owner = ReminderReceiver.currentOwner(context) ?: return "Sign in to use Snapchat shortcuts."
            if (!unlocked(context)) return "Unlock your phone first."
            if (request == SnapRequest.Launch || (request == SnapRequest.Photo && !foreground())) {
                return launch(context, request)
            }
            if (!trustedVoice(context, owner)) return help
            val service = SankalpAccessibilityService.instance ?: return help
            val root = verifiedRoot(service) ?: return help
            if (request == SnapRequest.Save &&
                pending?.matches(owner, root.windowId, SystemClock.elapsedRealtime()) != true) return help
            val target = button(root, request) ?: return help
            if (SankalpAccessibilityService.isUnsafeActionTarget(target)) return help
            val latest = verifiedRoot(service) ?: return help
            if (latest.windowId != root.windowId || target != button(latest, request) ||
                !trustedVoice(context, owner) || !target.refresh() || !target.isClickable ||
                !target.isEnabled || !target.isVisibleToUser || target.packageName?.toString() != APP) return help
            val expected = if (request == SnapRequest.Photo) SnapchatControls.Role.Shutter else SnapchatControls.Role.Save
            if (request == SnapRequest.Save && pending?.matches(owner, latest.windowId, SystemClock.elapsedRealtime()) != true)
                return help
            if (SnapchatControls.role(target.viewIdResourceName, target.contentDescription?.toString()) != expected ||
                target.isPassword || target.isEditable || target.windowId != latest.windowId ||
                target.actionList.none { it.id == AccessibilityNodeInfo.ACTION_CLICK } ||
                !target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return help
            if (request == SnapRequest.Photo) {
                rememberPreview(context, owner, root.windowId)
                "Shutter requested. Check the preview in Snapchat before saving."
            } else "Save requested. Check Snapchat for confirmation."
        }.getOrDefault(help)
    }
}
