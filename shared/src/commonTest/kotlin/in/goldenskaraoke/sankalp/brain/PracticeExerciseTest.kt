package `in`.goldenskaraoke.sankalp.brain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticeExerciseTest {
    private val terms = listOf("Observation", "Inference", "Missing detail")
    private val replacements = listOf("Reread the paragraph", "Close the book", "Skip that page")
    private val replies = listOf("Can we reread that part?", "I think the mood changed.")
    private val phrase = "I noticed a change in tone."

    private fun sample(tool: PracticeTool): List<PracticeRow> = when (tool) {
        PracticeTool.Sequence -> listOf(
            PracticeRow("Highlight a sentence", answer = 1, reason = "Open the passage first."),
            PracticeRow("Open the passage", reason = "Start with the original text."),
            PracticeRow("Discuss the highlighted sentence", answer = 0, reason = "Choose the sentence first.")
        )
        PracticeTool.Match, PracticeTool.Sort -> listOf(
            PracticeRow("She looks disappointed", terms, answer = 1, reason = "Her expression suggests this."),
            PracticeRow("She looked down", terms, answer = 0, reason = "The action is visible."),
            PracticeRow("Where she went next", terms, answer = 2, reason = "The scene ends here.")
        )
        PracticeTool.Repair -> listOf(
            PracticeRow("Which step loses context?", listOf("Open the book", "Read aloud", "Omit the opening line"),
                answer = 2, reason = "The opening gives the setting."),
            PracticeRow("How can we find the setting?", replacements, answer = 0, reason = "Check the whole paragraph.")
        )
        PracticeTool.Complete -> {
            val options = listOf("word", "sentence", "cover")
            listOf(
                PracticeRow("Read a whole ___.", options, answer = 1, reason = "Finish at the full stop."),
                PracticeRow("Look up one unfamiliar ___.", options, answer = 0, reason = "Use the dictionary.")
            )
        }
        PracticeTool.Dialogue -> listOf(
            PracticeRow("What stood out?", replies, answer = 1, reason = "Give an observation."),
            PracticeRow("Which passage?", replies, answer = 0, reason = "Locate it together."),
            PracticeRow("What tells you that?", replies, answer = 0, reason = "Return to the evidence.")
        )
        PracticeTool.Repeat -> listOf(PracticeRow(phrase, reason = "Stress the word change."))
        PracticeTool.Privacy -> listOf(
            PracticeRow("A book I enjoyed", answer = 0, reason = "The title is public."),
            PracticeRow("A personal family story", answer = 1, reason = "Ask permission first."),
            PracticeRow("A short review", answer = 0, reason = "Share your own thoughts."),
            PracticeRow("A private location", answer = 1, reason = "Omit personal places.")
        )
        PracticeTool.Investigate -> listOf(
            PracticeRow("Where is the bookmark?", detail = "A later chapter."),
            PracticeRow("What changed?", detail = "The first page is missing."),
            PracticeRow("Which version?", detail = "An abridged edition."),
            PracticeRow("How do we find the context?", replacements, answer = 0, reason = "Read what came before.")
        )
        PracticeTool.Compare -> listOf(
            PracticeRow("Long passage", detail = "Short passage", answer = 1, reason = "Length changed."),
            PracticeRow("Poetry", detail = "Poetry", answer = 0, reason = "The genre is the same."),
            PracticeRow("Morning", detail = "Evening", answer = 1, reason = "Time changed."),
            PracticeRow("Quiet spot", detail = "Quiet spot", answer = 0, reason = "The setting is the same.")
        )
    }

    private fun packet(tool: PracticeTool, id: Int = 0, rows: List<PracticeRow> = sample(tool),
                       prompt: String = "Look at the passage together.", language: String = "en-IN") =
        buildJsonObject {
            put("ok", true)
            put("routineId", id)
            put("tool", tool.id)
            put("locale", language)
            put("prompt", prompt)
            put("rows", Json.encodeToJsonElement(rows))
        }.toString()

    private fun parsed(tool: PracticeTool, rows: List<PracticeRow> = sample(tool)) =
        assertNotNull(PracticeExercise.parse(packet(tool, rows = rows), 0, tool, "en-IN"))

    private fun tryBoth(p: PracticeExercise, right: List<Int>, wrong: List<Int>) {
        assertNull(p.check(emptyList()))
        val good = assertNotNull(p.check(right))
        val other = assertNotNull(p.check(wrong))
        assertTrue(good.matched, p.tool.id)
        assertFalse(other.matched, p.tool.id)
        assertTrue(good.notes.isNotEmpty() && other.notes.isNotEmpty())
        assertNull(p.check(listOf(-1, 75)))
    }

    @Test fun allRoutineAndToolPairsHaveDistinctMinimalRequests() {
        val payloads = mutableSetOf<String>()
        for (routine in EverydayScenarios.routines) for (tool in PracticeTool.entries) {
            val request = assertNotNull(PracticeExercise.request(routine.ordinal, tool, "en-IN"))
            assertEquals(setOf("routineId", "tool", "locale"), Json.parseToJsonElement(request).jsonObject.keys)
            assertTrue(payloads.add(request))
        }
        assertEquals(4_200, payloads.size)
        assertEquals(payloads.size, PracticeExercise.count)
    }

    @Test fun orderChecksDependenciesAndAllowsIndependentSteps() {
        val p = parsed(PracticeTool.Sequence)
        tryBoth(p, listOf(1, 0, 2), listOf(0, 1, 2))
        assertNull(p.check(listOf(1, 0, 0)))
        val rows = p.rows.toMutableList()
        rows[2] = rows[2].copy(answer = 1)
        assertTrue(parsed(PracticeTool.Sequence, rows).check(listOf(1, 2, 0))?.matched == true)
        rows[1] = rows[1].copy(answer = 0)
        assertNull(PracticeExercise.parse(packet(p.tool, rows = rows), 0, p.tool, "en-IN"))
    }

    @Test fun pairMatchingRequiresOneToOneChoices() {
        val p = parsed(PracticeTool.Match)
        tryBoth(p, listOf(1,0,2), listOf(0,1,2))
        assertNull(p.check(listOf(1,1,2)))
    }

    @Test fun repairRequiresBothIdentificationAndCorrection() {
        val p = parsed(PracticeTool.Repair)
        assertEquals(1, p.visibleRows(emptyList()).size)
        assertEquals(2, p.visibleRows(listOf(2)).size)
        assertNull(p.check(listOf(2)))
        tryBoth(p, listOf(2,0), listOf(2,1))
    }

    @Test fun sortingRevealsTheSourceOfEachInference() {
        val p = parsed(PracticeTool.Sort)
        tryBoth(p, listOf(1,0,2), listOf(0,0,2))
        assertTrue(p.check(listOf(0,0,2))!!.notes.single().contains("expression"))
    }

    @Test fun gapsUseTheSameWordBankAndEachWordOnlyOnce() {
        val p = parsed(PracticeTool.Complete)
        tryBoth(p, listOf(1,0), listOf(1,2))
        assertNull(p.check(listOf(1,1)))
        val duplicate = p.rows.map { it.copy(text = "A sentence without a gap.") }
        assertNull(PracticeExercise.parse(packet(p.tool, rows = duplicate), 0, p.tool, "en-IN"))
    }

    @Test fun dialogueReactsToTheSelectedOpeningReply() {
        val p = parsed(PracticeTool.Dialogue)
        assertEquals(1, p.visibleRows(emptyList()).size)
        assertEquals(p.rows[1], p.visibleRows(listOf(0))[1])
        assertEquals(p.rows[2], p.visibleRows(listOf(1))[1])
        tryBoth(p, listOf(1,0), listOf(0,0))
    }

    @Test fun rehearsalComparesWordsInOrderAndNeverEchoesPrivateOrExtraInput() {
        val p = parsed(PracticeTool.Repeat)
        assertTrue(p.check(emptyList(), "I NOTICED, a change in tone!")!!.matched)
        val wrong = assertNotNull(p.check(emptyList(), "I noticed a secretive tone"))
        assertFalse(wrong.matched)
        assertFalse(wrong.notes.joinToString().contains("secretive"))
        assertTrue(wrong.notes.joinToString().contains("change"))
        assertNull(p.check(emptyList(), "My OTP ১২৩৪"))
        assertNull(p.check(emptyList(), ""))
        assertNull(p.check(listOf(1), phrase))
    }

    @Test fun privacyPreviewAlwaysHidesAllFlaggedDetails() {
        val p = parsed(PracticeTool.Privacy)
        tryBoth(p, listOf(1,3), listOf(1))
        val preview = p.check(listOf(1))!!.notes.first()
        assertTrue("A short review" in preview)
        assertFalse("private location" in preview || "personal family" in preview)
    }

    @Test fun investigationNeedsTwoDistinctCluesBeforeTheConclusion() {
        val p = parsed(PracticeTool.Investigate)
        tryBoth(p, listOf(0,2,0), listOf(0,1,1))
        assertNull(p.check(listOf(2,2,0)))
        assertNull(p.check(listOf(0,1)))
        assertTrue(p.check(listOf(0,1,1))!!.notes.first().contains("abridged"))
    }

    @Test fun comparisonValidatesChangesInsteadOfTrustingWrongFlags() {
        val p = parsed(PracticeTool.Compare)
        tryBoth(p, listOf(0,2), listOf(1,2))
        val inconsistent = p.rows.map { it.copy(detail = it.text) }
        assertNull(PracticeExercise.parse(packet(p.tool, rows = inconsistent), 0, p.tool, "en-IN"))
    }

    @Test fun refusesWrongAccountContextAndMalformedOrPrivateData() {
        val tool = PracticeTool.Match
        val body = packet(tool)
        assertNull(PracticeExercise.request(-1, tool, "en-IN"))
        assertNull(PracticeExercise.request(420, tool, "en-IN"))
        assertNull(PracticeExercise.request(0, tool, "en-IN?secret"))
        assertNull(PracticeExercise.parse(body, 1, tool, "en-IN"))
        assertNull(PracticeExercise.parse(body, 0, PracticeTool.Sort, "en-IN"))
        assertNull(PracticeExercise.parse(body, 0, tool, "bn-IN"))
        for (text in listOf("OTP 1234", "Click pay", "Visit https://invalid.example", "__NAV__:life", "अंक १२३४")) {
            assertNull(PracticeExercise.parse(packet(tool, prompt = text), 0, tool, "en-IN"))
        }
        for (invalid in listOf("{}", "null", "x".repeat(20_000), body.dropLast(2))) {
            assertNull(PracticeExercise.parse(invalid, 0, tool, "en-IN"))
        }
    }

    @Test fun rehearsalHandlesNativeIndicScriptsAndOdiaAliases() {
        val tool = PracticeTool.Repeat
        for ((locale, text) in listOf("bn-IN" to "আমি আজ একটি গল্প পড়েছি।", "hi-IN" to "मैंने आज एक कहानी पढ़ी।", "od-IN" to "ମୁଁ ଆଜି ଏକ କାହାଣୀ ପଢ଼ିଲି।")) {
            val row = PracticeRow(text, reason = "Listen again.")
            val p = assertNotNull(PracticeExercise.parse(packet(tool, rows = listOf(row), language = locale), 0, tool, locale))
            assertTrue(p.check(emptyList(), text.removeSuffix("।"))!!.matched)
        }
        assertEquals(PracticeExercise.request(1, tool, "or-IN"), PracticeExercise.request(1, tool, "od-IN"))
    }
}
