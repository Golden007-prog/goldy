package `in`.goldenskaraoke.sankalp.brain

/** Only tracks text inserted by Goldy into an empty local Ask box. A manual change,
 * lost focus, or replaced field invalidates the compare-and-set operation. */
class CursorDraft(private val selection: CursorSelection, val revision: Long, val started: Long) {
    private var expected = ""
    private var undo: String? = null
    private var redo: String? = null
    private var valid = true
    private var lastRequest = Long.MIN_VALUE

    fun active(now: Long, generation: Long): Boolean =
        valid && generation == revision && now - started in 0 until CursorSelection.LIFETIME_MS

    fun apply(screen: CursorScreen, command: CursorCommand, generation: Long, now: Long, request: Long,
              replace: (identity: String, before: String, after: String) -> Boolean): Boolean {
        val original = selection.screen
        val field = selection.target
        if (!active(now, generation) || request <= lastRequest || screen.owner.isBlank() ||
            original.owner != screen.owner || original.mode != CursorMode.Direct || screen.mode != CursorMode.Direct ||
            original.app != CursorApp.Goldy || screen.app != original.app || screen.displayId != 0 ||
            original.displayId != screen.displayId || original.rotation != screen.rotation ||
            original.windowId != screen.windowId || field.label != CursorLabel.Search ||
            screen.targets.singleOrNull { it.label == CursorLabel.Search }?.identity != field.identity) return false
        lastRequest = request
        val next = when (command) {
            CursorCommand.Undo -> undo ?: return false
            CursorCommand.Redo -> redo ?: return false
            is CursorCommand.Edit -> if (command.replace || expected.isEmpty()) command.text else "$expected ${command.text}"
            else -> return false
        }
        if (next.length > 180 || next.any { it.isISOControl() } || CommandSafety.isSensitiveLabel(next) ||
            CommandSafety.redactOtp(next).second || CommandSafety.blocksCommand(next) ||
            Regex("""\p{Nd}(?:[^\p{L}\p{Nd}]*\p{Nd}){3}""").containsMatchIn(next)) return false
        if (!replace(field.identity, expected, next)) {
            valid = false
            return false
        }
        if (command == CursorCommand.Undo) {
            redo = expected
            undo = null
        } else {
            undo = expected
            redo = null
        }
        expected = next
        return true
    }
}
