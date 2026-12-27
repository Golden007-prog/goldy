package `in`.goldenskaraoke.sankalp.brain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The only apps and controls a cursor command can name. No free text from a screen or model. */
enum class CursorApp(val title: String, val packageId: String) {
    Goldy("Goldy", "in.goldenskaraoke.sankalp"),
    YouTube("YouTube", "com.google.android.youtube"),
    Maps("Google Maps", "com.google.android.apps.maps"),
    Fixture("Practice app", "com.goldy.cursorfixture")
}

enum class CursorLabel(val title: String, vararg aliases: String) {
    Search("Search", "search bar", "ask goldy", "खोजें", "खोज", "सर्च", "সার্চ", "খুঁজুন"),
    Home("Home", "होम", "হোম"),
    Goals("Goals", "लक्ष्य", "গোলস"),
    Voice("Voice", "voice settings", "वॉइस", "ভয়েস"),
    Language("Language", "languages", "choose language", "भाषा", "ভাষা"),
    HandsFree("Hands-free", "hands free"),
    MyVoice("My voice", "voice setup"),
    Tools("Tools"), Shortcuts("Shortcuts"), Voices("Voices"),
    Coach("Coach", "goal coach"), Routines("Routines"),
    Theme("Theme", "change theme", "थीम", "থিম"),
    Explore("Explore", "एक्सप्लोर", "এক্সপ্লোর"),
    Library("Library", "लाइब्रेरी", "লাইব্রেরি"),
    Saved("Saved"),
    Subscriptions("Subscriptions"),
    Alerts("Important alerts"), Streaks("Snapchat streaks", "streak card"), Apps("App shortcuts"),
    GoalSetup("Set up a goal with AI", "goal setup"),
    TestVoice("Test my voice"), TeachWake("Set up wake phrase", "teach hey goldy"),
    Cursor("Cursor"), Query("Search field"), Find("Find"), Result("Result"), Pointer("Pointer");

    private val terms = aliases.toSet() + title.lowercase()
    companion object {
        fun named(text: String): CursorLabel? = entries.singleOrNull { text.trim().lowercase() in it.terms }
    }
}

enum class CursorMode { Off, Guide, Direct }

/** A single account-scoped preference. Disabling clears all app grants. Malformed data grants none. */
data class CursorOptions(
    val goldy: CursorMode = CursorMode.Off,
    val youtube: CursorMode = CursorMode.Off,
    val maps: CursorMode = CursorMode.Off,
    val fixture: CursorMode = CursorMode.Off
) {
    val enabled get() = goldy != CursorMode.Off

    fun mode(app: CursorApp) = if (!enabled) CursorMode.Off else when (app) {
        CursorApp.Goldy -> goldy
        CursorApp.YouTube -> youtube
        CursorApp.Maps -> maps
        CursorApp.Fixture -> fixture
    }

    fun with(app: CursorApp, mode: CursorMode) = when (app) {
        CursorApp.Goldy -> if (mode == CursorMode.Off) CursorOptions() else copy(goldy = mode)
        CursorApp.YouTube -> if (enabled) copy(youtube = mode) else this
        CursorApp.Maps -> if (enabled) copy(maps = mode) else this
        CursorApp.Fixture -> if (enabled) copy(fixture = mode) else this
    }

    fun encode() = if (!enabled) "" else "${goldy.name},${youtube.name},${maps.name},${fixture.name}"

    companion object {
        const val PREFIX = "goldy_cursor_v1:"
        fun key(owner: String) = PREFIX + owner
        fun decode(value: String): CursorOptions {
            if (value.length !in 1..32) return CursorOptions()
            val parts = value.split(',').map { name ->
                CursorMode.entries.singleOrNull { it.name == name } ?: return CursorOptions()
            }
            if (parts.size != 4 || parts[0] == CursorMode.Off) return CursorOptions()
            return CursorOptions(parts[0], parts[1], parts[2], parts[3])
        }
    }
}

