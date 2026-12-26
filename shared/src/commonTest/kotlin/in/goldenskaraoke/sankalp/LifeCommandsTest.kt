package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.LifeCommands
import `in`.goldenskaraoke.sankalp.brain.LifeLedger
import `in`.goldenskaraoke.sankalp.brain.LifeState
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.OfferReminderItem
import `in`.goldenskaraoke.sankalp.model.UpcomingLifeEvent
import `in`.goldenskaraoke.sankalp.model.UserOnboardingProfile
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.measureTime

class LifeCommandsTest {
    private var today = LocalDate(2026, 12, 26)
    private val prefs = mutableMapOf("auth_user_id" to "a")
    private fun reopen() = LifeLedger({ key, default -> prefs[key] ?: default }, { k, v -> prefs[k] = v }) { today }
    private val log = reopen()
    private fun say(text: String) = assertNotNull(LifeCommands.execute(text, log))
    private fun rings(profile: UserOnboardingProfile = UserOnboardingProfile()) = log.snapshot().progress(profile).ringXp

    @Test fun aNewLedgerHasNoInventedActivity() {
        assertEquals(LifeState(today), log.snapshot())
        assertEquals((1..8).associate { "r0$it" to 0 }, rings())
    }

    @Test fun legacyCountersAreAdoptedOnlyOnce() {
        prefs["hydration_glasses"] = "3"
        prefs["saved_total_inr"] = "200"
        log.refresh()
        assertEquals(3, reopen().snapshot().glasses)
        assertEquals(200, reopen().snapshot().savedInr)
        prefs["auth_user_id"] = "b"
        assertEquals(LifeState(today), reopen().snapshot())
    }

    @Test fun junkLegacyCountersBecomeEmpty() {
        prefs["hydration_glasses"] = "not a number"
        prefs["saved_total_inr"] = "-42"
        log.refresh()
        assertEquals("0", prefs["hydration_glasses"])
        assertEquals("0", prefs["saved_total_inr"])
    }

    @Test fun malformedLedgerIsNotOverwritten() {
        prefs["life_v1_a"] = "{broken"
        assertTrue(say("drank water").contains("couldn't update"))
        assertEquals("{broken", prefs["life_v1_a"])
        assertEquals(LifeState(today), log.snapshot())
    }

    @Test fun silentPreferenceFailureDoesNotReportSuccess() {
        val failed = LifeLedger({ k, d -> prefs[k] ?: d }, { _, _ -> }) { today }
        assertTrue(failed.water(1).contains("couldn't update"))
        assertEquals(0L, failed.revision.value)
    }

    @Test fun accountSwitchCannotDiscloseAnotherTask() {
        say("add task walk the dog")
        prefs["auth_user_id"] = "b"
        assertFalse(say("list my tasks").contains("dog"))
        say("add task pack lunch")
        prefs["auth_user_id"] = "a"
        assertEquals("walk the dog", say("list my tasks"))
    }

    @Test fun signOutMakesLifeDataUnavailable() {
        say("saved 250 rupees")
        prefs.remove("auth_user_id")
        assertTrue(say("how much have I saved").contains("Sign in"))
        assertEquals(LifeState(today), log.snapshot())
    }

    @Test fun manualAndVoiceHydrationShareStorage() {
        say("log 1 glass of water")
        log.water(1)
        say("drank water")
        assertEquals("3", prefs["hydration_glasses"])
        assertEquals(3, reopen().snapshot().glasses)
        assertEquals(37, rings()["r06"])
    }

    @Test fun queryDoesNotMutateWater() {
        say("log 2 glasses of water")
        val before = log.revision.value
        assertEquals("2 of 8 glasses today.", say("How much water today?"))
        assertEquals(before, log.revision.value)
    }

    @Test fun nativeWaterCommandsShareCount() {
        listOf(
            "पानी पिया", "জল খেলাম", "தண்ணீர் குடித்தேன்", "నీళ్లు తాగాను", "पाणी प्यायलो",
            "પાણી પીધું", "ನೀರು ಕುಡಿದೆ", "വെള്ളം കുടിച്ചു", "ਪਾਣੀ ਪੀਤਾ", "ପାଣି ପିଇଲି"
        ).forEach { say(it) }
        assertEquals(10, log.snapshot().glasses)
        assertEquals(100, rings()["r06"])
    }

