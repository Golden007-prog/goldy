package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator

/**
 * Goldy v4.1.0 Touchless Accessibility Controller:
 * - Reads active screen elements in <4ms for screen explanation & click-by-label
 * - Auto-starts SkydiveOverlayService when Always Listen (v4.2) is armed
 * - Types / edits text in ANY visible input box (with clipboard fallback & strict password/OTP firewall)
 * - Enforces prismNoulProb >= 0.90 safety gate before synthetic coordinate taps
 */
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
            isCredential(node) || CommandSafety.isSensitiveLabel(metadata(node))

        /** A generic Continue button on a checkout screen is still a payment action. */
        fun isUnsafeActionTarget(node: AccessibilityNodeInfo): Boolean =
            instance?.safeActionWindow(node.windowId) != true || !node.refresh() || unsafeTarget(node)

        /** A label, a clickable wrapper and its child icon can all bear different names. */
        private fun unsafeTarget(node: AccessibilityNodeInfo): Boolean {
            if (!node.isVisibleToUser || !node.isEnabled) return true
            var parent = node.parent
            var depth = 0
            while (parent != null && depth++ < 20) {
                if (unsafe(parent)) return true
                parent = parent.parent
            }
            var remaining = 128
            fun unsafeBranch(child: AccessibilityNodeInfo, level: Int): Boolean {
                if (--remaining < 0 || level > 16 || unsafe(child)) return true
                for (i in 0 until child.childCount) {
                    val item = child.getChild(i) ?: return true
                    if (item.isVisibleToUser && unsafeBranch(item, level + 1)) return true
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
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            SnapchatSupport.onWindowChanged(pkg, event.windowId)
            UniversalCameraHudController.onForegroundPackageChanged(pkg)
            if (ZeroTouchReadingDaemon.isReaderPackage(pkg)) {
                SkydiveOverlayService.instance?.notifyReaderDetected(pkg)
            }
        }
    }

    override fun onInterrupt() = UniversalCameraHudController.cancel()

    fun dumpActiveScreenSummary(): String {
        val root = rootInActiveWindow ?: return ""
        if (root.packageName?.toString() == "com.snapchat.android") return ""
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val sb = StringBuilder()
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || sb.length > 9000) return
            if (isSensitiveNode(node)) {
                // Keep a recognizable payment stop in the summary without leaking its value.
                sb.append("[Sensitive PIN or OTP field]\n")
                return
            }
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!label.isNullOrEmpty()) {
                node.getBoundsInScreen(rect)
                val nx = (rect.centerX().toFloat() / screenW).coerceIn(0f, 1f)
                val ny = (rect.centerY().toFloat() / screenH).coerceIn(0f, 1f)
                sb.append("[${"%.2f".format(nx)},${"%.2f".format(ny)}] ")
                if (node.isClickable) sb.append("(BTN) ")
                sb.append(CommandSafety.redactOtp(label).first.take(80)).append('\n')
            }
            for (i in 0 until node.childCount) {
                walk(node.getChild(i), depth + 1)
            }
        }
        walk(root, 0)
        return sb.toString()
    }

    fun readVisibleScreenText(maxChars: Int = 420): String {
        val root = rootInActiveWindow ?: return ""
        if (root.packageName?.toString() == "com.snapchat.android") return ""
        val parts = mutableListOf<String>()
        var total = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || total >= maxChars) return
            if (isSensitiveNode(node)) return
            if (node.isVisibleToUser) {
                val t = node.text?.toString()?.trim().orEmpty()
                if (t.length >= 2 && !t.startsWith("http")) {
                    parts.add(CommandSafety.redactOtp(t).first)
                    total += t.length + 1
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return CommandSafety.redactOtp(parts.distinct().joinToString(". ")).first.take(maxChars.coerceAtLeast(0))
    }

    private fun isSensitiveNode(node: AccessibilityNodeInfo): Boolean =
        isCredential(node) || CommandSafety.isSensitiveField(metadata(node))

    private fun copyToClipboard(text: String): Boolean {
        if (CommandSafety.redactOtp(text).second || CommandSafety.isSensitiveField(text)) return false
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Goldy", text))
        }.isSuccess
    }

    private fun candidateRoots(): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            val allWindows = windows.orEmpty()
                .sortedWith(
                    compareByDescending<android.view.accessibility.AccessibilityWindowInfo> { it.isFocused }
                        .thenByDescending { it.isActive }
                )
            for (w in allWindows) {
                w.root?.let { list.add(it) }
            }
        }
        rootInActiveWindow?.let { r ->
            if (list.none { it == r }) list.add(0, r)
        }
        return list
    }

    private fun findBestEditableNode(): AccessibilityNodeInfo? {
        val roots = candidateRoots()
        // 1. Prefer node with active input focus
        for (root in roots) {
            val focused = runCatching { root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }.getOrNull()
            if (focused != null && focused.isEditable && focused.isVisibleToUser) {
                return focused
            }
        }
        // 2. Fallback: find best visible editable node across windows (prefer focused, then widest)
        var best: AccessibilityNodeInfo? = null
        var bestScore = -1L
        val rect = Rect()
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 18) return
            if (node.isEditable && node.isEnabled && node.isVisibleToUser) {
                node.getBoundsInScreen(rect)
                val area = (rect.width().coerceAtLeast(1).toLong() * rect.height().coerceAtLeast(1).toLong())
                val score = (if (node.isFocused) 1_000_000_000L else 0L) + area
                if (score > bestScore) {
                    bestScore = score
                    best = node
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        for (root in roots) walk(root, 0)
        return best
    }

    fun typeTextIntoActiveOrVisibleField(
        text: String,
        append: Boolean = false,
        submitAfter: Boolean = false
    ): Pair<Boolean, String> {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return false to "Nothing to type yet."
        if (CommandSafety.redactOtp(cleanText).second || CommandSafety.isSensitiveField(cleanText)) {
            return false to "Please enter private details yourself."
        }
        val target = findBestEditableNode()
            ?: return false to if (copyToClipboard(cleanText)) "Copied. Tap a text box and say 'paste'." else "Select a text box first."
        if (!safeEditor(target)) {
            return false to "Please enter private details yourself."
        }

        val existingRaw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText) {
            ""
        } else {
            target.text?.toString().orEmpty()
        }
        val finalText = if (append && existingRaw.isNotBlank()) {
            "$existingRaw $cleanText"
        } else {
            cleanText
        }

        if (!target.isFocused && (!target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) || !safeEditor(target))) {
            return false to "Select a text box first."
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok && safeEditor(target) && copyToClipboard(finalText)) {
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        if (!ok) return false to "Could not type here."

        if (submitAfter) {
            val submitted = triggerImeEnterOrSubmit(target)
            return true to if (submitted) "Typed and pressed Enter." else "Typed your text."
        }
        return true to "Typed your text."
    }

    private fun safeEditor(target: AccessibilityNodeInfo): Boolean {
        if (!target.refresh() || !target.isEditable || unsafeTarget(target)) return false
        if (CommandSafety.redactOtp(target.text?.toString().orEmpty()).second) return false
        // Segmented PIN/OTP fields commonly put the only label beside the first digit.
        val container = target.parent ?: return true
        for (i in 0 until container.childCount) {
            val sibling = container.getChild(i) ?: continue
            if (sibling.isVisibleToUser && !sibling.isEditable && isSensitiveNode(sibling)) return false
        }
        return true
    }

    private fun triggerImeEnterOrSubmit(target: AccessibilityNodeInfo): Boolean {
        if (!safeEditor(target) || !target.isFocused || !safeActionWindow(target.windowId)) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val ok = target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            if (ok) return true
        }
        val root = rootInActiveWindow ?: return false
        return PhoneVoiceController.clickNodeByLabel(root, "search") ||
            PhoneVoiceController.clickNodeByLabel(root, "send") ||
            PhoneVoiceController.clickNodeByLabel(root, "go")
    }

    fun performFieldEditAction(op: String): String {
        if (op == "hide_keyboard") {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return "Keyboard hidden."
        }
        val target = findBestEditableNode()
            ?: return "No active text box found on screen."
        if (!safeEditor(target)) return "Please edit private fields yourself."

        return when (op) {
            "enter" -> {
                if (triggerImeEnterOrSubmit(target)) "Pressed Enter."
                else "No Enter/Search action available here."
            }
            "clear" -> {
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Cleared text."
                else "Could not clear this box."
            }
            "delete_word" -> {
                val cur = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && target.isShowingHintText) ""
                else target.text?.toString().orEmpty()
                val updated = cur.trimEnd().replace(Regex("\\S+$"), "").trimEnd()
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated) }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Deleted last word."
                else "Could not edit this box."
            }
            "select_all" -> {
                val len = target.text?.length ?: 0
                val args = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
                }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)) "Selected all text."
                else "Could not select text here."
            }
            "copy" -> {
                if (target.performAction(AccessibilityNodeInfo.ACTION_COPY)) "Copied text."
                else {
                    val cur = target.text?.toString().orEmpty()
                    if (cur.isNotBlank() && copyToClipboard(cur)) "Copied text." else "Nothing selected to copy."
                }
            }
            "cut" -> {
                if (target.performAction(AccessibilityNodeInfo.ACTION_CUT)) "Cut text."
                else "Could not cut text here."
            }
            "paste" -> {
                val payload = runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.primaryClip?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text?.toString()
                }.getOrNull() ?: return "Paste directly in the app."
                if (CommandSafety.isSensitiveField(payload) || CommandSafety.redactOtp(payload).second || !safeEditor(target)) {
                    return "Please paste private details yourself."
                }
                if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) "Pasted text."
                else "Nothing on clipboard to paste."
            }
            else -> "Done."
        }
    }

    private fun safeActionWindow(windowId: Int): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.windowId != windowId) return false
        var remaining = 512
        fun safe(node: AccessibilityNodeInfo, depth: Int): Boolean {
            if (--remaining < 0 || depth > 24 || unsafe(node)) return false
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: return false
                if (child.isVisibleToUser && !safe(child, depth + 1)) return false
            }
            return true
        }
        return safe(root, 0)
    }

    fun performGuardedTap(normX: Float, normY: Float, prismNoulProb: Double): Boolean {
        if (prismNoulProb !in 0.90..1.0 || normX !in 0f..1f || normY !in 0f..1f) return false
        val dm = resources.displayMetrics
        val x = (normX * dm.widthPixels).toInt()
        val y = (normY * dm.heightPixels).toInt()
        // Never dispatch a blind gesture into a changed or obscured payment screen.
        val bounds = Rect()
        fun targetAt(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 24 || !node.isVisibleToUser) return null
            node.getBoundsInScreen(bounds)
            if (!bounds.contains(x, y)) return null
            for (i in node.childCount - 1 downTo 0) {
                val child = node.getChild(i) ?: continue
                targetAt(child, depth + 1)?.let { return it }
            }
            return node.takeIf { it.isClickable }
        }
        val target = targetAt(rootInActiveWindow ?: return false, 0) ?: return false
        if (isUnsafeActionTarget(target)) return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    override fun onDestroy() {
        instance = null
        UniversalCameraHudController.cancel()
        super.onDestroy()
    }
}
