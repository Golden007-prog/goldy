package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.abs

/** Geometry in the active window's physical pixels. Never a coordinate to tap. */
data class CursorTarget(
    val label: CursorLabel, val identity: String,
    val left: Int, val top: Int, val right: Int, val bottom: Int
) {
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
    fun valid() = identity.isNotBlank() && left in 0..65534 && top in 0..65534 &&
        right in (left + 1)..65535 && bottom in (top + 1)..65535
}

data class CursorScreen(
    val owner: String, val app: CursorApp, val mode: CursorMode, val windowId: Int, val targets: List<CursorTarget>,
    val viewport: CursorBox = CursorBox(0, 0, 65535, 65535), val density: Float = 1f,
    val rotation: Int = 0, val displayId: Int = 0, val rtl: Boolean = false,
    val contentVersion: Long = 0, val resultNumber: Int? = null
)

data class CursorSelection(
    val screen: CursorScreen, val target: CursorTarget, val since: Long,
    val choices: List<CursorTarget> = emptyList(), val grid: CursorBox? = null,
    val mark: CursorMark = CursorMark.None, val continuous: Boolean = false
) {
    fun current(now: Long, visible: CursorScreen) = since >= 0 && now >= since && now - since < LIFETIME_MS &&
        visible == screen && (target in visible.targets || (target.label == CursorLabel.Pointer && visible.viewport.contains(target)))
    val actionable get() = target.label !in setOf(CursorLabel.Pointer, CursorLabel.TestVoice, CursorLabel.TeachWake, CursorLabel.Query, CursorLabel.Find) &&
        choices.isEmpty() && grid == null
    companion object { const val LIFETIME_MS = 15_000L }
}

sealed interface CursorStep {
    data class Highlight(val selection: CursorSelection, val message: String = "") : CursorStep
    data class Change(val selection: CursorSelection, val command: CursorCommand) : CursorStep
    data class Activate(val selection: CursorSelection) : CursorStep
    data class End(val message: String) : CursorStep
}

/** Deterministic and side-effect free. A failed move or stale selection always clears the pointer. */
object CursorPolicy {
    const val STALE = "Point again. The screen or selection changed."
    const val UNAVAILABLE = "I can’t find one safe control here."
    const val GUIDANCE = "Tap it yourself, or enable direct commands in Voice → Cursor."
    const val MANUAL = "Please finish this step yourself."

