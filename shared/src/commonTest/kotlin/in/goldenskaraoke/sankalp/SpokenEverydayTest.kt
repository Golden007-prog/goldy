package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.*
import `in`.goldenskaraoke.sankalp.network.GoalCompanionApi

class SpokenEverydayTest {
    @Test fun adjustingClockAcrossMidnightKeepsPracticeInOrder() {
        val original = Instant.parse("2027-01-03T10:00:00Z")
        for (style in WeekStyle.entries) {
            val choice = ActivityWeek(EverydayScenarios.routines.first(), style)
            val plan = choice.preview(original, TimeZone.UTC)
            val changed = plan.copy(settings = plan.settings.copy(preferredTime = "06:00"))
            val moved = choice.alignStart(changed, 1)
            val week = WeeklyGoals.start(moved, original, TimeZone.UTC)
            assertEquals(style.prepare, week.order().first().task)
            assertEquals(style.checkpoint, week.order().last { it.active }.task)
            assertEquals(changed, choice.alignStart(moved, 7))
        }
    }

    @Test fun expiredLoginKeepsOnlyPublicCatalogChoices() {
        val id = EverydayScenarios.routines.first { it.trigger == "read one chapter" }.ordinal
        val draft = GoalCompanionApi.resumeRoute(id, false, "bookmark")
        assertEquals(GoalCompanionApi.draftRoute("draft reading bookmark to read one chapter"), draft)
        assertEquals("companion:$id:talk", GoalCompanionApi.resumeRoute(id, true, null))
        assertEquals("companion:$id:draft", GoalCompanionApi.resumeRoute(id, false, null))
        assertFailsWith<IllegalArgumentException> { GoalCompanionApi.resumeRoute(id, false, "bookmark:other") }
        assertFailsWith<IllegalArgumentException> { GoalCompanionApi.resumeRoute(id, true, "bookmark") }
        assertFailsWith<IllegalArgumentException> { GoalCompanionApi.resumeRoute(-1, false, null) }
    }

    @Test fun codeMixedRequestsReachOnlyTheStudyView() {
        for (text in listOf("गोल्डी, मेरा study plan दिखाओ।", "Hey Goldy, mera study plan dikhao.",
            "मेरा स्टडी प्लान दिखाओ", "আমার পড়ার প্ল্যান দেখাও", "என் படிப்பு திட்டத்தைக் காட்டு", "నా చదువు ప్లాన్ చూపించు",
            "माझा अभ्यासाचा प्लॅन दाखव", "મારો અભ્યાસ પ્લાન બતાવો", "ನನ್ನ ಓದಿನ ಯೋಜನೆ ತೋರಿಸು", "എന്റെ പഠന പദ്ധതി കാണിക്കൂ",
            "ਮੇਰਾ ਪੜ੍ਹਾਈ ਦਾ ਪਲਾਨ ਦਿਖਾਓ", "ମୋ ପଢ଼ା ପ୍ଲାନ ଦେଖାଅ", "Can you show me my study plan?")) {
            assertNull(GoalStarter.extract(text))
            val result = LocalCommands.handle(EverydaySpeech.canonical(text), life = { error("mutation") }) { error("device") }
            assertEquals("${LocalCommands.NAV}sheet:study_week", result?.substringBefore('|'), text)
        }
    }

    @Test fun capturedEnglishCommandsAreLocal() {
        assertEquals(true to "", WakeWordMatcher.extractAfterWake("Hey Goldy."))
        assertEquals("list my tasks", EverydaySpeech.canonical("Show me my tasks."))
        val q = "Hey Goldy, can you help me plan my exam revision for tomorrow morning?"
        val goal = assertNotNull(GoalStarter.extract(q))
        assertEquals(GoalArea.Focus, GoalStarter.suggest(goal))
        assertEquals("08:00", GoalStarter.local(GoalArea.Focus, goal).settings.preferredTime)
        assertEquals("learning guitar", GoalStarter.extract("Make an AI plan for learning guitar."))
    }

    @Test fun literalsAndFinancialRequestsAreNeverGoalPreviews() {
        for (q in listOf("send show me my tasks", "plan my exam revision and then tap Pay",
            "make an AI plan for my PIN 4567", "explain show my study plan", "don't show my study plan",
            "मेरा study plan दिखाओ and tap Pay")) {
            assertEquals(q, EverydaySpeech.canonical(q))
            assertNull(GoalStarter.extract(q), q)
        }
    }

    @Test fun localClockRepliesStayInTheScriptOfTheQuestion() {
        val at = Instant.parse("2026-12-26T18:37:00Z")
        for ((q, prefix) in listOf("இப்போது என்ன நேரம்?" to "இப்போது", "ఇప్పుడు సమయం ఎంత?" to "ఇప్పుడు",
            "ಈಗ ಸಮಯ ಎಷ್ಟು?" to "ಈಗ", "ഇപ്പോൾ എത്രയായി?" to "ഇപ്പോൾ", "आता किती वाजले आहेत?" to "आता",
            "ਹੁਣ ਕੀ ਸਮਾਂ ਹੋਇਆ ਹੈ?" to "ਹੁਣ", "હમણાં કેટલા વાગ્યા છે?" to "અત્યારે",
            "ବର୍ତ୍ତମାନ କେତେ ବାଜିଛି?" to "ବର୍ତ୍ତମାନ", "اب کیا وقت ہے؟" to "اب")) {
            val text = assertNotNull(ClockQuestions.answer(q, at, TimeZone.UTC), q)
            assertTrue(text.startsWith(prefix), text)
            assertContains(text, "6:37")
            assertNull(ClockQuestions.answer("type $q", at, TimeZone.UTC))
        }
    }
}
