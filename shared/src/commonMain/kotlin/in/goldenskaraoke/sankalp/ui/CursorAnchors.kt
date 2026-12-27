package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import `in`.goldenskaraoke.sankalp.brain.CursorControls
import `in`.goldenskaraoke.sankalp.brain.CursorLabel
import `in`.goldenskaraoke.sankalp.brain.CursorTarget
import kotlin.math.roundToInt

/**
 * In-app targets come from Goldy's own UI. No Accessibility permission or screen inspection.
 * Only live, fully visible anchors contribute. A new composition gets a new identity.
 * All access is synchronous on the UI thread.
 */
object CursorAnchors {
    private class Anchor(val label: CursorLabel, val id: String, val click: () -> Boolean,
                         val editor: ((String, String) -> Boolean)?) {
        var layout: LayoutCoordinates? = null
        fun target(): CursorTarget? {
            val node = layout?.takeIf { it.isAttached } ?: return null
            val bounds = node.boundsInWindow()
            if (bounds.isEmpty || bounds.width < node.size.width - 1 || bounds.height < node.size.height - 1) return null
            return CursorTarget(label, id, bounds.left.roundToInt(), bounds.top.roundToInt(),
                bounds.right.roundToInt(), bounds.bottom.roundToInt()).takeIf { it.valid() }
        }
    }

    private var next = 0L
    private var account: String? = null
    private val items = mutableListOf<Anchor>()
    var onScreenExit: (() -> Unit)? = null

    @Composable
    internal fun Screen(owner: String?, route: String) {
        DisposableEffect(owner, route) {
            account = owner
            onDispose {
                account = null
                CursorControls.invalidate()
                onScreenExit?.invoke()
            }
        }
    }

    @Composable
    internal fun attach(modifier: Modifier, label: CursorLabel, enabled: Boolean,
                        editor: ((String, String) -> Boolean)? = null, click: () -> Boolean): Modifier {
        if (!enabled) return modifier
        val latest = rememberUpdatedState(click)
        val edit = rememberUpdatedState(editor)
        val anchor = remember(label) { Anchor(label, (++next).toString(), { latest.value() },
            { before, after -> edit.value?.invoke(before, after) == true }) }
        DisposableEffect(anchor) {
            items += anchor
            onDispose {
                items.remove(anchor)
                anchor.layout = null
            }
        }
        return modifier.onGloballyPositioned { anchor.layout = it }
    }

    fun visible(owner: String): List<CursorTarget> =
        if (owner.isBlank() || owner != account) emptyList() else items.mapNotNull { it.target() }

    fun replace(owner: String, id: String, before: String, after: String) =
        account == owner && owner.isNotBlank() && items.singleOrNull {
            it.id == id && it.label == CursorLabel.Search && it.target() != null
        }?.editor?.invoke(before, after) == true

    fun activate(owner: String, target: CursorTarget): Boolean =
        account == owner && owner.isNotBlank() && items.singleOrNull { it.target() == target }?.click?.invoke() == true
}

@Composable
internal fun Modifier.cursorTarget(label: CursorLabel, enabled: Boolean = true, click: () -> Boolean): Modifier =
    CursorAnchors.attach(this, label, enabled, click = click)

internal expect fun cursorDebugBuild(): Boolean
