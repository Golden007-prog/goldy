package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.brain.LifeState
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.ReminderPolicy
import `in`.goldenskaraoke.sankalp.model.OfferReminderItem
import `in`.goldenskaraoke.sankalp.model.UpcomingLifeEvent
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EverydayScenariosTest {
    private val monday = Instant.parse("2027-01-04T00:00:00Z")
    private val date = LocalDate.parse("2027-01-04")
    private val routes = listOf("life:books", "life:gym", "life:money", "life:skills", "life:focus", "family", "post")

    private fun parse(text: String) = assertNotNull(EverydayScenarios.parse(text), text)
    private fun reminder(command: String, now: Instant = monday, zone: TimeZone = TimeZone.UTC,
                         life: LifeState? = null, target: Int? = null) =
        assertNotNull(EverydayScenarios.plan(parse(command), now, zone, life, target))

    @Test fun everyPresetResolvesToADistinctScheduledPayload() {
        val activities = EverydayScenarios.routines
        val byContent = activities.associateBy { Triple(it.route, it.title, it.instruction) }
        assertEquals(420, byContent.size)
        val count = EverydayScenarios.TOTAL_SCENARIOS
        assertEquals(846_720, count)
        // No identifiers, aliases, punctuation or labels are used to disambiguate equal activity bodies.
        val byBody = activities.associateBy { it.instruction }
        assertEquals(420, byBody.size)
        val seen = BooleanArray(count)
        var executed = 0
        for (index in 0 until count) {
            val selected = EverydayScenarios.at(index)
            val request = parse(selected.trigger)
            assertEquals(index, request.index)
            val payload = assertNotNull(EverydayScenarios.plan(request, monday, TimeZone.UTC))
            // Reconstruct the original slot from the actual body and elapsed minutes. Monday midnight
            // itself is already past, so it lands exactly seven days away and maps back to slot zero.
            val routine = byBody.getValue(payload.body)
            assertEquals(routine, byContent[Triple(payload.route, payload.title, payload.body)])
            check(payload.delayMinutes in 5..10080 && payload.delayMinutes % 5 == 0)
            val decoded = routine.ordinal * 2016 + (payload.delayMinutes % 10080) / 5
            check(decoded == index && !seen[decoded]) { "Duplicate or incorrect reminder at $index" }
            seen[decoded] = true
            // Dispatch to an in-memory receiver. The test never schedules real alarms or sends messages.
            val result = EverydayScenarios.schedule(payload, request.time) { item ->
                check(item == payload)
                executed++
                true
            }
            check(result.startsWith("${LocalCommands.NAV}${payload.route}|"))
        }
        assertEquals(count, executed)
        assertTrue(seen.all { it })
        println("Validated $executed unique one-time schedules using 420 authored activity bodies and a test scheduler.")
    }

    @Test fun sixtyActivitiesForEveryGoal() {
        assertEquals(7, EverydayScenarios.goals.size)
        assertEquals(routes, EverydayScenarios.routines.map { it.route }.distinct())
        EverydayScenarios.routines.groupBy { it.goal }.values.forEach { assertEquals(60, it.size) }
    }

    @Test fun everyRoutinePassesTheLocalVoiceGuards() {
        for (routine in EverydayScenarios.routines) {
            val said = EverydayScenarios.forTime(routine, 6, 23 * 60 + 55).trigger
            assertFalse(BasicActions90kEngine.isEmergencyStop(said), said)
            assertFalse(BasicActions90kEngine.isContextQuestion(said), said)
            assertFalse(CommandSafety.blocksCommand(said), said)
            assertFalse(said.contains(" and ") || ',' in said, said)
            assertTrue(ReminderPolicy.safeText(routine.instruction))
            assertEquals(routine.route, ReminderPolicy.destination(routine.route))
        }
    }

    @Test fun indexedEdges() {
        assertEquals("remind me to read one chapter on Monday at 00:00", EverydayScenarios.at(0).trigger)
        assertEquals("remind me to plan a follow up post on Sunday at 23:55",
            EverydayScenarios.at(423_359).trigger)
        assertEquals("remind me to review an inactive profile on Sunday at 23:55",
            EverydayScenarios.at(EverydayScenarios.TOTAL_SCENARIOS - 1).trigger)
        assertFailsWith<IllegalArgumentException> { EverydayScenarios.at(-1) }
        assertFailsWith<IllegalArgumentException> { EverydayScenarios.at(846720) }
    }

    @Test fun exactlyNowMeansNextWeek() {
        val item = reminder("remind me to read one chapter on Monday at 00:00")
        assertEquals(10080, item.delayMinutes)
        assertEquals("2027-01-11", item.localDate.toString())
    }

    @Test fun subMinuteRoundingNeverFiresEarly() {
        val item = reminder("schedule read one chapter on Monday at 7:05", Instant.parse("2027-01-04T07:03:12Z"))
        assertEquals(2, item.delayMinutes)
    }

    @Test fun localDayAcrossYearEnd() {
        val item = reminder("schedule read one chapter on Friday at 00:05", Instant.parse("2026-12-31T18:29:00Z"),
            TimeZone.of("Asia/Kolkata"))
        assertEquals(6, item.delayMinutes)
        assertEquals("2027-01-01", item.localDate.toString())
    }

    @Test fun springGapKeepsRequestedClockTime() {
        val item = reminder("schedule read one chapter on Sunday at 01:30", Instant.parse("2026-03-28T20:00:00Z"),
            TimeZone.of("Europe/London"))
        assertEquals("2026-04-05", item.localDate.toString())
    }

    @Test fun repeatedAutumnHourCanStillUseSecondOccurrence() {
        val item = reminder("schedule read one chapter on Sunday at 01:30", Instant.parse("2026-11-01T05:45:00Z"),
            TimeZone.of("America/New_York"))
        assertEquals(45, item.delayMinutes)
    }

    @Test fun customMinuteDoesNotInflateIndexedCount() {
        val request = parse("remind me to read one chapter on Wednesday at 8:37 pm")
        assertEquals(-1, request.index)
        assertEquals("20:37", request.time)
        assertEquals(request, parse(request.trigger))
    }

    @Test fun politeEnglishAndDayFirst() {
        val expected = parse("Hey Goldy, can you please remind me to call my mother on Tuesday at 5:15 pm?")
        assertEquals(expected, parse("remind me on Tuesday at 17:15 to call mom"))
        assertEquals("family", expected.routine.route)
    }

    @Test fun morningAndEveningHaveDifferentPayloads() {
        val am = reminder("schedule read one chapter on Monday at 12 am")
        val pm = reminder("schedule read one chapter on Monday at 12 pm")
        assertEquals(720, pm.delayMinutes)
        assertNotEquals(am.delayMinutes, pm.delayMinutes)
        assertNotEquals(am.id, pm.id)
    }

    @Test fun invalidClockCannotBecomeAFifteenMinuteReminder() {
        listOf("24:00", "7:60", "13 pm", "-2:15", "7:9").forEach {
            val text = "remind me to read one chapter on Tuesday at $it"
            assertNull(EverydayScenarios.parse(text))
            assertContains(assertNotNull(EverydayScenarios.execute(text)), "weekday")
        }
    }

    @Test fun unrelatedReminderCanStillUseTheGeneralRouter() {
        assertNull(EverydayScenarios.execute("remind me to pick up groceries in 20 minutes"))
        assertNull(EverydayScenarios.execute("open YouTube for me"))
    }

    @Test fun hinglishForAllSevenGoals() {
        val requests = listOf("kitab padhna", "gym jana", "offer dekhna", "ai seekhna",
            "kaam ki list banana", "maa ko call karna", "post likhna")
        requests.forEachIndexed { index, request ->
            val scenario = parse("Mujhe somvar ko shaam 7 baje $request yaad dilana")
            assertEquals(routes[index], scenario.routine.route)
            assertEquals("19:00", scenario.time)
        }
    }

    @Test fun hindiScriptForAllSevenGoals() {
        val requests = listOf("किताब पढ़ना", "जिम जाना", "ऑफर देखना", "एआई सीखना", "काम की सूची बनाना",
            "माँ को फोन करना", "पोस्ट लिखना")
        requests.forEachIndexed { index, request ->
            val scenario = parse("हे गोल्डी मुझे सोमवार को शाम ७ बजे $request याद दिलाना।")
            assertEquals(routes[index], scenario.routine.route)
            assertEquals(0, scenario.day)
        }
    }

    @Test fun bengaliScriptForAllSevenGoals() {
        val requests = listOf("বই পড়তে", "জিম যেতে", "অফার দেখতে", "এআই শিখতে", "কাজের তালিকা করতে",
            "মাকে ফোন করতে", "পোস্ট লিখতে")
        requests.forEachIndexed { index, request ->
            val scenario = parse("আমাকে মঙ্গলবার সকাল ৮টায় $request মনে করিয়ে দাও")
            assertEquals(routes[index], scenario.routine.route)
            assertEquals("08:00", scenario.time)
        }
    }

    @Test fun missedDayKeepsTheOriginalWorkout() {
        val item = reminder("remind me to resume my workout on Monday at 19:00",
            life = LifeState(date, missedThisWeek = 1, gymMissedToday = true))
        assertContains(item.body, "No need to double up")
        assertContains(item.body, "Continue the split")
    }

    @Test fun anotherWorkoutTodayBecomesAPlanningCheck() {
        val item = reminder("remind me to go to gym on Monday at 19:00", life = LifeState(date, gymDoneToday = true))
        assertContains(item.body, "already logged")
    }

    @Test fun weeklyTargetRollsOverAtMonday() {
        val life = LifeState(date, completedThisWeek = 4)
        val sameWeek = reminder("schedule do my gym session on Friday at 07:00", life = life, target = 4)
        val nextWeek = reminder("schedule do my gym session on Monday at 00:00", life = life, target = 4)
        assertContains(sameWeek.body, "reached this week's target")
        assertFalse("reached" in nextWeek.body)
    }

    @Test fun eventContextContainsNoEventName() {
        val event = UpcomingLifeEvent("game", "Private fixture", "2027-01-06", "match", "Private details")
        val item = reminder("schedule do my gym session on Monday at 19:00", life = LifeState(date, events = listOf(event)))
        assertContains(item.body, "match")
        assertFalse("Private" in item.body)
    }

    @Test fun badEventDateCannotBlockOtherActivities() {
        val event = UpcomingLifeEvent("game", "Private fixture", "Soon", "match", "")
        val item = reminder("schedule do my gym session on Monday at 19:00", life = LifeState(date, events = listOf(event)))
        assertContains(item.body, "next workout")
    }

    @Test fun offerPromptHidesPurchaseDetails() {
        val offer = OfferReminderItem("a", "Personal purchase", 5759, 4900, "Name")
        val item = reminder("schedule check an offer on Friday at 16:45", life = LifeState(date, offers = listOf(offer)))
        assertContains(item.body, "saved offer list")
        assertFalse("Personal purchase" in item.body || "5759" in item.body)
    }

    @Test fun aRejectedAlarmDoesNotNavigateOrClaimSuccess() {
        val item = reminder("schedule call my mother on Friday at 16:45")
        val message = EverydayScenarios.schedule(item, "16:45") { false }
        assertFalse(message.startsWith(LocalCommands.NAV))
        assertContains(message, "Couldn’t set")
    }

    @Test fun noExecutionOnSensitiveOrUnknownRequests() {
        val command = "remind me to call my mother on Monday at 7 pm"
        assertEquals(LocalCommands.BLOCKED, EverydayScenarios.execute("$command and tap Pay"))
        assertEquals(LocalCommands.BLOCKED, EverydayScenarios.execute("$command and enter OTP 456123"))
        val item = reminder(command)
        listOf(item.copy(route = "external"), item.copy(body = "Bank OTP 456123"), item.copy(delayMinutes = 0)).forEach {
            assertEquals(LocalCommands.BLOCKED, EverydayScenarios.schedule(it, "19:00") { error("Unexpected dispatch") })
        }
    }

    @Test fun familyAndSocialRemindersNeverLaunchExternalActions() {
        val scheduled = mutableListOf<String>()
        for (command in listOf("draft a WhatsApp greeting", "review my post queue")) {
            val item = reminder("schedule $command on Wednesday at 16:00")
            val result = EverydayScenarios.schedule(item, "16:00") { scheduled += it.route; true }
            assertTrue(result.startsWith("${LocalCommands.NAV}${item.route}|"))
        }
        assertEquals(listOf("family", "post"), scheduled)
    }
}
