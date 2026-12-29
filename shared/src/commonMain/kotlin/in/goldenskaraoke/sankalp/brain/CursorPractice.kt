package `in`.goldenskaraoke.sankalp.brain

/** One local lesson with two sample search fields. The only effects are edits to this model. */
class CursorPractice(val owner: String) {
    enum class Target { Center, Library, Notes, FirstResult, SecondResult }
    enum class Mark { Pointer, Box, Circle, Trail }
    data class Lesson(
        val target: Target? = null,
        val choosing: Boolean = false,
        val field: Target? = null,
        val draft: String = "",
        val page: Int = 0,
        val opened: String? = null,
        val paused: Boolean = false,
        val feedback: String = "Try “Show the cursor” to begin.",
        val mark: Mark = Mark.Pointer,
        val white: Boolean = false,
        val effects: Int = 0
    ) {
        val results get() = if (draft.contains("respiration", true))
            listOf("How plants use sugar", "Oxygen and energy", "Cellular respiration", "Compare day and night")
            else listOf("Sunlight and leaves", "How plants make food", "Chlorophyll", "A leaf diagram")
        val visible get() = results.drop(page * 2).take(2)
        val next get() = when {
            paused -> "Resume"
            choosing -> "The second one"
            target == null && draft.isEmpty() -> "Show the cursor"
            target == Target.Center -> "Point to Search"
            target == Target.Notes && field == null -> "No, the one above"
            target == Target.Library && field == null -> "Tap it"
            field != null && draft.isEmpty() -> "Type photosynthesis"
            draft == "photosynthesis" -> "Replace it with plant respiration"
            target == Target.SecondResult -> "Open that result"
            opened != null -> "Start over"
            draft.isNotEmpty() && page == 0 -> "Scroll down a little"
            else -> "Show me the second result"
        }
    }

    var state = Lesson()
        private set
    private var expires = 0L
    private var lastId = 0L
    private var previous: String? = null
    private var redo: String? = null
    private var closed = false

    fun close() {
        closed = true
        state = Lesson(feedback = "Stopped.", paused = true)
        previous = null
        redo = null
    }

    fun expire(now: Long): Boolean {
        if (closed || expires == 0L || now < expires) return false
        expires = 0L
        state = state.copy(target = null, choosing = false, field = null, feedback = "Point again to continue.")
        return true
    }

