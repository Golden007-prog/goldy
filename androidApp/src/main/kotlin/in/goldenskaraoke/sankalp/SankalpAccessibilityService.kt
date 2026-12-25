package `in`.goldenskaraoke.sankalp

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Chapter 18: Extracts normalized [x, y] bounding coordinates from rootInActiveWindow
 * in <4ms (zero screenshot OCR cost) and enforces the prismNoulProb >= 0.90 safety gate
 * before executing any synthetic tap gesture.
 */
class SankalpAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: SankalpAccessibilityService? = null
    }

    private var cameraController: UniversalCameraHudController? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        cameraController = UniversalCameraHudController(this)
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
