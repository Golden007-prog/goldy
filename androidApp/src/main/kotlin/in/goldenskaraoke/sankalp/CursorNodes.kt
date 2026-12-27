package `in`.goldenskaraoke.sankalp

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.text.InputType
import android.view.WindowManager
import `in`.goldenskaraoke.sankalp.brain.CursorBox
import android.graphics.Rect
import android.os.Build
import android.os.UserManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import `in`.goldenskaraoke.sankalp.brain.CursorApp
import `in`.goldenskaraoke.sankalp.brain.CursorLabel
import `in`.goldenskaraoke.sankalp.brain.CursorMode
import `in`.goldenskaraoke.sankalp.brain.CursorOptions
import `in`.goldenskaraoke.sankalp.brain.CursorScreen
import `in`.goldenskaraoke.sankalp.brain.CursorTarget

/** Exact application resources plus matching accessible names. Unknown layouts fail closed. */
internal object CursorNodePolicy {
    fun fullRow(listTop: Int, listBottom: Int, top: Int, bottom: Int) =
        top >= listTop && bottom <= listBottom && top < bottom

    private val result = Regex("""Result (?:[1-9]|[1-3][0-9]|40)""")
    private val youtube = mapOf(
        "menu_item_1" to CursorLabel.Search,
        "action_search" to CursorLabel.Search,
        "search_button" to CursorLabel.Search,
        "toolbar_search_button" to CursorLabel.Search,
        "home" to CursorLabel.Home,
        "subscriptions" to CursorLabel.Subscriptions,
        "library" to CursorLabel.Library,
        "explore" to CursorLabel.Explore
    )
    private val maps = mapOf(
        "search_omnibox_text_box" to CursorLabel.Search,
        "search_omnibox_container" to CursorLabel.Search,
        "search_button" to CursorLabel.Search,
        "explore_tab" to CursorLabel.Explore,
        "saved_tab" to CursorLabel.Saved
    )

    fun label(app: CursorApp, id: String?, type: String?, description: String?, text: String?): CursorLabel? {
        if (id == null || !id.startsWith("${app.packageId}:id/") ||
            type !in setOf("android.widget.Button", "android.widget.ImageButton", "android.widget.ImageView",
                "android.widget.TextView", "android.view.View")) return null
        if (app == CursorApp.Fixture) {
            if (type != "android.widget.Button" || !description.isNullOrBlank()) return null
            return when (id.substringAfter('/')) {
                "search_top", "search_bottom" -> CursorLabel.Search.takeIf { text == "Search" }
                "run_search" -> CursorLabel.Find.takeIf { text == "Find" }
                "result" -> CursorLabel.Result.takeIf { text != null && result.matches(text) }
                else -> null
            }
        }
        val role = when (app) {
            CursorApp.Goldy, CursorApp.Fixture -> return null
            CursorApp.Maps -> maps
            CursorApp.YouTube -> youtube
        }[id.substringAfter('/')] ?: return null
        val labels = listOfNotNull(description, text).filter(String::isNotBlank)
        return role.takeIf { labels.isNotEmpty() && labels.all { value ->
            CursorLabel.named(value) == role || (app == CursorApp.Maps && role == CursorLabel.Search &&
                value.trim().equals("Search here", ignoreCase = true))
        } }
    }
}

/**
 * One synchronous frame. Nodes stay on the stack and never cross an utterance. An active view
 * is required again at click time. No coordinate dispatch, parent clicks, OCR or image capture.
 */
