package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator

/** Scoped semantic actions only. The accessibility service never enters or submits arbitrary text. */
class SankalpAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SankalpAccessibilityService? = null

        private fun isCredential(node: AccessibilityNodeInfo): Boolean {
            if (node.isPassword) return true
            val variation = node.inputType and InputType.TYPE_MASK_VARIATION
            return when (node.inputType and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                else -> false
            }
        }

        private fun metadata(node: AccessibilityNodeInfo): String = listOfNotNull(
            node.hintText, node.contentDescription, node.viewIdResourceName?.substringAfterLast('/'),
            node.labeledBy?.text, node.text
        ).joinToString(" ")

        private fun unsafe(node: AccessibilityNodeInfo): Boolean =
            (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) || privateForCursor(node)

        internal fun privateForCursor(node: AccessibilityNodeInfo): Boolean {
            if (isCredential(node) || (node.text?.length ?: 0) > 1024 || (node.contentDescription?.length ?: 0) > 512)
                return true
            return NativeActionPolicy.restrictedSurface(metadata(node))
        }

        /** A generic Continue button on a checkout screen is still a payment action. */
        fun isUnsafeActionTarget(node: AccessibilityNodeInfo): Boolean =
            instance?.safeActionWindow(node.windowId) != true || !node.refresh() || unsafeTarget(node)

        /** A label, a clickable wrapper and its child icon can all bear different names. */
        private fun unsafeTarget(node: AccessibilityNodeInfo): Boolean {
            if (!node.isVisibleToUser || !node.isEnabled) return true
            var parent = node.parent
            var depth = 0
            while (parent != null && depth++ < 20) {
                if (parent.windowId != node.windowId || parent.packageName != node.packageName || unsafe(parent)) return true
                parent = parent.parent
            }
            var remaining = 128
            fun unsafeBranch(child: AccessibilityNodeInfo, level: Int): Boolean {
                if (--remaining < 0 || level > 16 || unsafe(child)) return true
                for (i in 0 until child.childCount) {
                    val item = child.getChild(i) ?: return true
                    if (unsafeBranch(item, level + 1)) return true
                }
                return false
            }
            return parent != null || unsafeBranch(node, 0)
        }
    }


    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AndroidAudioCoordinator.initContext(applicationContext)

        // Resume only when explicitly armed for the signed-in owner.
        val wantsListen = getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE)
            .getBoolean("always_listen_v43", false)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (wantsListen && hasMic && VoiceIdentityVerifier.isReadyForHandsFree(this) && ReminderReceiver.currentOwner(this) != null && Settings.canDrawOverlays(this) && !SkydiveOverlayService.isRunning) {
            runCatching {
                val intent = Intent(this, SkydiveOverlayService::class.java)
                ContextCompat.startForegroundService(this, intent)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        GoldyCursor.onEvent(event)
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            SnapchatSupport.onWindowChanged(pkg, event.windowId)
            UniversalCameraHudController.onForegroundPackageChanged(pkg)
            if (ZeroTouchReadingDaemon.isReaderPackage(pkg)) {
                SkydiveOverlayService.instance?.notifyReaderDetected(pkg)
            }
        }
    }

    override fun onInterrupt() {
        GoldyCursor.clear()
        UniversalCameraHudController.cancel()
    }

    // Never pass a raw tree, arbitrary screen text, coordinates or private editor values to a caller.
    fun dumpActiveScreenSummary(): String = NativeListScroll.controlNames(this)

    fun readVisibleScreenText(): String = NativeListScroll.controlNames(this)

    internal fun safeActionWindow(windowId: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        val window = root.window ?: return false
        val users = getSystemService(android.os.UserManager::class.java) ?: return false
        if (users.userProfiles.size != 1 || (if (Build.VERSION.SDK_INT >= 30) users.isManagedProfile else !users.isSystemUser) ||
            getSystemService(android.app.KeyguardManager::class.java)?.isDeviceLocked != false ||
            getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked != false ||
            !root.refresh() || root.windowId != windowId || root.packageName == null ||
            window.id != windowId || !window.isActive || !window.isFocused || window.isInPictureInPictureMode ||
            window.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION ||
            (Build.VERSION.SDK_INT >= 30 && window.displayId != 0)) return false
        var remaining = 512
        fun safe(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (--remaining < 0 || depth > 24 || node.windowId != windowId ||
                node.packageName != root.packageName || unsafe(node)) return false
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: return false
                // A hidden child can still describe a payment or credential action.
                if (!safe(child, depth + 1)) return false
            }
            return true
        }
        return safe(root, 0)
    }

    override fun onDestroy() {
        GoldyCursor.clear()
        instance = null
        UniversalCameraHudController.cancel()
        super.onDestroy()
    }
}
