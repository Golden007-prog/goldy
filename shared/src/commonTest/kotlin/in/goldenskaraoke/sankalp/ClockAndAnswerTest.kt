package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.network.Conversation
import `in`.goldenskaraoke.sankalp.network.FollowUpMemory
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.*

class ClockAndAnswerTest {
    private val instant = Instant.parse("2026-12-25T18:37:00Z")
    private fun at(q: String, zone: String = "Asia/Kolkata") = ClockQuestions.answer(q, instant, TimeZone.of(zone))

    @Test fun actualReportedUtteranceAndWakePrefix() {
        for (query in listOf("What time it is", "What time it is?", "HEY GOLDY, what time it is!",
            "Hey, Goldy, what time it is?", "Goldy what time it is right now?", "What time is it?",
            "Can you tell me what time it is please?", "what's the time", "Could you please tell me the current time?")) {
            assertEquals("It’s 12:07 AM.", at(query), query)
            assertEquals(BasicVoiceIntent.ReadDeviceStatus("time"), BasicActions90kEngine.parseBasicIntent(query), query)
        }
    }

    @Test fun readsTheClockAtRequestTime() {
        assertEquals("It’s 6:37 PM.", at("time","UTC"))
        assertEquals("It’s 12:00 PM.", ClockQuestions.answer("time", Instant.parse("2025-01-01T12:00:00Z"), TimeZone.UTC))
        assertEquals("It’s 12:00 AM.", ClockQuestions.answer("time", Instant.parse("2025-01-01T00:00:00Z"), TimeZone.UTC))
        assertEquals("It’s 12:08 AM.", ClockQuestions.answer("what time it is", Instant.parse("2026-12-25T18:38:00Z"), TimeZone.of("Asia/Kolkata")))
    }

    @Test fun dateAndCityAreNotTheLocalClock() {
        assertEquals("Today is Saturday, 26 December 2026.", at("What date it is?"))
        assertEquals("Saturday, 26 December 2026 · It’s 12:07 AM.", at("What is the date and time?"))
        assertEquals("London 18:37 · 2026-12-25", at("What time it is in London?"))
        assertEquals("Singapore 02:37 · 2026-12-26", at("What is the date and time in Singapore?"))
        assertNull(at("What time is it in the next town?"))
    }

    @Test fun speechVariantsAreLocal() {
        assertContains(at("हे गोल्डी, अभी कितने बजे हैं?").orEmpty(), "12:07")
        assertContains(at("হে গোল্ডি, এখন কটা বাজে?").orEmpty(), "12টা 7 মিনিট")
        assertContains(at("time batao").orEmpty(), "12:07")
        assertContains(at("abhi time kya hai").orEmpty(), "12:07")
        assertContains(at("এখন কয়টা বাজে?").orEmpty(), "12টা")
        assertContains(at("இப்போ மணி என்ன").orEmpty(), "12:07")
    }

    @Test fun noGuessingOrOverridingOtherIntents() {
        for (q in listOf("set timer", "set a timer for 20 minutes", "open clock", "open date and time settings",
            "what time is my class", "time travel", "what time it is and tap Pay", "type what time it is",
            "what time should I sleep", "how much time is left", "what is time dilation?", "time to focus",
            "explain the sentence what time it is", "tell me the time and stop", "what time is it in Atlantis",
            "what is my screen time", "open time settings", "OTP 123456", "tell me the time, then open messages")) {
            assertNull(at(q), q)
        }
    }

    @Test fun remembersOnlyAShortFollowUpFromThisAccount() {
        var now = 1000L
        val history = FollowUpMemory { now }
        history.remember("a", "Explain inertia", Conversation.local("Things resist changes in motion."))
        assertContains(history.previous("a","Give me an example").toString(), "inertia")
        now += 120001
        assertNull(history.previous("a","Why?"))
        history.remember("a", "What is RAM?", Conversation.local("Working memory"))
        assertNull(history.previous("b","Explain it"))
        assertNull(history.previous("a","Explain it"))
    }

    @Test fun noScreenCodesOrFailedAnswersInMemory() {
        val history = FollowUpMemory()
        for (s in listOf("my screen", "My OTP 123456", "a@b.com", "my address", "upi", "credit card", "clipboard")) {
            history.remember("a", s, Conversation.local("Test"))
            assertNull(history.previous("a","Give me an example"))
        }
        history.remember("a","Explain inertia",Conversation.local("Try again").copy(ok = false))
        assertNull(history.previous("a","Why?"))
        history.remember("a","Explain inertia",Conversation.local("Motion"))
        assertNull(history.previous("a","How do I cook rice?"))
    }
}