internal class CursorNodes private constructor(
    val screen: CursorScreen,
    private val nodes: Map<String, AccessibilityNodeInfo>,
    val list: AccessibilityNodeInfo?
) {
    fun node(target: CursorTarget) = nodes[target.identity]

    companion object {
        fun ordinaryEditor(node: AccessibilityNodeInfo): Boolean =
            node.viewIdResourceName == "${CursorApp.Fixture.packageId}:id/query" &&
                node.className == "android.widget.EditText" && node.hintText?.toString() == "Topic" &&
                node.isVisibleToUser && node.isFocused && node.isEnabled && node.isEditable && !node.isPassword &&
                node.childCount == 0 && node.inputType == (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) &&
                node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT } &&
                !SankalpAccessibilityService.privateForCursor(node)

        fun read(service: SankalpAccessibilityService, owner: String, options: CursorOptions, pointerWindow: Int?): CursorNodes? {
            if (service !== SankalpAccessibilityService.instance) return null
            val users = service.getSystemService(UserManager::class.java) ?: return null
            // Android doesn't consistently expose the foreground node's user across releases.
            if (users.userProfiles.size != 1 || (if (Build.VERSION.SDK_INT >= 30) users.isManagedProfile else !users.isSystemUser)) return null
            val root = service.rootInActiveWindow ?: return null
            val app = CursorApp.entries.singleOrNull {
                it != CursorApp.Goldy && it.packageId == root.packageName?.toString() && options.mode(it) != CursorMode.Off
            } ?: return null
            // A sideloaded app can claim an unoccupied package name and invent resource IDs.
            // Restrict external targets to system-provided Google apps and their signed updates.
            val info = service.packageManager.getApplicationInfo(app.packageId, 0)
            if (!info.enabled || service.magnificationController.scale != 1f) return null
            if (app == CursorApp.Fixture) {
                if (!BuildConfig.DEBUG || service.packageManager.checkSignatures(service.packageName, app.packageId) !=
                    PackageManager.SIGNATURE_MATCH) return null
            } else if (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) return null
            if (!root.refresh() || !root.isVisibleToUser || root.packageName?.toString() != app.packageId) return null
            val window = root.window ?: return null
            if (!window.isActive || !window.isFocused || window.type != AccessibilityWindowInfo.TYPE_APPLICATION ||
                window.id < 0 || window.id != root.windowId || window.isInPictureInPictureMode ||
                (Build.VERSION.SDK_INT >= 30 && window.displayId != 0)) return null
            val windows = service.windows
            if (windows.count { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } != 1 ||
                windows.none { it.id == window.id && it.isActive && it.isFocused } ||
                windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return null
            val occlusions = windows.filter {
                it.layer > window.layer && !(it.id == pointerWindow && it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY)
            }.map { Rect().also(it::getBoundsInScreen) }
            val appBounds = Rect().also(window::getBoundsInScreen)
            val display = service.getSystemService(WindowManager::class.java)?.defaultDisplay ?: return null
            if (display.displayId != 0) return null
            for (obstacle in occlusions) {
                if (obstacle.width() >= appBounds.width() && obstacle.height() < appBounds.height()) {
                    if (obstacle.top <= appBounds.top) appBounds.top = maxOf(appBounds.top, obstacle.bottom)
                    else if (obstacle.bottom >= appBounds.bottom) appBounds.bottom = minOf(appBounds.bottom, obstacle.top)
                }
            }
            if (appBounds.isEmpty) return null
            val viewport = CursorBox(appBounds.left, appBounds.top, appBounds.right, appBounds.bottom)
            var list: AccessibilityNodeInfo? = null
            var resultNumber: Int? = null
            val targets = mutableListOf<CursorTarget>()
            val nodes = mutableMapOf<String, AccessibilityNodeInfo>()
            var remaining = 384
            fun visit(node: AccessibilityNodeInfo, depth: Int): Boolean {
                if (--remaining < 0 || depth > 20 || node.windowId != window.id || node.packageName?.toString() != app.packageId) return false
                val resource = node.viewIdResourceName
                // Reject private metadata even on invisible children or siblings before selecting anything.
                if (!node.isVisibleToUser) return !SankalpAccessibilityService.privateForCursor(node)
                val editor = app == CursorApp.Fixture && ordinaryEditor(node)
                if (node.isPassword || (node.isEditable && !editor) || node.className == "android.webkit.WebView" ||
                    (Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive) ||
                    SankalpAccessibilityService.privateForCursor(node)) return false
                if (app == CursorApp.Fixture) {
                    if (resource == "${app.packageId}:id/results" && node.className == "android.widget.ListView") {
                        if (list != null || !node.isEnabled) return false
                        list = node
                    }
                    if (resource == "${app.packageId}:id/detail" && node.className == "android.widget.TextView") {
                        val value = node.text?.toString() ?: return false
                        if (!value.startsWith("Opened result ")) return false
                        resultNumber = value.removePrefix("Opened result ").toIntOrNull()?.takeIf { it in 1..40 } ?: return false
                    }
                }
                if (editor || (node.isClickable && node.isEnabled && !node.isCheckable && node.childCount == 0 &&
                    node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK && it.label.isNullOrBlank() })) {
                    val label = if (editor) CursorLabel.Query else CursorNodePolicy.label(app, node.viewIdResourceName, node.className?.toString(),
                        node.contentDescription?.toString(), node.text?.toString())
                    if (label != null) {
                        val rect = Rect().also(node::getBoundsInScreen)
                        if (label == CursorLabel.Result) {
                            val parent = list ?: return false
                            val bounds = Rect().also(parent::getBoundsInScreen)
                            // A partly scrolled-off first child must not consume a spoken ordinal.
                            if (!CursorNodePolicy.fullRow(bounds.top, bounds.bottom, rect.top, rect.bottom) ||
                                rect.left < bounds.left || rect.right > bounds.right) return true
                        }
                        val row = if (label == CursorLabel.Result) node.text.toString().substringAfter("Result ") else ""
                        val id = "${node.viewIdResourceName}:${node.hashCode()}:$row"
                        if (rect.isEmpty || !appBounds.contains(rect) || occlusions.any { Rect.intersects(it, rect) } ||
                            nodes.put(id, node) != null || targets.size >= 32) return false
                        targets += CursorTarget(label, id, rect.left, rect.top, rect.right, rect.bottom)
                    }
                }
                for (i in 0 until node.childCount) if (!visit(node.getChild(i) ?: return false, depth + 1)) return false
                return true
            }
            if (!visit(root, 0)) {
                return null
            }
            return CursorNodes(CursorScreen(owner, app, options.mode(app), window.id, targets,
                viewport, service.resources.displayMetrics.density, display.rotation, display.displayId,
                service.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL,
                resultNumber = resultNumber), nodes, list)
        }
    }
}