sealed interface CursorCommand {
    data class Point(val label: CursorLabel) : CursorCommand
    data class Direct(val label: CursorLabel) : CursorCommand
    enum class Move : CursorCommand { Left, Right, Up, Down }
    data object Activate : CursorCommand
    data object OpenResult : CursorCommand
    data object Show : CursorCommand
    data object Hide : CursorCommand
    data object Yield : CursorCommand
    data object Grid : CursorCommand
    data object Explain : CursorCommand
    data object Options : CursorCommand
    data object Unsupported : CursorCommand
    data object Blocked : CursorCommand
    data object Freeze : CursorCommand
    data object Slower : CursorCommand
    data object FontHelp : CursorCommand
    data class Motion(val x: Int, val y: Int, val dp: Int, val continuous: Boolean = false) : CursorCommand
    data class Position(val x: Int, val y: Int) : CursorCommand
    data class Pick(val ordinal: Int, val role: CursorLabel? = null) : CursorCommand
    data class Cycle(val delta: Int) : CursorCommand
    data class Annotate(val mark: CursorMark) : CursorCommand
    data class Edit(val text: String, val replace: Boolean) : CursorCommand
    data class Scroll(val forward: Boolean) : CursorCommand
    data object Undo : CursorCommand
    data object Redo : CursorCommand
    data object SearchNow : CursorCommand
}

enum class CursorMark { None, Circle, Box, Arrow, Swipe, Note, White }

/** A command captured for one selection cannot act on a later one, even in the same window. */
object CursorControls {
    const val FEEDBACK = "__CURSOR__:"
    private val generation = MutableStateFlow(0L)
    val revision get() = generation.value
    fun invalidate() = generation.update { it + 1L }

    private val point = Regex("""(?:point (?:to|at)|show me where|where is|highlight|cursor (?:to|on)|पॉइंट टू|दिखाओ|দেখাও) (?:the )?(.+)""")
    private val tap = Regex("""(?:tap|click|press|select|hit) (?:on )?(?:the )?(.+)""")
    private val move = Regex("""(?:(?:move|go) )?(?:a little |slightly |one |cursor )?(left|right|up|down)""")
    private val motion = Regex("""(?:(move|keep moving|cursor|fine tune) )?(?:a (little|lot) )?(?:(\d{1,3}) (?:points |pixels |dp )?)?(up left|up right|down left|down right|left|right|up|down)(?: (\d{1,3}) ?(?:points|pixels|dp)?)?""")
    private val reserved = Regex("""^(?:point (?:to|at)|cursor|tap that|click that|i'll take over|पॉइंट टू|दिखाओ|দেখাও)\b""")
    private val deictic = Regex("""(?:that|this|it|there|that one|this one|selected|selected item|selection)""")
    private val choose = Regex("""(?:(?:choose|show me|select|pick|number|option|cell|grid) )?(?:the )?(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|last|[1-9])(?: (one|button|result|visible result|visible item|item))?(?: instead)?""")
    private val ordinals = listOf("first","second","third","fourth","fifth","sixth","seventh","eighth","ninth")
    private val polite = Regex("""^(?:(?:can|could|would|will) you )?(?:please |kindly |just )?""")
    private val literal = Regex("""(?:type|insert|append|replace it with) (.+)""", RegexOption.IGNORE_CASE)
    private val directions = mapOf(
        "left" to (-1 to 0), "right" to (1 to 0), "up" to (0 to -1), "down" to (0 to 1),
        "up left" to (-1 to -1), "up right" to (1 to -1), "down left" to (-1 to 1), "down right" to (1 to 1)
    )

    fun recognizes(text: String) = parse(text) != null

    /** Only the entire visual instruction can have this meaning. A code,
     * quoted phrase, second step or inactive session never qualifies. */
    fun exactPinHint(text: String, active: Boolean) = active && text.length <= 2048 &&
        WakeWordMatcher.commandPayload(text).equals("pin this hint", ignoreCase = true) &&
        parse(text, true) == CursorCommand.Annotate(CursorMark.Note)

