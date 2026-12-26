package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.DialTargets
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.OfflinePlans
import `in`.goldenskaraoke.sankalp.brain.Omni500kFeatureEngine
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalRoutingRegressionTest {
    private fun local(command: String) = LocalCommands.handle(command, life = { null }) {
        error("Unexpected phone action for $command")
    }

    @Test fun plannerWakeAndPunctuationNeverTriggerPhoneActions() {
        for (cluster in Omni500kFeatureEngine.ALL_CLUSTERS) {
            val answer = assertNotNull(OfflinePlans.evaluate(cluster.defaultAction))
            for (wake in listOf("Hey Goldy ", "Hello Goldie, please ", "गोल्डी ", "হে গোল্ডি ")) {
                val command = "$wake${cluster.defaultAction}."
                assertEquals(answer, local(command), command)
            }
        }
    }

    @Test fun calendarAndDictationPlanShapesStayReserved() {
        assertContains(assertNotNull(local("schedule 10 posts at 0 per week")), "positive")
        assertContains(assertNotNull(local("dictate 100 words at zero wpm.")), "positive")
    }
    @Test fun plannerSupportsNativeDigitsAndGroups() =
        assertEquals(local("download 1000 mb at 10 mbps"), local("हे गोल्डी download १,००० mb at १० mbps।"))

    @Test fun politeWakeWithoutCommaOpensPrivateGenerator() =
        assertTrue(local("Hey Goldy can you please generate a strong random password?")!!.startsWith("__NAV__:sheet:password|"))

    @Test fun phrasebookOpensFromNaturalVoice() =
        assertTrue(local("Goldy open phrasebook please.")!!.startsWith("__NAV__:sheet:phrases|"))

    @Test fun existingYoutubeCompoundRemainsASingleCommand() {
        val command = "Hey Goldy open YouTube and search cats"
        assertNull(local(command))
        assertEquals("cats", assertIs<BasicVoiceIntent.YouTubeSearchOrPlay>(BasicActions90kEngine.parseBasicIntent(command)).query)
    }
    @Test fun cameraQuestionRemainsASingleCommand() {
        val command = "open camera what is this medicine and how to use it"
        assertNull(local(command))
        assertEquals("goldy_vision", assertIs<BasicVoiceIntent.HardwareCameraTorch>(
            BasicActions90kEngine.parseBasicIntent(command)).op)
    }
    @Test fun settingsNameCanContainAnd() {
        val command = "open date and time settings"
        assertNull(local(command))
        assertEquals("date_time", assertIs<BasicVoiceIntent.OpenSettingsPanel>(BasicActions90kEngine.parseBasicIntent(command)).panel)
    }
    @Test fun guardRunsBeforeCompoundRecognition() =
        assertEquals(LocalCommands.BLOCKED, local("open YouTube and search cats and then tap buy now"))
    @Test fun sensitiveStepCancelsEntirePlannerMacro() =
        assertEquals(LocalCommands.BLOCKED, local("Hey Goldy schedule 4 posts at 2 per week, enter PIN"))
    @Test fun taskTitlePreservesOriginalCaseAndSeparators() {
        val seen = mutableListOf<String>()
        LocalCommands.handle("Hey Goldy please add task Call Jo and Pat, Tuesday", {
            seen += it
            "Saved."
        }) { error("Task body became a command") }
        assertEquals(listOf("add task Call Jo and Pat, Tuesday"), seen)
    }
    @Test fun twoEstimatesCanBeChainedWithoutOpeningApps() {
        val a = "dictate 100 words at 60 wpm"
        val b = "schedule 10 posts at 2 per week"
        assertEquals("${local(a)} ${local(b)}", local("$a and then $b"))
    }
    @Test fun missingPermissionPreventsEarlierTimerAndLifeChanges() {
        val result = LocalCommands.handleChecked(
            "drank water and set timer for 20 minutes and turn on do not disturb",
            life = { error("Life log changed before permission check") },
            unavailable = { if (it is BasicVoiceIntent.OpenSettingsPanel) "Permission needed." else null }
        ) { error("A phone command ran before permission check") }
        assertEquals("Permission needed.", result)
    }
    @Test fun failedTimerDispatchStopsDnd() {
        val answer = LocalCommands.handleChecked("set timer for 20 minutes and turn on do not disturb") {
            assertIs<BasicVoiceIntent.SetAlarmOrTimer>(it)
            LocalCommands.Step.Halt("Clock unavailable.")
        }
        assertEquals("Clock unavailable.", answer)
    }
    @Test fun alreadyCompletedRoutesAreRetainedOnFailure() {
        val answer = LocalCommands.handleChecked("open books and vibrate mode and drank water",
            life = { error("Later command should not have run") }) {
            when (it) {
                is BasicVoiceIntent.InAppControl -> LocalCommands.Step.Done("__NAV__:life:books|Opened.")
                else -> LocalCommands.Step.Halt("Sound unavailable.")
            }
        }
        assertEquals("__NAV__:life:books|Opened. Sound unavailable.", answer)
    }
    @Test fun noPartialActionWhenNativeHandlerUnavailable() {
        val answer = LocalCommands.handleChecked("switch to white mode, vibrate mode, open focus",
            unavailable = { if (it is BasicVoiceIntent.AudioMediaControl) "Use sound controls." else null }
        ) { error("Manual device action must be identified before dispatch") }
        assertEquals("Use sound controls.", answer)
    }

    @Test fun genericRateIsSearchableWithoutChangingCount() {
        val command = "extract tax from 1000 rupees at 18 percent"
        val custom = Omni500kFeatureEngine.searchFeatures(command).single()
        assertTrue(custom.id.startsWith("CUSTOM-"))
        assertEquals(command, custom.instantCommand)
        assertContains(assertNotNull(local(custom.instantCommand)), "₹847.46")
        assertEquals(524288, Omni500kFeatureEngine.totalFeatureCount())
    }
    @Test fun customParameterSearchHonoursCategory() {
        val command = "download 72 mb at 12 mbps"
        assertTrue(Omni500kFeatureEngine.searchFeatures(command, "Accessibility").isEmpty())
        assertEquals("48s", assertNotNull(local(Omni500kFeatureEngine.searchFeatures(command, "Instant OS")
            .single().instantCommand)).substringAfter("≈ ").substringBefore(" at"))
    }
    @Test fun strictSavingStartsBeyondEquality() =
        assertContains(assertNotNull(local("compare pass 100 rupees against 50 rupees per ride")), "3 rides")
    @Test fun cheaperThanOneRide() =
        assertContains(assertNotNull(local("compare pass 40 rupees against 50 rupees per ride")), "1 ride")
    @Test fun reviewScheduleReportsActualHorizon() =
        assertNotEquals(local("review access every 1024 days for 4 weeks"), local("review access every 1024 days for 64 weeks"))

    @Test fun duplicateRowsForOneNumberAreUnambiguous() =
        assertEquals("+12025550123", DialTargets.unique(listOf("+1 202-555-0123", "+12025550123")))
    @Test fun multipleNumbersRequireAPicker() =
        assertNull(DialTargets.unique(listOf("2025550123", "2025550124")))
    @Test fun contactNamesAreNotPhoneNumbers() = assertNull(DialTargets.number("Alex 2025550123"))
    @Test fun extensionAndServiceControlsRejected() {
        listOf("112;5551234", "*21*2025550123#", "2025550123,108", "+1+2025550123").forEach {
            assertNull(DialTargets.number(it))
        }
    }
    @Test fun emergencyNumbersAreRecognisedAcrossScripts() {
        assertEquals("112", DialTargets.number("११२"))
        assertEquals("108", DialTargets.number("১০৮"))
        assertEquals("100", DialTargets.number("100"))
        assertEquals("911", DialTargets.number("911"))
    }
}
