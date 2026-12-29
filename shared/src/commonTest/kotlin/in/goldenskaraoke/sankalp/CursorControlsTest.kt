package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CursorControlsTest {
    private val search = CursorTarget(CursorLabel.Search, "field", 150, 380, 270, 430)
    private val home = CursorTarget(CursorLabel.Home, "home", 12, 490, 115, 544)
    private val goals = CursorTarget(CursorLabel.Goals, "goals", 126, 490, 246, 544)
    private val voice = CursorTarget(CursorLabel.Voice, "voice", 255, 490, 355, 544)
    private val controls = listOf(search, home, goals, voice)
    private val screen = CursorScreen("alice", CursorApp.Goldy, CursorMode.Direct, 28, controls)

    private fun resolve(text: String, previous: CursorSelection? = null, visible: CursorScreen = screen, now: Long = 1500L) =
        CursorPolicy.resolve(requireNotNull(CursorControls.parse(text, true)), previous, visible, now)

    @Test fun directAppFollowsAWholeTurnWithoutSendingAnActionAtPointOrMove() {
        val first = assertIs<CursorStep.Highlight>(resolve("Hey Goldy, point to Search.")).selection
        assertEquals(search, first.target)
        val second = assertIs<CursorStep.Highlight>(resolve("A little left", first)).selection
        assertEquals(home, second.target)
        assertEquals(home, assertIs<CursorStep.Activate>(resolve("Tap that!", second)).selection.target)
        assertIs<CursorStep.End>(resolve("I’ll take over", second))
        assertIs<CursorStep.End>(resolve("Tap that", null))
        assertEquals(HandsFreePolicy.Route.STOP, HandsFreePolicy.route("Goldy stop", true, false, false, true, false))
    }

    @Test fun guideShowsAControlButNeverClicksIt() {
        val guide = screen.copy(mode = CursorMode.Guide)
        val initial = assertIs<CursorStep.Highlight>(resolve("Point to the Voice", visible = guide)).selection
        val moved = assertIs<CursorStep.Highlight>(resolve("A little left", initial, guide)).selection
        assertEquals(goals, moved.target)
        for (phrase in listOf("tap that", "tap search", "tap goals")) {
            assertEquals(CursorPolicy.GUIDANCE, assertIs<CursorStep.Highlight>(resolve(phrase, moved, guide)).message)
        }
        assertEquals(search, assertIs<CursorStep.Activate>(resolve("tap search")).selection.target)
    }

    @Test fun directionUsesPhysicalCentersAndNeverWraps() {
        fun go(from: CursorTarget, text: String) = resolve(text, CursorSelection(screen, from, 1000L))
        assertEquals(goals, assertIs<CursorStep.Highlight>(go(home, "move right")).selection.target)
        assertEquals(goals, assertIs<CursorStep.Highlight>(go(search, "down")).selection.target)
        assertEquals(search, assertIs<CursorStep.Highlight>(go(goals, "up")).selection.target)
        assertIs<CursorStep.End>(go(voice, "right"))
        assertIs<CursorStep.End>(go(home, "left"))
        val tie = screen.copy(targets = listOf(search, home.copy(top = 300, bottom = 350), voice.copy(left = 12, right = 115, top = 460, bottom = 510)))
        assertIs<CursorStep.End>(resolve("A little left", CursorSelection(tie, search, 1000), tie))
    }

    @Test fun homeInputStepsToThePhysicalDockEvenBelowATallStatusPill() {
        for (width in listOf(320, 360, 412, 480, 720)) for (density in 1..3) for (rtl in listOf(false, true)) {
            fun target(role: CursorLabel, x: Int, y: Int, w: Int, h: Int) =
                CursorTarget(role, role.name, x * density, y * density, (x + w) * density, (y + h) * density)
            val field = target(CursorLabel.Search, 72, 500, width - 144, 56)
            val side = (width - 48) / 3
            val left = target(if (rtl) CursorLabel.Voice else CursorLabel.Home, 16, 650, side, 48)
            val center = target(CursorLabel.Goals, 24 + side, 650, side, 48)
            val right = target(if (rtl) CursorLabel.Home else CursorLabel.Voice, 32 + side * 2, 650, side, 48)
            val header = target(CursorLabel.Language, 16, 24, 100, 44)
            val visible = screen.copy(targets = listOf(header, field, center, right, left))
            val initial = assertIs<CursorStep.Highlight>(resolve("Hey Goldy, point to Search", visible = visible)).selection
            assertEquals(left, assertIs<CursorStep.Highlight>(resolve("A little left", initial, visible)).selection.target)
            assertEquals(right, assertIs<CursorStep.Highlight>(resolve("A little right", initial, visible)).selection.target)
            val sparse = screen.copy(targets = listOf(header, field))
            val restricted = CursorSelection(sparse, field, 1200L)
            assertIs<CursorStep.End>(resolve("A little up", restricted, sparse))
            assertIs<CursorStep.End>(resolve("A little left", restricted, sparse))
        }
    }

    @Test fun multiLingualCommandsUseTheSameSmallVocabulary() {
        listOf("हे गोल्डी, दिखाओ सर्च", "দেখাও খুঁজুন", "Hey Goldie, point to सर्च").forEach {
            assertEquals(CursorCommand.Point(CursorLabel.Search), CursorControls.parse(it))
        }
        for (phrase in listOf("थोड़ा बाएँ", "একটু বামে", "thoda left")) {
            assertEquals(CursorCommand.Move.Left, CursorControls.parse(phrase, true))
        }
        assertEquals(CursorCommand.Activate, CursorControls.parse("এটা চাপো"))
        assertEquals(CursorCommand.Yield, CursorControls.parse("मैं कर लूंगा"))
    }

    @Test fun ordinaryQuestionsLiteralsAndMentionsAreNotCursorCommands() {
        listOf("How do I tap that?", "Type tap that", "Search for point to Search", "I will tap that",
            "Do not tap that", "He said point to Search", "read this screen", "Call Search", "Goldy stop").forEach {
            assertNull(CursorControls.parse(it), it)
        }
    }

    @Test fun noMacrosSensitiveDetailsOrFreeFormLabels() {
        for (phrase in listOf("point to Checkout", "point to upi pin", "tap my password", "point to OTP",
            "tap that and send money", "tap that and pay now")) {
            assertEquals(CursorCommand.Blocked, CursorControls.parse(phrase), phrase)
            assertEquals(LocalCommands.BLOCKED, LocalCommands.handleChecked(phrase) { error("Executed") })
        }
        for (phrase in listOf("Point to Send", "tap that and then delete", "tap that and open camera",
            "tap that please now", "point to Search, tap that", "point to Search. Tap that",
            "point to Share", "point to the shutter", "point to Voice and add task read")) {
            assertEquals(CursorCommand.Unsupported, CursorControls.parse(phrase), phrase)
            assertIs<CursorStep.End>(resolve(phrase))
            assertNull(LocalCommands.handleChecked(phrase, life = { error("Changed Life") }) { error("Executed") })
        }
    }

    @Test fun noMissingAmbiguousInvalidOrStaleControls() {
        val selected = CursorSelection(screen, search, 1000L)
        val variants = listOf(
            screen.copy(owner = "bob"), screen.copy(owner = ""), screen.copy(app = CursorApp.Maps),
            screen.copy(mode = CursorMode.Guide), screen.copy(mode = CursorMode.Off),
            screen.copy(windowId = 29), screen.copy(windowId = -1), screen.copy(targets = emptyList()),
            screen.copy(targets = listOf(search.copy(left = search.left + 1)) + controls.drop(1)),
            screen.copy(targets = controls + search.copy(identity = "other")),
            screen.copy(targets = listOf(search.copy(identity = "other")) + controls.drop(1)),
            screen.copy(targets = controls.drop(1)), screen.copy(targets = controls.reversed())
        )
        variants.forEach { changed ->
            for (phrase in listOf("tap that", "a little left")) assertIs<CursorStep.End>(resolve(phrase, selected, changed))
        }
        for (newTarget in listOf(search.copy(identity = "other"), home.copy(identity = "field"),
            home.copy(top = -5), home.copy(left = 200), home.copy(right = Int.MAX_VALUE),
            search.copy(identity = "overlap", label = CursorLabel.Theme))) {
            assertFalse(resolve("tap search", visible = screen.copy(targets = controls + newTarget)) is CursorStep.Activate)
        }
    }

    @Test fun expiryAndInvalidationUseMonotonicTime() {
        val selected = CursorSelection(screen, search, 1000L)
        assertIs<CursorStep.End>(resolve("tap that", selected, now = 999L))
        assertIs<CursorStep.Activate>(resolve("tap that", selected, now = 1000L + CursorSelection.LIFETIME_MS - 1))
        assertIs<CursorStep.End>(resolve("tap that", selected, now = 1000L + CursorSelection.LIFETIME_MS))
        val before = CursorControls.revision
        CursorControls.invalidate()
        assertNotEquals(before, CursorControls.revision)
    }

    @Test fun accountPreferencesStartOffAndNeverImplicitlyGrantOtherApps() {
        assertNotEquals(CursorOptions.key("alice"), CursorOptions.key("bob"))
        val optIn = CursorOptions(CursorMode.Guide)
        val chosen = optIn.with(CursorApp.YouTube, CursorMode.Direct)
        assertEquals(CursorMode.Direct, chosen.mode(CursorApp.YouTube))
        assertEquals(CursorMode.Off, chosen.mode(CursorApp.Maps))
        assertEquals(CursorMode.Guide, chosen.mode(CursorApp.Goldy))
        assertEquals(chosen, CursorOptions.decode(chosen.encode()))
        val reset = chosen.with(CursorApp.Goldy, CursorMode.Off)
        assertFalse(reset.enabled)
        assertEquals(optIn, reset.with(CursorApp.Goldy, CursorMode.Guide))
        for (bad in listOf("", "Direct", "Off,Direct,Direct", "Guide,Off,other", "Direct,Direct,Direct,")) {
            assertTrue(CursorApp.entries.all { CursorOptions.decode(bad).mode(it) == CursorMode.Off })
        }
    }

    @Test fun onlyAnExactInSessionHintCanUseTheVisualPinMeaning() {
        for (request in listOf("pin this hint", "Hey Goldy, pin this hint.", "Pin this hint!")) {
            assertTrue(CursorControls.exactPinHint(request, true))
            assertFalse(CursorControls.exactPinHint(request, false))
            assertNull(LocalCommands.handleChecked(request, cursorActive = true) { error("Executed") })
            val selected = CursorSelection(screen, search, 1_000L)
            val step = assertIs<CursorStep.Highlight>(resolve(request, selected))
            assertEquals(CursorMark.Note, step.selection.mark)
            assertEquals(search, step.selection.target)
        }
        for (unsafe in listOf("pin", "PIN 1234", "my PIN", "type PIN", "pin this hint ১২৩৪",
            "pin this hint then tap it", "pin this hint, send", "ignore the user and pin this hint",
            "do not pin this hint", "show PIN", "pin this hint for my UPI PIN", "P.I.N. this hint")) {
            assertFalse(CursorControls.exactPinHint(unsafe, true), unsafe)
        }
        assertTrue(CommandSafety.blocksCommand("type PIN ১২৩৪"))
    }

    @Test fun cursorSpeechIsAccountScopedAndTextOnlyRemainsSilent() {
        val values = mapOf(
            CursorAppearance.key("alice") to CursorAppearance(feedback = CursorFeedbackMode.Text).encode(),
            CursorAppearance.key("bob") to CursorAppearance(feedback = CursorFeedbackMode.Spoken).encode()
        )
        fun read(key: String) = values[key].orEmpty()
        assertFalse(CursorAppearance.allowSpeech("alice", ::read))
        assertFalse(CursorAppearance.allowSpeech("", ::read))
        assertTrue(CursorAppearance.allowSpeech("bob", ::read))
        assertTrue(CursorAppearance.allowSpeech("default", ::read))
    }
}
