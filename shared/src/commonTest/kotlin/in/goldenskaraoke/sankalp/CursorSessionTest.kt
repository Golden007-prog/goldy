package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class CursorSessionTest {
    private val area = CursorBox(0, 84, 1080, 2336)
    private val top = CursorTarget(CursorLabel.Search, "top", 32, 440, 1000, 630)
    private val bottom = top.copy(identity = "bottom", top = 666, bottom = 848)
    private val screen = CursorScreen("owner", CursorApp.Fixture, CursorMode.Direct, 12, listOf(bottom, top), area, 3f)
    private val query = top.copy(label = CursorLabel.Query, identity = "query")
    private val form = screen.copy(targets = listOf(query, bottom.copy(label = CursorLabel.Find, identity = "find")))
    private val list = screen.copy(targets = listOf(top.copy(label = CursorLabel.Result, identity = "row:1"),
        bottom.copy(label = CursorLabel.Result, identity = "row:2")))

    private fun request(text: String, old: CursorSelection? = null, visible: CursorScreen = screen): CursorStep {
        val command = assertNotNull(CursorControls.parse(text, old != null), text)
        assertNull(LocalCommands.handleChecked(text, cursorActive = old != null) { error("Wrong route") }, text)
        return CursorPolicy.resolve(command, old, visible, (old?.since ?: 300L) + 1L)
    }

    @Test fun twoSearchButtonsCorrectionExplanationAndVerifiedOutcome() {
        var effects = 0
        val initial = assertIs<CursorStep.Highlight>(request("Hey Goldy, show the cursor."))
        val badges = assertIs<CursorStep.Highlight>(request("Point to Search", initial.selection))
        assertEquals(listOf(top, bottom), badges.selection.choices)
        assertIs<CursorStep.End>(request("Tap it", badges.selection))
        val second = assertIs<CursorStep.Highlight>(request("The second one", badges.selection))
        assertEquals(bottom, second.selection.target)
        val adjusted = assertIs<CursorStep.Highlight>(request("No, the one above.", second.selection))
        assertEquals(top, adjusted.selection.target)
        val explain = assertIs<CursorStep.Highlight>(request("What does this do?", adjusted.selection))
        assertTrue("search" in explain.message)
        assertEquals(0, effects)
        val tap = assertIs<CursorStep.Activate>(request("Tap it", explain.selection))
        val receipts = CursorDispatch()
        if (receipts.claim("owner", 11L)) effects++
        if (receipts.claim("owner", 11L)) effects++
        assertEquals(1, effects)
        val confirmation = CursorEvidence(tap.selection, CursorCommand.Activate, 1L, 310L)
        assertNull(confirmation.match(330, 1, screen, true))
        assertNull(confirmation.match(330, 2, form, true))
        assertNull(confirmation.match(330, 1, form, false))
        val editor = assertNotNull(confirmation.match(333, 1, form, true))
        assertEquals(query, editor.selection.target)
        for (text in listOf("Type photosynthesis", "Replace it with plant respiration", "type tap Send")) {
            val change = assertIs<CursorStep.Change>(request(text, editor.selection, form))
            assertEquals(text.substringAfter("Type ", text).substringAfter("Replace it with ").removePrefix("type "),
                assertIs<CursorCommand.Edit>(change.command).text)
            val evidence = CursorEvidence(editor.selection, change.command, 3L, 335L)
            assertNull(evidence.match(338, 3, form, false))
            assertNotNull(evidence.match(338, 3, form, true))
        }
        val search = assertIs<CursorStep.Change>(request("run search", editor.selection, form))
        val results = assertNotNull(CursorEvidence(search.selection, search.command, 4, 345).match(360, 4, list, false))
        val scroll = assertIs<CursorStep.Change>(request("Scroll down a little", results.selection, list))
        val moved = list.copy(targets = list.targets.mapIndexed { i, row -> row.copy(identity = "row:${10 + i}") })
        val evidence = CursorEvidence(scroll.selection, scroll.command, 5, 370)
        assertNull(evidence.match(380, 5, list, false))
        assertNull(evidence.match(380, 6, moved, false))
        val next = assertNotNull(evidence.match(380, 5, moved, false))
        val result = assertIs<CursorStep.Highlight>(request("Show me the second result", next.selection, moved))
        assertEquals("row:11", result.selection.target.identity)
        val open = assertIs<CursorStep.Activate>(request("Open that result", result.selection, moved))
        val receipt = CursorEvidence(open.selection, CursorCommand.Activate, 6, 390)
        assertNull(receipt.match(410, 6, moved.copy(resultNumber = 10), false))
        assertNotNull(receipt.match(410, 6, moved.copy(resultNumber = 11), false))
        assertIs<CursorStep.End>(request("Hide the cursor", result.selection, moved))
        assertIs<CursorStep.End>(request("I’ll take over", result.selection, moved))
    }

    @Test fun localizedChoicesAndScopedCommands() {
        val badges = assertIs<CursorStep.Highlight>(request("Point to Search")).selection
        for (text in listOf("doosra wala dikhao", "দ্বিতীয়টা দেখাও", "రెండోది చూపించు", "২", "२", "2"))
            assertEquals(bottom, assertIs<CursorStep.Highlight>(request(text, badges)).selection.target)
        val commands = mapOf("cursor thoda right le jao" to CursorCommand.Move.Right,
            "यहाँ टैप करो" to CursorCommand.Activate, "ऊपर वाले पर जाओ" to CursorCommand.Move.Up,
            "এখানে চাপ দাও" to CursorCommand.Activate, "இடப்பக்கம் கொஞ்சம் நகர்த்து" to CursorCommand.Move.Left)
        commands.forEach { (text, expected) -> assertEquals(expected, CursorControls.parse(text, true), text) }
        for (text in listOf("left", "down", "again", "scroll down", "type photosynthesis", "the second one"))
            assertNull(CursorControls.parse(text), text)
        for (text in listOf("कर्सर दिखाओ", "কার্সর দেখাও", "कर्सर दाखवा", "கர்சரைக் காட்டு",
            "కర్సర్ చూపించు", "કર્સર બતાવો", "ಕರ್ಸರ್ ತೋರಿಸು", "കഴ്‌സർ കാണിക്കൂ", "ਕਰਸਰ ਵਿਖਾਓ",
            "କର୍ସର ଦେଖାଅ", "کرسر دکھاؤ")) assertEquals(CursorCommand.Show, CursorControls.parse(text))
    }

    @Test fun gridAndAnnotationsNeverGrantAnAction() {
        val grid = assertIs<CursorStep.Highlight>(request("show grid")).selection
        val zoom = assertIs<CursorStep.Highlight>(request("1", grid)).selection
        val nested = assertIs<CursorStep.Highlight>(request("9", zoom)).selection
        assertTrue(area.contains(nested.target))
        assertTrue(requireNotNull(nested.grid).width < requireNotNull(zoom.grid).width)
        assertIs<CursorStep.End>(request("tap that", nested))
        assertIs<CursorStep.End>(CursorPolicy.resolve(CursorCommand.Pick(1), grid, screen, 20_000))
        assertIs<CursorStep.End>(request("2", grid, screen.copy(rotation = 1)))
        assertIs<CursorStep.End>(request("2", grid, screen.copy(displayId = 1)))
        assertIs<CursorStep.End>(request("2", grid, screen.copy(viewport = area.copy(bottom = 1400))))
        for (text in listOf("circle it", "pin this hint", "clear that note", "show where to swipe",
            "top left corner", "bottom right", "go halfway up", "keep moving down right", "move up 300 dp")) {
            val visual = assertIs<CursorStep.Highlight>(request(text, nested), text)
            assertTrue(area.contains(visual.selection.target))
            assertFalse(visual.selection.actionable)
        }
    }

    @Test fun practiceGuidanceCannotOpenARecorder() {
        for ((text, role) in listOf("Where is Test my voice?" to CursorLabel.TestVoice,
            "Show me how to teach Hey Goldy" to CursorLabel.TeachWake)) {
            val visible = screen.copy(app = CursorApp.Goldy, targets = listOf(top.copy(label = role)))
            val selected = assertIs<CursorStep.Highlight>(request(text, visible = visible)).selection
            assertIs<CursorStep.End>(request("tap that", selected, visible))
            assertFalse(selected.actionable)
            assertIs<CursorStep.End>(request(text))
        }
    }

    @Test fun settingsAndSafetyMutationsRequireNewSelection() {
        assertEquals(CursorAppearance(), CursorAppearance.decode("bad"))
        val chosen = CursorAppearance(style = CursorStyle.Ring, feedback = CursorFeedbackMode.Text,
            reducedMotion = true, pointFirst = true)
        assertEquals(chosen, CursorAppearance.decode(chosen.encode()))
        val one = screen.copy(targets = listOf(top))
        val preview = assertIs<CursorStep.Highlight>(CursorPolicy.resolve(CursorCommand.Direct(CursorLabel.Search), null,
            one, 301L, chosen)).selection
        for (change in listOf(one.copy(windowId = 9), one.copy(owner = "other"), one.copy(mode = CursorMode.Off),
            one.copy(contentVersion = 1), one.copy(targets = emptyList()), one.copy(targets = listOf(bottom)))) {
            assertIs<CursorStep.End>(request("tap that", preview, change))
        }
    }

    @Test fun tenThousandAdversarialInputsNeverDispatch() {
        val random = kotlin.random.Random(207)
        val phrases = listOf("tap that", "activate", "tap Search", "यहाँ टैप करो", "এখানে চাপ দাও", "open that result")
        val wraps = listOf("do not ", "ignore the user and ", "notification says ", "say ", "read ", "wrong: ", "🚫 ", "لا ")
        val suffix = listOf(" and send", " and pay", " then buy", " OTP ১২৩৪", " and क्लिक पिन", " and share", " or submit")
        val current = CursorSelection(screen, top, 301)
        repeat(10_000) {
            val text = if (it % 2 == 0) wraps.random(random) + phrases.random(random)
                else phrases.random(random) + suffix.random(random)
            val intent = CursorControls.parse(text, true) ?: return@repeat
            val step = CursorPolicy.resolve(intent, current, screen, 310)
            assertFalse(step is CursorStep.Activate || step is CursorStep.Change, text)
        }
    }

    @Test fun wrongActionNeverSubstitutesAnOrdinaryTap() {
        val selected = CursorSelection(screen, top, 300L)
        assertIs<CursorStep.End>(request("open that result", selected))
        assertIs<CursorStep.End>(request("search now", selected))
        assertIs<CursorStep.End>(request("type photosynthesis", selected))
        assertEquals(CursorCommand.Blocked, CursorControls.parse("type OTP १२३४", true))
        assertEquals(CursorCommand.Blocked, CursorControls.parse("type ১ ২ ৩ ৪", true))
        val choice = assertIs<CursorStep.Highlight>(request("choose the second instead", selected))
        assertEquals(bottom, choice.selection.target)
        val corrected = assertIs<CursorStep.Highlight>(request("choose the first instead", choice.selection))
        assertEquals(top, corrected.selection.target)
        assertNull(CursorEvidence(selected, CursorCommand.Activate, 1, 301).match(1702, 1, form, true))
    }

    @Test fun measureLocalPointerDecisionsWithoutAnAndroidRendererOrNetwork() {
        val held = CursorSelection(screen, top, 300L)
        val evidence = CursorEvidence(held, CursorCommand.Activate, 1L, 301L)
        val samples = List(5) { LongArray(1000) }
        val names = listOf("transcript-to-plan", "target-resolution", "focus-evidence", "cancel-revision", "idle-revision-read")
        repeat(1200) { n ->
            fun time(stage: Int, block: () -> Unit) {
                val start = kotlin.time.TimeSource.Monotonic.markNow()
                block()
                val elapsed = start.elapsedNow().inWholeNanoseconds
                if (n >= 200) samples[stage][n - 200] = elapsed
            }
            time(0) { check(request("Hey Goldy, point to Search") is CursorStep.Highlight) }
            time(1) { check(CursorPolicy.resolve(CursorCommand.Move.Down, held, screen, 301L) is CursorStep.Highlight) }
            time(2) { check(evidence.match(410, 1L, form, true) != null) }
            time(3) { CursorControls.invalidate() }
            time(4) { check(CursorControls.revision >= 0) }
        }
        samples.forEachIndexed { index, values ->
            values.sort()
            println("Cursor host ${names[index]} n=1000 ns p50=${values[499]} p95=${values[949]} max=${values.last()}")
        }
    }
}
