package `in`.goldenskaraoke.sankalp

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Rect
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import `in`.goldenskaraoke.sankalp.brain.CursorApp
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.CursorMode
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator

/** A legacy list command has no point or coordinates. Require one unambiguous approved list. */
internal object NativeListScroll {
    private const val MANUAL = "Scroll the list yourself. I couldn’t verify a single list here."
    private val listTypes = setOf("android.widget.ListView", "androidx.recyclerview.widget.RecyclerView",
        "android.widget.ScrollView", "androidx.core.widget.NestedScrollView")

    private fun session(service: SankalpAccessibilityService): NativeActionPolicy.Session? {
        if (service !== SankalpAccessibilityService.instance || Looper.myLooper() != Looper.getMainLooper() ||
            !SkydiveOverlayService.isRunning || SkydiveOverlayService.appForeground ||
            !android.provider.Settings.canDrawOverlays(service) ||
            service.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
            !service.getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE).getBoolean("always_listen_v43", false) ||
            !VoiceIdentityVerifier.isReadyForHandsFree(service) || AndroidAudioCoordinator.isManualRecording ||
            GoldyClonedCallAutopilot.activeSession() != null || UniversalCameraHudController.previewActive() ||
            service.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_NORMAL ||
            service.getSystemService(PowerManager::class.java)?.isInteractive != true ||
            service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
            service.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false) return null
        return NativeActionPolicy.Session(ReminderReceiver.currentOwner(service) ?: return null,
            AndroidAudioCoordinator.interruptionEpoch, CursorControls.revision)
    }

    fun canNavigate(service: SankalpAccessibilityService): Boolean = runCatching {
        if (SkydiveOverlayService.appForeground) return LocalDraftPreview.available(
            `in`.goldenskaraoke.sankalp.platform.AndroidBridgeHolder.host as? MainActivity ?: return false
        )
        val current = session(service) ?: return false
        val frame = approved(service, current) ?: return false
        frame.screen.mode == CursorMode.Direct && session(service) == current
    }.getOrDefault(false)

    /** Public enum names only. Never serialize screen text, editor values, IDs or coordinates. */
    fun controlNames(service: SankalpAccessibilityService): String = runCatching {
        val current = session(service) ?: return ""
        val frame = approved(service, current) ?: return ""
        if (session(service) != current) return ""
        frame.screen.targets.map { it.label.title }.distinct().take(8).joinToString(", ")
    }.getOrDefault("")

    private fun approved(service: SankalpAccessibilityService, current: NativeActionPolicy.Session): CursorNodes? {
        val options = CursorOptions.decode(service.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
            .getString(CursorOptions.key(current.owner), "").orEmpty())
        if (options.youtube == CursorMode.Off && options.maps == CursorMode.Off) return null
        return CursorNodes.read(service, current.owner, options, null)?.takeIf {
            (it.screen.app == CursorApp.YouTube || it.screen.app == CursorApp.Maps) &&
                service.safeActionWindow(it.screen.windowId)
        }
    }

    private class Choice(val node: AccessibilityNodeInfo, val target: NativeActionPolicy.Target, val action: Int)

    private fun resolve(service: SankalpAccessibilityService, move: NativeActionPolicy.Move): Choice? {
        val current = session(service) ?: return null
        val screen = approved(service, current)?.screen ?: return null
        if (screen.mode != CursorMode.Direct) return null
        val root = service.rootInActiveWindow ?: return null
        val action = when (move) {
            NativeActionPolicy.Move.Forward -> AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            NativeActionPolicy.Move.Backward -> AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            else -> AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id
        }
        var choice: Choice? = null
        var budget = 384
        fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (--budget < 0 || depth > 20 || node.windowId != screen.windowId ||
                node.packageName?.toString() != screen.app.packageId) return false
            if (!node.isVisibleToUser) return true
            if (node.isScrollable) {
                val id = node.viewIdResourceName ?: return false
                val rows = node.collectionInfo?.rowCount ?: 0
                val rect = Rect().also(node::getBoundsInScreen)
                if (choice != null || !node.isEnabled || node.isEditable || node.isCheckable ||
                    node.className?.toString() !in listTypes || !id.startsWith("${screen.app.packageId}:id/") ||
                    node.actionList.none { it.id == action && it.label.isNullOrBlank() } ||
                    (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id && rows !in 1..10_000) ||
                    rect.isEmpty || SankalpAccessibilityService.isUnsafeActionTarget(node)) return false
                choice = Choice(node, NativeActionPolicy.Target(current, screen.app.packageId, screen.windowId, id,
                    listOf(rect.left, rect.top, rect.right, rect.bottom), rows, move), action)
            }
            for (i in 0 until node.childCount) if (!visit(node.getChild(i) ?: return false, depth + 1)) return false
            return true
        }
        if (!visit(root, 0) || current != session(service)) return null
        return choice
    }

    /** Exactly one semantic dispatch. A top/bottom request needs indexed scroll support. Never queue swipes. */
    fun request(service: SankalpAccessibilityService?, raw: String): String = runCatching {
        if (service == null) return MANUAL
        val move = NativeActionPolicy.move(raw) ?: return MANUAL
        val first = resolve(service, move) ?: return MANUAL
        val once = NativeActionPolicy.OneMove(first.target)
        val fresh = resolve(service, move) ?: return MANUAL
        if (fresh.node != first.node || !fresh.node.refresh() || !fresh.node.isEnabled ||
            !fresh.node.isVisibleToUser || !fresh.node.isScrollable || fresh.node.windowId != first.target.window ||
            fresh.node.viewIdResourceName != first.target.id || fresh.node.packageName?.toString() != first.target.app ||
            fresh.node.actionList.none { it.id == first.action && it.label.isNullOrBlank() } ||
            SankalpAccessibilityService.isUnsafeActionTarget(fresh.node) || session(service) != first.target.session) return MANUAL
        val bounds = Rect().also(fresh.node::getBoundsInScreen)
        if (listOf(bounds.left, bounds.top, bounds.right, bounds.bottom) != first.target.bounds ||
            (fresh.node.collectionInfo?.rowCount ?: 0) != first.target.rows) return MANUAL
        val result = once.dispatch(fresh.target) {
            val position = when (move) {
                NativeActionPolicy.Move.Top -> 0
                NativeActionPolicy.Move.Bottom -> fresh.target.rows - 1
                else -> null
            }
            val args = position?.let { Bundle().apply { putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, it) } }
            fresh.node.performAction(fresh.action, args)
        }
        when (result) {
            NativeActionPolicy.Result.Denied -> MANUAL
            NativeActionPolicy.Result.Requested -> "Scroll requested. Check the list before the next step."
            NativeActionPolicy.Result.Uncertain -> "I couldn’t confirm the scroll. Check the list."
        }
    }.getOrDefault(MANUAL)
}
