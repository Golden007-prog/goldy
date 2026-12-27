package `in`.goldenskaraoke.sankalp.brain

/** The adapter can check an outcome more than once. It must never dispatch again to do so. */
class CursorEvidence(
    private val selected: CursorSelection,
    private val command: CursorCommand,
    private val generation: Long,
    private val started: Long
) {
    fun valid(now: Long, revision: Long) = revision == generation && selected.current(started, selected.screen) && now - started in 0L..1_400L
    fun match(now: Long, revision: Long, screen: CursorScreen, draftMatches: Boolean): CursorStep.Highlight? {
        val before = selected.screen
        if (!valid(now, revision) || before.app != CursorApp.Fixture || before.mode != CursorMode.Direct ||
            before.owner != screen.owner || before.app != screen.app || before.windowId != screen.windowId ||
            before.rotation != screen.rotation || before.displayId != screen.displayId ||
            before.viewport != screen.viewport || screen.mode != CursorMode.Direct) return null
        val next = when {
            command is CursorCommand.Scroll -> {
                val previous = before.targets.firstOrNull { it.label == CursorLabel.Result } ?: return null
                val first = screen.targets.firstOrNull { it.label == CursorLabel.Result } ?: return null
                val from = previous.identity.substringAfterLast(':').toIntOrNull() ?: return null
                val to = first.identity.substringAfterLast(':').toIntOrNull() ?: return null
                if ((command.forward && to <= from) || (!command.forward && to >= from)) return null
                first to "List moved."
            }
            command == CursorCommand.SearchNow -> {
                val result = screen.targets.firstOrNull { it.label == CursorLabel.Result } ?: return null
                result to "Search results."
            }
            command is CursorCommand.Edit || selected.target.label == CursorLabel.Search -> {
                val editor = screen.targets.singleOrNull { it.label == CursorLabel.Query } ?: return null
                if (!draftMatches || (command is CursorCommand.Edit && editor != selected.target)) return null
                editor to if (command is CursorCommand.Edit) "Draft updated. Nothing sent." else "Search field ready."
            }
            selected.target.label == CursorLabel.Result -> {
                val wanted = selected.target.identity.substringAfterLast(':').toIntOrNull() ?: return null
                if (screen.resultNumber != wanted) return null
                screen.viewport.point() to "Opened result $wanted."
            }
            else -> return null
        }
        return CursorStep.Highlight(CursorSelection(screen, next.first, now), next.second)
    }
}

class CursorDispatch {
    private val consumed = ArrayDeque<Pair<String, Long>>()
    fun claim(owner: String, requestId: Long): Boolean {
        val token = owner to requestId
        if (owner.isBlank() || token in consumed) return false
        if (consumed.size == 48) consumed.removeFirst()
        consumed.addLast(token)
        return true
    }
}