    @Test fun noisyWakeAndCourtesyAreTrimmed() {
        say(" Hey Goldy,   Please   log one glass of water! ")
        say("paani piya")
        assertEquals(2, log.snapshot().glasses)
    }

    @Test fun waterCounterNeverUnderflows() {
        log.water(-1)
        assertEquals(0, log.snapshot().glasses)
    }

    @Test fun waterCounterStopsAtCapacity() {
        say("log 20 glasses of water")
        say("drank water")
        assertEquals(20, log.snapshot().glasses)
    }

    @Test fun waterRolloverIsLocalAndResetsTheLegacyKey() {
        say("drank water")
        today = LocalDate(2026, 12, 27)
        assertEquals("0 of 8 glasses today.", say("how much water today"))
        assertEquals("0", prefs["hydration_glasses"])
    }

    @Test fun savingsAndSkippedPurchaseAddToTheSameTotal() {
        say("saved 500 rupees")
        say("skipped coffee 250")
        assertEquals("750", prefs["saved_total_inr"])
        assertEquals(750, reopen().snapshot().savedInr)
        assertTrue(say("how much have I saved").contains("₹750"))
    }

    @Test fun groupedRupeesAreSupported() {
        say("saved ₹1,20,500")
        say("saved 1,000")
        assertEquals(121500, log.snapshot().savedInr)
    }

    @Test fun savingsAllowIndianScaleWords() {
        say("saved 1.5 lakh rupees")
        say("I saved twenty five thousand")
        assertEquals(175000, reopen().snapshot().savedInr)
    }

    @Test fun scaleWordsInsideTasksRemainLiteral() {
        say("add task plan one lakh budget")
        assertEquals("plan one lakh budget", say("list my tasks"))
        assertEquals(0, log.snapshot().savedInr)
    }

    @Test fun invalidAmountsAreNeverBooked() {
        listOf("-1", "0", "1.5", "3,4", "1,234,56", "9999999999999999999", "five dollars").forEach {
            assertFalse(LifeCommands.matches("saved $it"))
        }
        assertEquals(0, log.snapshot().savedInr)
    }

    @Test fun savingsOverflowIsRejected() {
        log.savings(Int.MAX_VALUE)
        say("saved 1 rupee")
        assertEquals(Int.MAX_VALUE, log.snapshot().savedInr)
        assertEquals(100, rings()["r03"])
    }

    @Test fun monthlySavingsResetAcrossYears() {
        say("saved 400")
        today = LocalDate(2027, 1, 1)
        say("how much have I saved")
        assertEquals("0", prefs["saved_total_inr"])
    }

    @Test fun savingsSurviveWeekBoundaryInSameMonth() {
        say("saved 400")
        today = LocalDate(2026, 12, 28)
        assertEquals(400, log.snapshot().savedInr)
    }

    @Test fun skippedPurchaseRecordsTheExplanationWithTheAmount() {
        val offer = OfferReminderItem("a", "Notebook", 320, 300, "Skipped", true)
        log.savings(offer.onlinePriceInr, offer)
        assertEquals(offer, reopen().snapshot().offers.single())
        assertEquals("320", prefs["saved_total_inr"])
    }

    @Test fun priceWatchAloneDoesNotCountAsSaving() {
        log.addOffer(OfferReminderItem("b", "Notebook", 320, 300, "Watch", false))
        assertEquals(0, reopen().snapshot().savedInr)
        assertEquals(1, reopen().snapshot().offers.size)
    }

    @Test fun newReaderGetsARealPageLogWithoutInventedBookLength() {
        say("read 15 pages")
        val book = reopen().snapshot().books.single()
        assertEquals(15, book.currentPage)
        assertEquals(0, book.totalPages)
    }

    @Test fun defaultReadingMatchesTheTenPageButton() {
        say("log reading")
        assertEquals(10, log.snapshot().pagesToday)
        assertEquals(100, rings()["r01"])
    }

    @Test fun pageCountClampsToTheActualEndOfBook() {
        log.addBook("Short story", 14)
        say("read 12 pages")
        val id = log.snapshot().books.single().id
        log.read(10, id)
        log.read(10, id)
        assertEquals(14, log.snapshot().books.single().currentPage)
        assertEquals(14, log.snapshot().pagesToday)
    }