    fun resolve(
        command: CursorCommand, previous: CursorSelection?, screen: CursorScreen, now: Long,
        appearance: CursorAppearance = CursorAppearance()
    ): CursorStep {
        if (command == CursorCommand.Yield) return CursorStep.End("You’re in control.")
        if (command == CursorCommand.Hide) return CursorStep.End("Cursor hidden.")
        if (command == CursorCommand.Blocked) return CursorStep.End(LocalCommands.BLOCKED)
        if (screen.owner.isBlank() || screen.windowId < 0 || screen.mode == CursorMode.Off ||
            !screen.viewport.valid() || screen.displayId != 0 || screen.rotation !in 0..3 ||
            !screen.density.isFinite() || screen.density !in 0.5f..8f || screen.targets.size > 60 ||
            screen.targets.any { !it.valid() || !screen.viewport.contains(it) || it.label == CursorLabel.Pointer } ||
            screen.targets.distinctBy { it.identity }.size != screen.targets.size || now < 0)
            return CursorStep.End(UNAVAILABLE)
        val area = screen.viewport
        fun fresh(target: CursorTarget) = CursorSelection(screen, target, now)
        val current = previous?.takeIf { it.current(now, screen) }
        val ordered = screen.targets.sortedWith(compareBy({ it.top }, { if (screen.rtl) -it.x else it.x }))
        fun guide(target: CursorTarget?, message: String = ""): CursorStep {
            if (target == null || ordered.any { it != target && it.left < target.right && it.right > target.left &&
                    it.top < target.bottom && it.bottom > target.top }) return CursorStep.End(UNAVAILABLE)
            return CursorStep.Highlight(fresh(target), message)
        }
        when (command) {
            CursorCommand.Show -> return CursorStep.Highlight(fresh(area.point()), "Cursor ready.")
            CursorCommand.Grid -> return CursorStep.Highlight(fresh(area.point()).copy(grid = area), "Choose 1 to 9.")
            is CursorCommand.Point, is CursorCommand.Direct -> {
                val label = if (command is CursorCommand.Point) command.label else (command as CursorCommand.Direct).label
                val matches = ordered.filter { it.label == label }
                if (matches.size > 9) return CursorStep.End("Too many matches. Narrow the view first.")
                if (matches.size > 1) return CursorStep.Highlight(fresh(area.point()).copy(choices = matches), "Which one?")
                val found = matches.singleOrNull()
                if (found == null && label == CursorLabel.TestVoice) return CursorStep.End("Open Voice → My voice and look for Test my voice.")
                if (found == null && label == CursorLabel.TeachWake) return CursorStep.End("Set up My voice first. Then scroll to Offline wake phrase in Hands-free.")
                val visual = guide(found)
                if (visual !is CursorStep.Highlight || command is CursorCommand.Point) return visual
                if (!visual.selection.actionable) return CursorStep.End(MANUAL)
                if (screen.mode != CursorMode.Direct) return visual.copy(message = GUIDANCE)
                if (appearance.pointFirst) return visual.copy(message = "Say “Tap that” when ready.")
                return CursorStep.Activate(visual.selection)
            }
            else -> Unit
        }
        if (current == null) return CursorStep.End(STALE)
        return when (command) {
            is CursorCommand.Pick -> {
                if (current.grid != null) {
                    val cell = current.grid.cell(command.ordinal) ?: return CursorStep.End(STALE)
                    CursorStep.Highlight(fresh(cell.point()).copy(grid = cell), "Grid position only.")
                } else {
                    val options = when {
                        command.role != null -> ordered.filter { it.label == command.role }
                        current.choices.isNotEmpty() -> current.choices
                        current.target.label != CursorLabel.Pointer && ordered.count { it.label == current.target.label } > 1 ->
                            ordered.filter { it.label == current.target.label }
                        command.ordinal == -1 -> ordered
                        else -> return CursorStep.End(STALE)
                    }
                    guide(if (command.ordinal == -1) options.lastOrNull() else options.getOrNull(command.ordinal - 1))
                }
            }
            is CursorCommand.Cycle -> {
                val index = ordered.indexOf(current.target)
                guide(ordered.getOrNull(if (index == -1 && command.delta > 0) 0 else index + command.delta))
            }
            is CursorCommand.Move -> {
                if (current.target.label == CursorLabel.Pointer) {
                    val dx = when (command) { CursorCommand.Move.Left -> -1; CursorCommand.Move.Right -> 1; else -> 0 }
                    val dy = when (command) { CursorCommand.Move.Up -> -1; CursorCommand.Move.Down -> 1; else -> 0 }
                    CursorStep.Highlight(fresh(area.move(current.target, CursorCommand.Motion(dx, dy, 24), screen.density)))
                } else guide(next(current.target, command, ordered))
            }
            is CursorCommand.Position -> CursorStep.Highlight(fresh(area.position(command, screen.density)))
            is CursorCommand.Motion -> CursorStep.Highlight(fresh(area.move(current.target, command, screen.density))
                .copy(continuous = command.continuous))
            is CursorCommand.Annotate -> CursorStep.Highlight(current.copy(mark = command.mark))
            CursorCommand.Freeze, CursorCommand.Slower -> CursorStep.Highlight(current.copy(continuous = false), "Ready.")
            CursorCommand.Options -> CursorStep.Highlight(current, ordered.map { it.label.title }.distinct().take(5)
                .joinToString(", ").ifBlank { "Try moving left or right." })
            CursorCommand.Explain -> CursorStep.Highlight(current, explanation(current.target.label, appearance.bengali))
            CursorCommand.Activate, CursorCommand.OpenResult -> {
                if (command == CursorCommand.OpenResult && current.target.label != CursorLabel.Result) return CursorStep.End(STALE)
                if (!current.actionable || guide(current.target) !is CursorStep.Highlight) CursorStep.End(MANUAL)
                else if (screen.mode == CursorMode.Direct) CursorStep.Activate(current)
                else CursorStep.Highlight(current, GUIDANCE)
            }
            is CursorCommand.Edit, CursorCommand.SearchNow, is CursorCommand.Scroll -> {
                if (screen.mode != CursorMode.Direct) CursorStep.Highlight(current, GUIDANCE)
                else if (screen.app != CursorApp.Fixture) CursorStep.End(MANUAL)
                else if (command is CursorCommand.Scroll && ordered.none { it.label == CursorLabel.Result }) CursorStep.End(STALE)
                else if (command !is CursorCommand.Scroll && current.target.label != CursorLabel.Query) CursorStep.End(STALE)
                else CursorStep.Change(current, command)
            }
            else -> CursorStep.End(MANUAL)
        }
    }

    private fun explanation(label: CursorLabel, bengali: Boolean) = when (label) {
        CursorLabel.Search, CursorLabel.Query -> if (bengali) "এখানে খোঁজার জন্য লিখুন।" else "This is where you enter a search."
        CursorLabel.TestVoice -> if (bengali) "আপনার ফোনেই কণ্ঠ পরীক্ষা করুন।" else "Try your voice privately. Start the check yourself."
        CursorLabel.TeachWake -> if (bengali) "নিজে দুবার হে গোল্ডি বলুন।" else "Teach your usual pace with two short readings."
        CursorLabel.Result -> if (bengali) "এই ফলাফলটি খুলুন।" else "This opens the selected result."
        CursorLabel.Pointer -> if (bengali) "প্রথমে একটি বোতাম বেছে নিন।" else "Choose a control first."
        CursorLabel.Theme -> if (bengali) "আলো বা অন্ধকার বেছে নিন।" else "Switches between light and dark."
        else -> if (bengali) "${label.title} খুলতে এখানে চাপুন।" else "This opens ${label.title}."
    }

    /** Prefer the next control in the same row or column. Do not wrap, interpolate taps or break a tie by traversal order. */
    private fun next(current: CursorTarget, move: CursorCommand.Move, targets: List<CursorTarget>): CursorTarget? {
        val ranked = targets.mapNotNull { candidate ->
            val dx = candidate.x - current.x
            val dy = candidate.y - current.y
            val (along, across) = when (move) {
                CursorCommand.Move.Left -> -dx to abs(dy)
                CursorCommand.Move.Right -> dx to abs(dy)
                CursorCommand.Move.Up -> -dy to abs(dx)
                CursorCommand.Move.Down -> dy to abs(dx)
            }
            // The Home input sits one status row above the dock. On a narrow phone the
            // nearest left/right dock control can be farther down than it is across.
            // Scale the travel limit with the controls, never with the whole screen.
            val height = maxOf(current.bottom - current.top, candidate.bottom - candidate.top)
            if (along <= 0 || along > 6 * height || across > minOf(2 * along, 3 * height)) null
            else candidate to (along + 2 * across)
        }
        val best = ranked.minOfOrNull { it.second } ?: return null
        return ranked.singleOrNull { it.second == best }?.first
    }
}
