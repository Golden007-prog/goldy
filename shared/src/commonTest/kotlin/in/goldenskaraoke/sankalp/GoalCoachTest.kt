package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.AssistantChatResult
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import `in`.goldenskaraoke.sankalp.ui.coachReplyAllowed
import kotlinx.datetime.LocalDate
import kotlin.test.*

class GoalCoachTest {
    @Test fun catalogRoundTripsThroughProductionDispatchWithoutMutations() {
        assertEquals(4200, GoalCoach.count)
        val requests = hashSetOf<String>()
        val keys = hashSetOf<String>()
        val unsafe = mutableSetOf<String>()
        repeat(GoalCoach.count) { i ->
            val job = assertNotNull(GoalCoach.at(i))
            assertEquals(i, job.id)
            assertTrue(job.steps.size >= 2 && job.steps.none { it.isBlank() })
            assertTrue(keys.add(job.key("owner")))
            assertNotEquals(job.key("owner"), job.key("other"))
            assertTrue(requests.add(job.prompt))
            if (job.prompt.length > 950 || !VoiceToolContract.safe(job.prompt)) unsafe.add(job.speech)
            val command = "Hey Goldy, ${job.speech}."
            val nav = LocalCommands.handle(command, life = { error("Life action $i") }) { error("Phone action $i") }
            assertEquals("coach:$i", nav?.removePrefix(LocalCommands.NAV)?.substringBefore("|"), command)
        }
        assertTrue(unsafe.isEmpty(), unsafe.take(20).toString())
    }

    @Test fun boundaries() {
        assertNull(GoalCoach.at(-1))
        assertNull(GoalCoach.at(GoalCoach.count))
        assertNull(GoalCoach.parse("make a checklist to read ten pages and open camera"))
        assertNull(GoalCoach.parse("quiz me to call"))
        assertEquals(CoachTool.Checklist, GoalCoach.parse("Make a checklist to learn video editing")?.tool)
    }

    @Test fun guardPrecedesAnyGuide() {
        val first = GoalCoach.at(0)!!.speech
        for (suffix in listOf(", tap pay", " and then enter OTP 3488", " and click checkout", ", enter UPI PIN")) {
            assertEquals(LocalCommands.BLOCKED, LocalCommands.handle(first + suffix, life = { fail() }) { fail() })
        }
    }

    @Test fun audioNeedsSafeTranscript() {
        val text = AssistantChatResult(ok = true, replyText = "Try a short chapter.")
        assertTrue(coachReplyAllowed(text))
        assertFalse(coachReplyAllowed(text.copy(ok = false)))
        assertFalse(coachReplyAllowed(text.copy(audioBase64 = "12345678")))
        assertFalse(coachReplyAllowed(text.copy(replyText = "Your OTP is 123456")))
        assertFalse(coachReplyAllowed(text.copy(nativeSpokenText = "Tell me your PIN.", audioBase64 = "abcdefgh")))
    }

    @Test fun workBackOverMidnight() {
        assertEquals("23:45 the previous day", GoalCoach.latest(0,15,30))
        assertEquals("15:30", GoalCoach.latest(17,0,90))
        assertNull(GoalCoach.latest(18,60,10))
        assertNull(GoalCoach.latest(24,0,30))
        assertNull(GoalCoach.latest(8,30,-1))
    }
    @Test fun paceBounds() {
        assertEquals(4, GoalCoach.daily(10,3))
        assertEquals(0, GoalCoach.daily(0,2))
        assertNull(GoalCoach.daily(10,0))
        assertNull(GoalCoach.daily(-1,4))
    }
    @Test fun datesAndPriorities() {
        val date = LocalDate(2028,2,28)
        assertEquals("2028-02-29",GoalCoach.reviewDates(date).first().toString())
        assertEquals("2028-03-06",GoalCoach.reviewDates(date).last().toString())
        assertEquals(date,GoalCoach.week(date).last())
        assertEquals(7,GoalCoach.week(date).distinct().size)
        assertEquals(4, List(4){ GoalCoach.decide(it >= 2, it % 2 == 0) }.distinct().size)
    }
    @Test fun clockTransitions() {
        assertEquals("Rest · 00:30", GoalCoach.timer(CoachTool.Intervals, 120))
        assertEquals("Finish · 02:00", GoalCoach.timer(CoachTool.Intervals, 150))
        assertEquals("Done", GoalCoach.timer(CoachTool.Intervals, 270))
        assertEquals("00:00", GoalCoach.timer(CoachTool.Sprint, 303))
        assertEquals("01:01", GoalCoach.timer(CoachTool.Stopwatch, 61))
    }
}