    @Test fun voiceAdvancesTheFirstUnfinishedBook() {
        log.addBook("Earlier", 100)
        log.addBook("Newest", 2)
        say("read 2 pages")
        say("read 7 pages")
        assertEquals(listOf(2, 7), log.snapshot().books.map { it.currentPage })
    }

    @Test fun touchTargetsBookByIdAfterNewInsert() {
        log.addBook("Earlier", 100)
        val id = log.snapshot().books.single().id
        log.addBook("New", 200)
        log.read(10, id)
        assertEquals(listOf(0, 10), log.snapshot().books.map { it.currentPage })
    }

    @Test fun midnightResetsOnlyTodaysReadingGoal() {
        say("read 4 pages")
        today = LocalDate(2026, 12, 27)
        say("read 1 page")
        assertEquals(5, reopen().snapshot().books.single().currentPage)
        assertEquals(10, rings()["r01"])
    }

    @Test fun invalidBookInputDoesNotCreateFakeShelfItems() {
        log.addBook("", 50)
        log.addBook("Bad", -1)
        log.read(10001)
        log.read(4, "missing")
        assertTrue(log.snapshot().books.isEmpty())
    }

    @Test fun taskTitlesPreserveCaseAndScript() {
        say("Add Task Call सुधा")
        assertEquals("Call सुधा", reopen().snapshot().tasks.single().title)
        assertEquals("Call सुधा", say("list my tasks"))
    }

    @Test fun duplicatePendingTasksAreNotAddedTwice() {
        say("add task Buy groceries")
        say("add task buy groceries")
        assertEquals(1, log.snapshot().tasks.size)
    }

    @Test fun doneUsesTheFirstOpenTask() {
        say("add task buy groceries")
        say("add task wash clothes")
        say("mark task done")
        assertEquals("buy groceries", say("list my tasks"))
        assertEquals(50, rings()["r05"])
        say("mark task done")
        assertTrue(say("mark task done").contains("no open"))
        assertEquals(100, rings()["r05"])
    }

    @Test fun completedTaskCanBeReopenedFromTouch() {
        say("add task take a walk")
        say("mark task done")
        log.toggleTask(log.snapshot().tasks.first().id)
        assertEquals("take a walk", say("list tasks"))
    }

    @Test fun removingAMiddleTaskDoesNotAliasAnotherRow() {
        listOf("milk", "tea", "rice").forEach { log.addTask(it) }
        log.removeTask(log.snapshot().tasks[1].id)
        log.addTask("bread")
        assertEquals(3, log.snapshot().tasks.map { it.id }.distinct().size)
        assertFalse(say("list tasks").contains("tea"))
    }

    @Test fun privateTaskPayloadsAreRefusedBeforeSavingOrSpeaking() {
        listOf("OTP 123456", "PIN 1 2 3 4", "ओटीपी १२३४", "CVV 321", "__NAV__:theme:toggle", "tap pay").forEach {
            assertFalse(LifeCommands.matches("add task $it"))
            assertFalse(say("add task $it").contains(it))
        }
        assertTrue(log.snapshot().tasks.isEmpty())
    }

    @Test fun taskReadbackIsBounded() {
        repeat(8) { log.addTask("Task $it") }
        assertTrue(say("list tasks").contains("3 more"))
    }

    @Test fun repeatedGymCompletionOnlyAdvancesOneSplit() {
        say("completed gym")
        say("completed gym today")
        say("missed gym today")
        assertEquals(1, reopen().snapshot().completedThisWeek)
        assertEquals(1, reopen().snapshot().splitIndex)
        assertEquals(0, reopen().snapshot().missedThisWeek)
    }

    @Test fun missedWorkoutPreservesTheSplit() {
        say("completed gym")
        today = LocalDate(2026, 12, 27)
        repeat(2) { say("missed gym today") }
        assertEquals(1, reopen().snapshot().missedThisWeek)
        assertEquals(1, reopen().snapshot().splitIndex)
        assertEquals(1, reopen().snapshot().completedThisWeek)
    }

    @Test fun sameDayRecoveryUndoesAMissedWorkout() {
        say("missed gym today")
        say("completed gym")
        assertEquals(0, log.snapshot().missedThisWeek)
        assertTrue(log.snapshot().gymDoneToday)
    }

