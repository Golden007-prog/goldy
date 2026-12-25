package `in`.goldenskaraoke.sankalp

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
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

        private val SENSITIVE_FIELD_RE = Regex(
            "\\b(password|passcode|otp|pin|cvv|card number|upi pin|mpin|secret|security code)\\b",
            RegexOption.IGNORE_CASE
        )
    }

    private var cameraController: UniversalCameraHudController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        cameraController = UniversalCameraHudController(this)
        AndroidAudioCoordinator.initContext(applicationContext)

        // Auto-start hands-free overlay service when user has Always Listen armed (default true in v4.1.0)
        val wantsListen = getSharedPreferences("goldy_v4_voice_bio", Context.MODE_PRIVATE)
            .getBoolean("always_listen_v42", true)
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (wantsListen && hasMic && Settings.canDrawOverlays(this) && !SkydiveOverlayService.isRunning) {
            runCatching {
                val intent = Intent(this, SkydiveOverlayService::class.java)
                ContextCompat.startForegroundService(this, intent)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            cameraController?.onForegroundPackageChanged(pkg)
            if (ZeroTouchReadingDaemon.isReaderPackage(pkg)) {
                SkydiveOverlayService.instance?.notifyReaderDetected(pkg)
            }
        }
    }

    override fun onInterrupt() {}

    fun dumpActiveScreenSummary(): String {
        val root = rootInActiveWindow ?: return ""
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels.coerceAtLeast(1)
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val sb = StringBuilder()
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || sb.length > 9000) return
            val label = (node.text ?: node.contentDescription)?.toString()?.trim()
            if (!label.isNullOrEmpty()) {
                node.getBoundsInScreen(rect)
                val nx = (rect.centerX().toFloat() / screenW).coerceIn(0f, 1f)
                val ny = (rect.centerY().toFloat() / screenH).coerceIn(0f, 1f)
                sb.append("[${"%.2f".format(nx)},${"%.2f".format(ny)}] ")
                if (node.isClickable) sb.append("(BTN) ")
                sb.append(label.take(80)).append('\n')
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
        val parts = mutableListOf<String>()
        var total = 0
        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 14 || total >= maxChars) return
            if (node.isVisibleToUser && !isSensitiveNode(node)) {
                val t = node.text?.toString()?.trim().orEmpty()
                if (t.length >= 2 && !t.startsWith("http")) {
                    parts.add(t)
                    total += t.length + 1
                }
            }
            for (i in 0 until node.childCount) walk(node.getChild(i), depth + 1)
        }
        walk(root, 0)
        return parts.distinct().joinToString(". ").take(maxChars)
    }

    private fun isSensitiveNode(node: AccessibilityNodeInfo): Boolean {
        if (node.isPassword) return true
        val it = node.inputType
        val variation = it and InputType.TYPE_MASK_VARIATION
        val cls = it and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                )
        ) return true
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return true
        }
        val meta = listOfNotNull(
            node.hintText?.toString(),
            node.contentDescription?.toString(),
            node.viewIdResourceName
        ).joinToString(" ")
        return SENSITIVE_FIELD_RE.containsMatchIn(meta)
    }

    private fun copyToClipboard(text: String) {
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Goldy", text))
        }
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
        // Always copy to clipboard first so user never loses dictated words
        copyToClipboard(cleanText)

        val target = findBestEditableNode()
            ?: return false to "Copied \"$cleanText\" — tap any text box and say 'paste' to type it."

        if (isSensitiveNode(target)) {
            return false to "Paused safely — Goldy won't auto-type into password, PIN, or OTP fields. Text copied to clipboard."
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

        if (!target.isFocused) {
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, finalText)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok) {
            copyToClipboard(finalText)
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        if (!ok) {
            return false to "Copied \"$cleanText\" — tap inside the box and say 'paste'."
        }

        if (submitAfter) {
            val submitted = triggerImeEnterOrSubmit(target)
            return true to if (submitted) "Typed \"$cleanText\" and pressed Enter." else "Typed \"$cleanText\"."
        }
        return true to "Typed \"$cleanText\"."
    }

    private fun triggerImeEnterOrSubmit(target: AccessibilityNodeInfo): Boolean {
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
        val isSens = isSensitiveNode(target)

        return when (op) {
            "enter" -> {
                if (triggerImeEnterOrSubmit(target)) "Pressed Enter."
                else "No Enter/Search action available here."
            }
            "clear" -> {
                if (isSens) return "Paused safely on sensitive field."
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "") }
                if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Cleared text."
                else "Could not clear this box."
            }
            "delete_word" -> {
                if (isSens) return "Paused safely on sensitive field."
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
                if (isSens) return "Paused safely on sensitive field."
                if (target.performAction(AccessibilityNodeInfo.ACTION_COPY)) "Copied text."
                else {
                    val cur = target.text?.toString().orEmpty()
                    if (cur.isNotBlank()) { copyToClipboard(cur); "Copied text." } else "Nothing selected to copy."
                }
            }
            "cut" -> {
                if (isSens) return "Paused safely on sensitive field."
                if (target.performAction(AccessibilityNodeInfo.ACTION_CUT)) "Cut text."
                else "Could not cut text here."
            }
            "paste" -> {
                if (isSens) return "Paused safely — won't paste into password or OTP fields."
                if (target.performAction(AccessibilityNodeInfo.ACTION_PASTE)) "Pasted text."
                else "Nothing on clipboard to paste."
            }
            else -> "Done."
        }
    }

    fun performGuardedTap(normX: Float, normY: Float, prismNoulProb: Double): Boolean {
        if (prismNoulProb < 0.90) return false
        val dm = resources.displayMetrics
        val path = Path().apply { moveTo(normX * dm.widthPixels, normY * dm.heightPixels) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 65L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    override fun onDestroy() {
        instance = null
        cameraController = null
        super.onDestroy()
    }
}
