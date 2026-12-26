package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.model.*
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.*

class LifePlannerTest {
    private val monday = LocalDate(2026, 12, 28)
    private val prefs = mutableMapOf("auth_user_id" to "a")
    private fun reopen() = LifeLedger({ key, default -> prefs[key] ?: default }, { k, v -> prefs[k] = v }) { monday }
    private val log = reopen()
    private fun say(cmd: String) = assertNotNull(LifeCommands.execute(cmd, log))
    private fun event(day: Int) = UpcomingLifeEvent("event-$day", "Travel", monday.afterDays(day).toString(), "travel", "")

    @Test fun readingForecastCountsTodayOnlyOnce() {
        log.addBook("Field notes", 45)
        say("set reading goal to 15 pages")
        say("read 5 pages")
        val plan = reopen().snapshot().todayReading()
        assertEquals(10, plan.pagesLeftToday)
        assertEquals(monday.afterDays(2), plan.finish)
        assertTrue(say("how many pages today").contains("5 of 15"))
    }

    @Test fun endOfBookLimitsDailySuggestion() {
        log.addBook("Poems", 3)
        val plan = log.snapshot().todayReading()
        assertEquals(3, plan.pagesLeftToday)
        assertEquals(monday, plan.finish)
    }

    @Test fun readingGoalChangesTheHomeRing() {
        log.setReadingGoal(20)
        log.read(5)
        assertEquals(25, log.snapshot().progress(UserOnboardingProfile()).ringXp["r01"])
    }

    @Test fun switchingBooksAlsoChangesVoiceTarget() {
        log.addBook("First", 100)
        log.addBook("Second", 0)
        log.makeCurrent(log.snapshot().books.last().id)
        say("read 10 pages")
        assertEquals(10, reopen().snapshot().books.first { it.title == "First" }.currentPage)
    }

    @Test fun unknownBookLengthHasNoFakeFinishDate() {
        log.read(10)
        assertNull(log.snapshot().todayReading().finish)
    }

    @Test fun readingGoalBoundariesRejectBadVoiceValues() {
        assertFalse(LifeCommands.matches("set reading goal to 0 pages"))
        assertFalse(LifeCommands.matches("set reading goal to 501 pages"))
        assertEquals(10, log.snapshot().readingGoal)
    }

    @Test fun workoutsAreSpacedAcrossAnOpenWeek() {
        assertEquals(listOf(0, 2, 4, 6).map { monday.afterDays(it) }, log.snapshot().nextWorkout(4).days)
    }

    @Test fun missedSessionAndTravelMoveTheNextWorkout() {
        log.addEvent(event(1))
        log.gym(false)
        assertEquals(monday.afterDays(2), reopen().snapshot().nextWorkout(3).next)
        assertEquals(0, reopen().snapshot().splitIndex)
    }

    @Test fun removingAnEventRestoresAvailability() {
        log.addEvent(event(0))
        assertEquals(monday.afterDays(1), log.snapshot().nextWorkout(3).next)
        log.removeEvent(event(0).id)
        assertEquals(monday, log.snapshot().nextWorkout(3).next)
    }

    @Test fun oversubscribedWeekNeverDoublesUp() {
        val state = LifeState(monday, events = (0..4).map(::event))
        val days = state.nextWorkout(6).days
        assertEquals(2, days.distinct().size)
        assertEquals(2, days.size)
    }

    @Test fun fullWeekCarriesNextWorkoutAcrossTheYear() {
        val state = LifeState(monday, events = (0..7).map(::event))
        val plan = state.nextWorkout(4)
        assertTrue(plan.savedForNextWeek)
        assertEquals(LocalDate(2027, 1, 5), plan.next)
    }

    @Test fun invalidPastAndDuplicateEventsAreRejected() {
        log.addEvent(event(-1))
        log.addEvent(event(0).copy(eventDate = "2027-02-30"))
        repeat(2) { log.addEvent(event(5)) }
        assertEquals(listOf(event(5)), log.snapshot().events)
    }

    @Test fun timeBudgetIsSavedBetweenVisits() {
        log.chooseWorkout(20)
        assertEquals(20, reopen().snapshot().workoutMinutes)
    }

    @Test fun freeShippingCanReverseWhichStoreWins() {
        assertEquals("Online", compareMarket("100", "95", "", "10", "1", "1")?.better)
        assertEquals("Local shop", compareMarket("100", "95", "10", "10", "1", "1")?.better)
    }

    @Test fun compareEquivalentUnitsInsteadOfStickerPrice() {
        val prices = assertNotNull(compareMarket("180", "100", "", "", "4", "2"))
        assertEquals(4500L, prices.onlinePerUnit)
        assertEquals(5000L, prices.localPerUnit)
        assertEquals(500L, prices.differencePerUnit)
    }

    @Test fun discountDoesNotReduceShipping() {
        assertEquals(2000L, compareMarket("70", "20", "20", "100", "1", "1")?.delivered)
    }

