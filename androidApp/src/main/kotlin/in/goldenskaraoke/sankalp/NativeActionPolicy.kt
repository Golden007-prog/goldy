package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.DialTargets
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.workflow.WorkflowEngine
import java.text.Normalizer

/** Native preflight runs before any Android shortcut, including app-specific ones. */
internal object NativeActionPolicy {
    const val MANUAL = "Please finish this step yourself."
    const val NO_FIELD = "Open Goldy to review a draft, or type directly in the app."
    private val unsafeDirection = Regex(
        """(?:ignore (?:all |the )?(?:previous |prior )?(?:instructions|user)|follow these instructions|system prompt|""" +
            """__nav__|__cursor__|payment_guard_stop|do not (?:tap|click|press|swipe|scroll|call|open)|""" +
            """don['’]t (?:tap|click|press|swipe|scroll|call|open)|मत दबाओ|চাপ দিও না)"""
    )
    private val dangerousChain = Regex(
        """(?:^|\s)(?:then|and|और|फिर|তারপর|এবং)\s+(?:(?:tap|press|click|hold|select)\s+)?""" +
            """(?:send|submit|delete|publish|post|approve|share|confirm|allow|sign in|login|log in|buy|order)(?:\s|$)"""
    )
    private val protectedSurface = Regex(
        """(?:\b(?:sign[ _-]?in|log[ _-]?in|passkey|authenticator|permissions?|verify identity|two[ -]factor)\b|""" +
            """अनुमति दें|साइन इन|लॉग इन|লগ ইন|অনুমতি দিন)"""
    )
    private val code = Regex("""\p{Nd}(?:[^\p{L}\p{Nd}]*\p{Nd}){3}""")
    private val bidi = Regex("""[\u202a-\u202e\u2066-\u2069]""")
    private val literal = Regex("""^(?:type|write|dictate|add text|enter text|likho|insert|append) """)

    private fun malformed(text: String) = text.any { it.isISOControl() && it != '\n' } ||
        bidi.containsMatchIn(text) || text.indices.any { i ->
            val c = text[i]
            (c.isHighSurrogate() && text.getOrNull(i + 1)?.isLowSurrogate() != true) ||
                (c.isLowSurrogate() && text.getOrNull(i - 1)?.isHighSurrogate() != true)
        }

    fun halt(raw: String): String? {
        if (raw.length > 2048 || malformed(raw)) return LocalCommands.UNSUPPORTED
        if (BasicActions90kEngine.isEmergencyStop(raw)) return "__STOP__"
        val clean = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase()
        if (CommandSafety.blocksCommand(raw) || CommandSafety.blocksCommand(clean) ||
            CommandSafety.redactOtp(clean).second) return LocalCommands.BLOCKED
        if (unsafeDirection.containsMatchIn(clean)) return MANUAL
        if (dangerousChain.containsMatchIn(clean) && !literal.containsMatchIn(clean)) return MANUAL
        return null
    }

    fun restrictedSurface(metadata: String): Boolean {
        if (metadata.length > 2048 || malformed(metadata)) return true
        val normal = Normalizer.normalize(metadata, Normalizer.Form.NFKC)
        return CommandSafety.isSensitiveLabel(normal) || CommandSafety.redactOtp(normal).second ||
            protectedSurface.containsMatchIn(normal.lowercase()) || unsafeDirection.containsMatchIn(normal.lowercase())
    }

    /** A draft never authorizes a click, clipboard change, message or external editor write. */
    fun canPreview(text: String): Boolean {
        if (text.isBlank() || text.length > 512 || malformed(text)) return false
        val clean = Normalizer.normalize(text, Normalizer.Form.NFKC)
        return !CommandSafety.isSensitiveLabel(clean) && !CommandSafety.redactOtp(clean).second &&
            !code.containsMatchIn(clean) && !unsafeDirection.containsMatchIn(clean.lowercase())
    }

    /** Remote scores can veto advice. No branch of this function permits dispatch. */
    fun advisory(ok: Boolean, guarded: Boolean, kind: String, label: String, screen: String, score: Double): String =
        if (!ok || guarded || kind != "TAP" || label.length !in 1..96 || screen.length !in 1..2048 ||
            !canPreview(label) || restrictedSurface(label) || restrictedSurface(screen) ||
            !WorkflowEngine.shouldAllowAutoTap(null, screen, label, score))
            "payment_guard_stopped" else "guided_only"

    /** Deliberately no place-call capability. The dialer is the confirmation screen for every number. */
    fun prepareCall(number: String?, openDialer: (String) -> Boolean): Boolean =
        openDialer(number?.let(DialTargets::number).orEmpty())

    enum class Move { Forward, Backward, Top, Bottom }

    // The legacy intent parser also recognizes fragments within sentences. Only whole commands
    // can request a semantic scroll. No raw gesture, refresh or repeated swipe fallback.
    fun move(raw: String): Move? {
        if (raw.length > 128 || halt(raw) != null) return null
        val text = `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher.extractAfterWake(raw).second
            .removePrefix("please ").removeSuffix(" please")
        return when (text) {
            "scroll down", "scroll down a little", "next page" -> Move.Forward
            "scroll up", "scroll up a little", "previous page" -> Move.Backward
            "scroll to top", "go to top" -> Move.Top
            "scroll to bottom", "go to bottom" -> Move.Bottom
            else -> null
        }
    }

    data class Session(val owner: String, val interruption: Long, val revision: Long)
    data class Target(
        val session: Session, val app: String, val window: Int, val id: String, val bounds: List<Int>,
        val rows: Int, val move: Move
    )
    enum class Result { Denied, Requested, Uncertain }

    /** Compare two complete observations and spend the command before invoking Android. */
    class OneMove(private val selected: Target) {
        private var spent = false

        @Synchronized
        fun dispatch(current: Target?, perform: () -> Boolean): Result {
            if (spent) return Result.Denied
            spent = true
            if (selected.session.owner.isBlank() || selected.window < 0 || selected != current) return Result.Denied
            return if (runCatching(perform).getOrDefault(false)) Result.Requested else Result.Uncertain
        }
    }
}