    fun parse(text: String, inSession: Boolean = false): CursorCommand? {
        if (text.length > 2048) return null
        val raw = WakeWordMatcher.commandPayload(text)
        val q = raw.lowercase().replace('’', '\'').replaceFirst(polite, "").removeSuffix(" please")
        if (q.isBlank()) return null
        when (q) {
            "show cursor", "show the cursor", "show my cursor", "show the pointer", "show pointer",
            "cursor dikhao", "कर्सर दिखाओ", "কার্সর দেখাও", "कर्सर दाखवा", "கர்சரைக் காட்டு",
            "కర్సర్ చూపించు", "કર્સર બતાવો", "ಕರ್ಸರ್ ತೋರಿಸು", "കഴ്‌സർ കാണിക്കൂ", "ਕਰਸਰ ਵਿਖਾਓ",
            "କର୍ସର ଦେଖାଅ", "کرسر دکھاؤ" -> return CursorCommand.Show
            "hide cursor", "hide the cursor", "hide the pointer", "dismiss cursor" -> return CursorCommand.Hide
            "i'll take over", "ill take over", "i will take over", "let me take over", "take over",
            "cancel cursor", "मैं कर लूंगा", "मैं कर लूँगी", "আমি করব" -> return CursorCommand.Yield
            "tap here", "इसे टैप करो", "इसे दबाओ", "यहाँ टैप करो", "এটা চাপো", "এখানে চাপ দাও" -> return CursorCommand.Activate
            "show me how to teach hey goldy", "how do i teach hey goldy", "show me how to teach “hey goldy”" ->
                return CursorCommand.Point(CursorLabel.TeachWake)
            "where do i make the letters bigger", "how can i make text larger" -> return CursorCommand.FontHelp
            "show grid", "show the grid", "show a grid" -> return CursorCommand.Grid
            "cursor thoda right le jao", "cursor thoda right" -> return CursorCommand.Move.Right
            "cursor thoda left le jao" -> return CursorCommand.Move.Left
        }
        if (q.startsWith("show me where to search for ")) return if (CommandSafety.isSensitiveLabel(q) ||
            CommandSafety.blocksCommand(q) || " and " in q) CursorCommand.Blocked else CursorCommand.Point(CursorLabel.Search)
        if (inSession) contextual(q, raw)?.let { return it }
        val pointing = point.matchEntire(q)?.groupValues?.get(1)
        val tapping = tap.matchEntire(q)?.groupValues?.get(1)
        if (pointing == null && tapping == null && !reserved.containsMatchIn(q)) return null
        if (pointing != null && q.startsWith("where is ") && CursorLabel.named(pointing) == null) return null
        if (CommandSafety.isSensitiveLabel(q) || CommandSafety.blocksCommand(q)) return CursorCommand.Blocked
        if (pointing != null) return CursorLabel.named(pointing)?.let(CursorCommand::Point) ?: CursorCommand.Unsupported
        if (tapping != null) {
            if (deictic.matches(tapping)) return CursorCommand.Activate
            CursorLabel.named(tapping)?.let { return CursorCommand.Direct(it) }
            if (inSession || tapping.substringBefore(' ') in setOf("this", "that", "it", "there", "selected")) return CursorCommand.Unsupported
        }
        return if (reserved.containsMatchIn(q)) CursorCommand.Unsupported else null
    }