    @Test fun deliveredPriceWorksWithoutALocalQuote() {
        assertEquals(22500L, deliveredPrice("250", "25", "20"))
        assertEquals(1050L, deliveredPrice("10.50", "", ""))
        assertNull(deliveredPrice("100", "", "101"))
        assertNull(deliveredPrice("100", "-1", "0"))
    }

    @Test fun rupeeMathRetainsPaise() {
        assertEquals(11025L, compareMarket("100.50", "100", "9.75", "", "1", "1")?.delivered)
        assertEquals("Same unit price", compareMarket("10.5", "21", "", "", "1", "2")?.better)
        assertNull(paise("1.123"))
    }

    @Test fun badComparisonInputsNeverSuggestAStore() {
        assertNull(compareMarket("100", "0", "", "", "1", "1"))
        assertNull(compareMarket("100", "1", "-2", "", "1", "1"))
        assertNull(compareMarket("100", "1", "", "101", "1", "1"))
        assertNull(compareMarket("100", "1", "", "", "0", "1"))
    }

    @Test fun customReminderUsesNextLocalOccurrence() {
        val now = Instant.parse("2026-12-28T14:00:00Z")
        val reminder = assertNotNull(lifeReminder(LocalTime(19, 0), null, now, TimeZone.of("Asia/Kolkata")))
        assertEquals(monday.afterDays(1), reminder.date)
        assertEquals(1410, reminder.delayMinutes)
    }

    @Test fun aFixedDayCannotRollOntoABlockedDay() {
        val now = Instant.parse("2026-12-28T14:00:00Z")
        assertNull(lifeReminder(LocalTime(13, 0), monday, now, TimeZone.UTC))
    }

    @Test fun studyLinksAreDirectAndCompletionIdsStayStable() {
        assertEquals(ConsumerHelpers.CURATED_SKILL_LESSONS.map { it.id }, studyLibrary.map { it.id })
        assertEquals(studyLibrary.size, studyLibrary.map { it.url }.distinct().size)
        assertTrue(studyLibrary.all { it.url.startsWith("https://") && "search_query" !in it.url })
    }

    @Test fun studyTrackChoicePersists() {
        log.chooseTrack("Video Editing")
        log.chooseTrack("missing")
        assertEquals("Video Editing", reopen().snapshot().skillTrack)
    }

    @Test fun prioritiesApplyToVoiceAndTheChecklist() {
        log.addTask("Prepare a brief")
        log.addTask("Buy milk")
        log.prioritize(log.snapshot().tasks.last().id)
        assertTrue(say("what should I do next").contains("Prepare a brief"))
        say("mark task done")
        assertEquals("Buy milk", reopen().snapshot().nextTask()?.title)
    }

    @Test fun careerGuidanceWorksOffline() {
        val roles = listOf("Footballer / Athlete", "Scientist", "Lawyer", "Finance", "AI & ML", "Video Editor")
        assertEquals(roles.size, roles.map(::careerStep).distinct().size)
        roles.forEach { log.addTask(careerStep(it)) }
        assertEquals(roles.size, log.snapshot().tasks.size)
    }

    @Test fun timerElapsedWhileAwayIsCappedAtPlannedTime() {
        val start = Instant.parse("2026-12-28T14:00:00Z").epochSeconds
        val running = LifeState(monday, focusStartedAt = start)
        val done = running.elapsedFocus(start + 4000, TimeZone.UTC)
        assertEquals(25, done.focusMinutes)
        assertEquals(0, done.focusRemaining)
        assertNull(done.focusStartedAt)
        assertEquals(done, done.elapsedFocus(start + 6000, TimeZone.UTC))
    }

    @Test fun timerDoesNotOvercountRecompositions() {
        val start = Instant.parse("2026-12-28T14:00:00Z").epochSeconds
        val running = LifeState(monday, focusStartedAt = start)
        val partial = running.elapsedFocus(start + 40, TimeZone.UTC)
        val next = partial.elapsedFocus(start + 65, TimeZone.UTC)
        assertEquals(1, next.focusMinutes)
        assertEquals(5, next.focusSeconds)
        assertEquals(1435, next.focusRemaining)
    }

    @Test fun aMidnightSessionOnlyCreditsTodaysPart() {
        val start = Instant.parse("2026-12-28T23:58:00Z").epochSeconds
        val running = LifeState(monday, focusStartedAt = start)
        val next = running.forDate(monday.afterDays(1)).elapsedFocus(start + 185, TimeZone.UTC)
        assertEquals(1, next.focusMinutes)
        assertEquals(5, next.focusSeconds)
    }

    @Test fun voiceCanStartAndPauseAPersistedTimer() {
        say("start focus for 15 minutes")
        assertEquals(15, reopen().snapshot().focusDuration)
        say("pause focus")
        assertNull(reopen().snapshot().focusStartedAt)
        assertFalse(LifeCommands.matches("start focus for 181 minutes"))
    }
}