    fun step(account: String, id: Long, raw: String, now: Long): Lesson {
        if (account != owner || account.isBlank()) close()
        if (closed || id <= lastId) return state
        lastId = id
        expire(now)
        val text = WakeWordMatcher.commandPayload(raw).replace('’', '\'')
        val move = CursorControls.parse(text, inSession = true) as? CursorCommand.Move
        val q = text.lowercase().trimEnd('.', '?', '!', '।')
        val s = state
        fun hint(message: String) = s.copy(feedback = message)
        fun point(target: Target, name: String) =
            s.copy(choosing = false, target = target, field = null, mark = Mark.Pointer, feedback = name)
        fun edit(value: String, save: Boolean = true): Lesson {
            if (s.field == null || s.field != s.target) return hint("Point to a search box and say “Tap it” first.")
            if (value.length > 180 || CommandSafety.isSensitiveLabel(value) || CommandSafety.redactOtp(value).second ||
                CommandSafety.blocksCommand(value) || value.any { it.isISOControl() && it != '\n' })
                return hint("Use a short sample without private details.")
            if (save) { previous = s.draft; redo = null }
            return s.copy(draft = value, page = 0, opened = null, effects = s.effects + 1,
                feedback = "Sample draft updated. Nothing was sent.")
        }
        fun result(index: Int) = point(if (index == 0) Target.FirstResult else Target.SecondResult,
            "Pointing to “${s.visible[index]}”.")
        // The sample screen has no clipboard, live app, search provider, or submission handler.
        state = when {
            BasicActions90kEngine.isEmergencyStop(text) -> { close(); state }
            q == "start over" -> { previous = null; redo = null; Lesson() }
            q in setOf("wait", "pause", "i'll take over", "i will take over", "cancel") ->
                s.copy(target = null, choosing = false, field = null, paused = true, feedback = "Paused. Your draft is here.")
            q == "resume" -> s.copy(paused = false, feedback = "Ready. Point to a control.")
            s.paused -> hint("Say “Resume” when you’re ready.")
            q in setOf("hide the cursor", "hide cursor", "clear everything") ->
                s.copy(target = null, choosing = false, field = null, feedback = "Cursor hidden.")
            q in setOf("show the cursor", "show cursor", "center", "centre") -> point(Target.Center, "Here’s the cursor.")
            q in setOf("point to search", "show me where to search for photosynthesis", "where is search") ->
                s.copy(target = null, choosing = true, field = null, feedback = "Which one? Say “first” or “second”.")
            move == CursorCommand.Move.Left && (s.choosing || s.target == Target.Notes) ->
                point(Target.Library, "Search in Library.")
            move == CursorCommand.Move.Right && (s.choosing || s.target == Target.Library) ->
                point(Target.Notes, "Search in Notes.")
            move == CursorCommand.Move.Left || move == CursorCommand.Move.Right ->
                s.copy(target = null, choosing = false, field = null,
                    feedback = "No other box there. Point to Search again.")
            s.choosing && q in setOf("2", "२", "২", "second", "the second one", "doosra wala dikhao",
                "দ্বিতীয়টা দেখাও", "రెండోది చూపించు") -> point(Target.Notes, "Search in Notes.")
            (s.choosing && q in setOf("1", "१", "১", "first", "the first one")) ||
                (s.target == Target.Notes && q in setOf("no, the one above", "no the one above", "the one above",
                    "above", "ऊपर वाले पर जाओ", "choose the first instead")) -> point(Target.Library, "Search in Library.")
            q == "what does this do" -> hint(when (s.target) {
                Target.Library, Target.Notes -> "This search box lets you draft a topic. It won’t send anything."
                Target.FirstResult, Target.SecondResult -> "Opens a sample lesson on this phone."
                else -> "Choose a numbered item first."
            })
            q in setOf("tap it", "tap that", "यहाँ टैप करो", "এখানে চাপ দাও") &&
                (s.target == Target.Library || s.target == Target.Notes) -> s.copy(
                    field = s.target, effects = s.effects + 1, feedback = "Sample box selected. Try “Type photosynthesis”.")
            q.startsWith("type ") -> edit(text.substringAfter(' '))
            q.startsWith("append ") -> edit((s.draft + " " + text.substringAfter(' ')).trim())
            q.startsWith("replace it with ") -> edit(text.drop("replace it with ".length))
            q in setOf("undo", "undo my last edit") && previous != null && s.field != null ->
                edit(previous.orEmpty(), false).also { redo = s.draft; previous = null }
            q == "redo" && redo != null && s.field != null ->
                edit(redo.orEmpty(), false).also { previous = s.draft; redo = null }
            q in setOf("scroll down a little", "scroll down", "scroll up", "search") -> {
                val page = if (q.startsWith("scroll down")) 1 else 0
                s.copy(page = page, target = null, choosing = false, field = null, opened = null,
                    effects = s.effects + if (page != s.page) 1 else 0,
                    feedback = "Showing sample results ${page * 2 + 1} and ${page * 2 + 2}.")
            }
            q == "show me the second result" -> result(1)
            q == "show me the first result" -> result(0)
            q == "open that result" && s.target in setOf(Target.FirstResult, Target.SecondResult) -> {
                val title = s.visible[if (s.target == Target.FirstResult) 0 else 1]
                s.copy(target = null, opened = title, effects = s.effects + 1, feedback = "Opened “$title” here.")
            }
            q == "use a white background" -> s.copy(white = true, feedback = "White background.")
            s.target != null && q in setOf("circle it", "box it", "show where to swipe", "clear that note") ->
                s.copy(mark = when (q) {
                    "circle it" -> Mark.Circle
                    "box it" -> Mark.Box
                    "show where to swipe" -> Mark.Trail
                    else -> Mark.Pointer
                }, feedback = "Hint updated.")
            q in setOf("read the options", "what can i say here", "show me what i can say here") ->
                hint("Point to Search, choose a number, or scroll down.")
            else -> hint("Try one step at a time. This lesson only changes sample items.")
        }
        expires = if (state.target != null || state.choosing) now + 15_000 else 0L
        return state
    }
}

/** Only an attached, foreground lesson can consume a fully verified utterance.
 * Handlers run synchronously on the UI thread. There is no queue for a future screen. */
object PracticeHost {
    private class Attachment(val owner: String, val submit: (String) -> Unit)
    private val current = kotlinx.coroutines.flow.MutableStateFlow<Attachment?>(null)
    private val continuation = kotlinx.coroutines.flow.MutableStateFlow<Attachment?>(null)
    fun waiting(owner: String) = active(owner) && current.value === continuation.value
    internal fun offerFollowUp(owner: String, allow: Boolean) {
        continuation.value = current.value?.takeIf { allow && it.owner == owner }
    }
    fun active(owner: String) = owner.isNotBlank() && current.value?.owner == owner
    internal fun attach(owner: String, submit: (String) -> Unit): () -> Unit {
        val screen = Attachment(owner, submit)
        CursorControls.invalidate()
        current.value = screen
        return {
            continuation.compareAndSet(screen, null)
            if (current.compareAndSet(screen, null)) CursorControls.invalidate()
        }
    }
    fun deliver(owner: String, transcript: String): Boolean {
        val screen = current.value ?: return false
        if (owner.isBlank() || screen.owner != owner) return false
        screen.submit(transcript)
        return true
    }
}