    @Test fun mondayResetsWeeklyCountButContinuesTrainingSplit() {
        say("completed gym")
        today = LocalDate(2026, 12, 28)
        assertEquals(0, log.snapshot().completedThisWeek)
        assertEquals(1, log.snapshot().splitIndex)
    }

    @Test fun calendarYearBoundaryDoesNotEndAWeekEarly() {
        today = LocalDate(2026, 12, 31)
        log.gym(true)
        today = LocalDate(2027, 1, 1)
        log.gym(true)
        assertEquals(2, reopen().snapshot().completedThisWeek)
    }

    @Test fun splitCyclesAcrossTheRealExerciseList() {
        repeat(ConsumerHelpers.WORKOUT_SPLITS.size) { index ->
            today = LocalDate(2027, 1, 1 + index)
            log.gym(true)
        }
        assertEquals(0, log.snapshot().splitIndex)
    }

    @Test fun lessonCanBeCompletedAndReopened() {
        val id = ConsumerHelpers.CURATED_SKILL_LESSONS.first().id
        log.toggleLesson(id)
        assertTrue(id in reopen().snapshot().lessons)
        assertTrue(rings().getValue("r04") > 0)
        log.toggleLesson(id)
        assertEquals(0, rings()["r04"])
    }

    @Test fun eventSurvivesLeavingGym() {
        val event = UpcomingLifeEvent("e1", "Finals", "2030-01-01", "exam", "Short session")
        log.addEvent(event)
        assertEquals(event, reopen().snapshot().events.single())
    }

    @Test fun focusMinutesAreActualDailyActivity() {
        repeat(5) { log.completeMinute() }
        assertEquals(20, rings()["r07"])
        today = LocalDate(2026, 12, 27)
        assertEquals(0, rings()["r07"])
    }

    @Test fun streakCountsActiveDatesAndResetsAfterAGap() {
        say("drank water")
        say("completed gym")
        assertEquals(1, log.snapshot().streak)
        today = LocalDate(2026, 12, 27)
        say("log reading")
        assertEquals(2, log.snapshot().streak)
        assertEquals(28, rings()["r08"])
        today = LocalDate(2026, 12, 29)
        assertEquals(0, log.snapshot().streak)
        say("drank water")
        assertEquals(1, log.snapshot().streak)
    }

    @Test fun independentGoalsPreventDivideByZero() {
        say("completed gym")
        say("saved 500")
        val profile = UserOnboardingProfile(workoutDaysTarget = 0, monthlySavingsGoalInr = -1)
        assertEquals(0, rings(profile)["r02"])
        assertEquals(0, rings(profile)["r03"])
    }

    @Test fun onboardingTargetsDriveActualProgress() {
        say("completed gym")
        say("saved 500")
        val profile = UserOnboardingProfile(workoutDaysTarget = 2, monthlySavingsGoalInr = 2000)
        assertEquals(50, rings(profile)["r02"])
        assertEquals(25, rings(profile)["r03"])
    }

    @Test fun unrelatedAndNegatedCommandsCannotMutateTheLedger() {
        listOf("", "do not log water", "did I read 20 pages", "drank water at a show", "open books", "read -15 pages").forEach {
            assertNull(LifeCommands.execute(it, log))
        }
        assertEquals(0L, log.revision.value)
    }

    @Test fun macroPreflightMakesNoWritesWhenTheLastStepIsSensitive() {
        val result = LocalCommands.handle("drank water and then tap Pay", { say(it) }) { error("Unexpected dispatch") }
        assertEquals(LocalCommands.BLOCKED, result)
        assertEquals(0, log.snapshot().glasses)
    }

    @Test fun aSafeMacroRunsEachActionExactlyOnce() {
        LocalCommands.handle("drank water and then read 12 pages", { say(it) }) { error("Unexpected dispatch") }
        assertEquals(1, log.snapshot().glasses)
        assertEquals(12, log.snapshot().pagesToday)
    }

    @Test fun warmLocalCommandLatencyWithInMemoryPreferences() {
        repeat(50) { say("read 1 page") }
        val elapsed = measureTime { repeat(1000) { say("read 1 page") } }
        assertEquals(1050, log.snapshot().pagesToday)
        println("Life read mutation (in-memory preferences) ${elapsed.inWholeNanoseconds / 1000} ns average")
        assertTrue(elapsed.inWholeNanoseconds / 1000 < 2_000_000)
    }
}