    private fun contextual(q: String, raw: String): CursorCommand? {
        literal.matchEntire(raw)?.let {
            val content = it.groupValues[1]
            if (content.length > 180 || content.any { c -> c.isISOControl() } || CommandSafety.isSensitiveLabel(content) ||
                CommandSafety.redactOtp(content).second || CommandSafety.blocksCommand(q)) return CursorCommand.Blocked
            return CursorCommand.Edit(content, q.startsWith("replace it with "))
        }
        when (q) {
            "undo", "undo my last edit" -> return CursorCommand.Undo
            "redo", "redo my last edit" -> return CursorCommand.Redo
            "wait", "cancel", "clear everything", "cancel task", "pause cursor" -> return CursorCommand.Yield
            "what does this do", "what does that do", "explain this control", "repeat more slowly",
            "explain in my language", "what changed" -> return CursorCommand.Explain
            "show me what i can say here", "what can i say here", "read the options" -> return CursorCommand.Options
            "थोड़ा बाएं", "थोड़ा बाएँ", "thoda left", "একটু বামে", "இடப்பக்கம் கொஞ்சம் நகர்த்து" -> return CursorCommand.Move.Left
            "थोड़ा दाएं", "थोड़ा दाएँ", "thoda right", "একটু ডানে" -> return CursorCommand.Move.Right
            "थोड़ा ऊपर", "একটু উপরে", "ऊपर वाले पर जाओ", "no, the one above", "no the one above", "the one above", "above" -> return CursorCommand.Move.Up
            "थोड़ा नीचे", "একটু নিচে", "no, the one below", "no the one below", "the one below", "below" -> return CursorCommand.Move.Down
            "the next button", "next button", "next control", "the other one", "wrong one", "again" -> return CursorCommand.Cycle(1)
            "the previous button", "previous control" -> return CursorCommand.Cycle(-1)
            "that one" -> return CursorCommand.Explain
            "the last visible item" -> return CursorCommand.Pick(-1)
            "doosra wala dikhao", "दूसरा वाला दिखाओ", "দ্বিতীয়টা দেখাও", "రెండోది చూపించు" -> return CursorCommand.Pick(2)
            "center", "center cursor", "centre", "center the cursor", "start over" -> return CursorCommand.Position(1, 1)
            "top left", "top left corner" -> return CursorCommand.Position(0, 0)
            "top right", "top right corner" -> return CursorCommand.Position(2, 0)
            "bottom left", "bottom left corner" -> return CursorCommand.Position(0, 2)
            "park", "park cursor", "bottom right", "bottom right corner" -> return CursorCommand.Position(2, 2)
            "go halfway up", "halfway up" -> return CursorCommand.Motion(0, -1, -1)
            "freeze", "freeze cursor", "stop moving" -> return CursorCommand.Freeze
            "slow down", "move slowly" -> return CursorCommand.Slower
            "circle it" -> return CursorCommand.Annotate(CursorMark.Circle)
            "box it", "draw a box" -> return CursorCommand.Annotate(CursorMark.Box)
            "show an arrow", "point there" -> return CursorCommand.Annotate(CursorMark.Arrow)
            "show where to swipe" -> return CursorCommand.Annotate(CursorMark.Swipe)
            "pin this hint" -> return CursorCommand.Annotate(CursorMark.Note)
            "use a white background" -> return CursorCommand.Annotate(CursorMark.White)
            "clear that note", "clear the note", "clear marks" -> return CursorCommand.Annotate(CursorMark.None)
            "scroll down", "scroll down a little", "page down", "swipe up" -> return CursorCommand.Scroll(true)
            "scroll up", "scroll up a little", "page up", "swipe down" -> return CursorCommand.Scroll(false)
            "run search", "search now", "search", "run the search" -> return CursorCommand.SearchNow
            "open that result" -> return CursorCommand.OpenResult
            "enter", "yes", "continue", "double tap", "double tap it", "long press", "long press it",
            "refresh", "zoom in", "zoom out", "paste", "copy", "send", "submit" -> return CursorCommand.Unsupported
        }
        choose.matchEntire(q.map { it.digitToIntOrNull()?.digitToChar() ?: it }.joinToString(""))?.let {
            val key = it.groupValues[1]
            val index = if (key == "last") -1 else key.toIntOrNull() ?: (ordinals.indexOf(key) + 1)
            return CursorCommand.Pick(index, if (it.groupValues[2].endsWith("result")) CursorLabel.Result else null)
        }
        move.matchEntire(q)?.let { match ->
            return CursorCommand.Move.entries.single { it.name.lowercase() == match.groupValues[1] }
        }
        motion.matchEntire(q)?.let { m ->
            val delta = directions.getValue(m.groupValues[4])
            val amount = m.groupValues[3].toIntOrNull() ?: m.groupValues[5].toIntOrNull() ?:
                when { m.groupValues[1] == "fine tune" -> 4; m.groupValues[2] == "lot" -> 144; else -> 42 }
            if (amount !in 1..320) return CursorCommand.Unsupported
            return CursorCommand.Motion(delta.first, delta.second, amount, m.groupValues[1] == "keep moving")
        }
        return null
    }
}
