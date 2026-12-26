package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.network.VoiceTool
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.*

class MoreGoalRoutinesTest {
    private val original = goalRoutines().take(210)
    private val additions = moreGoalRoutines(original.size)
    private val all = original + additions

    @Test fun appendPreservesTheOriginalIdentifiersAndDestinations() {
        assertEquals(210, original.size)
        assertEquals("read one chapter", original.first().trigger)
        assertEquals("plan a follow up post", original.last().trigger)
        assertEquals(210, additions.size)
        assertEquals((0..419).toList(), all.map { it.ordinal })
        val destinations = original.associate { it.goal to it.route }
        assertEquals(7, destinations.size)
        assertEquals(destinations, additions.associate { it.goal to it.route })
        for ((goal, route) in destinations) {
            assertEquals(30, additions.count { it.goal == goal && it.route == route }, goal)
            assertEquals(route, ReminderPolicy.destination(route))
        }
    }

    @Test fun callerControlsOnlyTheOrdinalOffset() {
        val shifted = moreGoalRoutines(500)
        assertEquals(additions, shifted.mapIndexed { index, routine -> routine.copy(ordinal = index + 210) })
        assertEquals((500..709).toList(), shifted.map { it.ordinal })
        assertFailsWith<IllegalArgumentException> { moreGoalRoutines(-1) }
        assertFailsWith<IllegalArgumentException> { moreGoalRoutines(Int.MAX_VALUE) }
    }

    @Test fun noDuplicateSpeechTitleOrInstructionsEvenWithPunctuationRemoved() {
        val separator = Regex("[^a-z0-9]+")
        fun normalized(value: String) = value.lowercase().replace(separator, "")
        for (field in listOf(all.map { it.title }, all.map { it.trigger }, all.map { it.instruction })) {
            val seen = mutableSetOf<String>()
            field.forEach { assertTrue(seen.add(normalized(it)), it) }
        }
    }

    @Test fun eachNewActivityHasThreeSpecificChecklistSteps() {
        val seen = mutableSetOf<String>()
        for (activity in additions) {
            assertTrue(activity.title.length in 1..32, activity.title)
            assertTrue(activity.instruction.endsWith('.'), activity.instruction)
            val steps = activity.instruction.removeSuffix(".").split(". ")
            assertEquals(3, steps.size, activity.title)
            for (step in steps) {
                assertTrue(step.isNotBlank() && step == step.trim(), activity.title)
                assertTrue(seen.add(step.lowercase()), step)
            }
            assertEquals(steps.map { "$it." }, CoachAction(activity, CoachTool.Checklist).steps.take(3))
        }
    }

    @Test fun bareActivityNamesDoNotTriggerOtherPhoneActions() {
        for (activity in additions) {
            val text = activity.trigger
            assertFalse(text.contains(" and ", ignoreCase = true) || ',' in text, text)
            assertFalse(BasicActions90kEngine.isEmergencyStop(text), text)
            assertFalse(BasicActions90kEngine.isContextQuestion(text), text)
            assertFalse(CommandSafety.isSensitiveLabel(text), text)
            assertFalse(CommandSafety.blocksCommand(text), text)
            assertEquals(text, EverydaySpeech.canonical(text), text)
            assertFalse(LifeCommands.matches(text), text)
            assertNull(BasicActions90kEngine.parseBasicIntent(text), text)
            assertNull(LocalCommands.handle(text, life = { null }) { error("Unexpected action for $text") }, text)
        }
    }

    @Test fun spokenRemindersResolveToTheRightBodyWithoutTouchingThePhone() {
        val index = all.associateBy { it.trigger.lowercase() }
        val now = Instant.parse("2027-01-04T00:00:00Z")
        val ids = mutableSetOf<Int>()
        for (routine in all) {
            val desired = EverydayScenarios.Scenario(routine, 4, 18 * 60 + 15)
            val parsed = assertNotNull(ScenarioSpeech.parse(desired.trigger, index), desired.trigger)
            assertEquals(desired, parsed, desired.trigger)
            assertEquals(parsed, ScenarioSpeech.parse("remind me on Friday at 6:15 pm to " + routine.trigger, index))
            val reminder = assertNotNull(EverydayScenarios.plan(parsed, now, TimeZone.UTC))
            assertTrue(ids.add(reminder.id), routine.trigger)
            assertEquals(routine.title, reminder.title)
            assertEquals(routine.instruction, reminder.body)
            val reply = EverydayScenarios.schedule(reminder, parsed.time) { it == reminder }
            assertTrue(reply.startsWith(LocalCommands.NAV + routine.route + "|"), routine.trigger)
        }
    }

    @Test fun everyNewToolPromptPassesTheWorkerPrivacyGate() {
        val spoken = mutableSetOf<String>()
        for (routine in additions) {
            for (tool in CoachTool.entries) {
                val action = CoachAction(routine, tool)
                assertTrue(spoken.add(action.speech.lowercase()), action.speech)
                assertTrue(action.prompt.length <= VoiceToolContract.INPUT_LIMIT, action.speech)
                assertTrue(VoiceToolContract.safe(action.prompt), action.speech)
                assertFalse(BasicActions90kEngine.isEmergencyStop(action.speech), action.speech)
                assertFalse(CommandSafety.blocksCommand(action.speech), action.speech)
            }
            val example = CoachAction(routine, CoachTool.Guide)
            assertNotNull(VoiceToolContract.textBody(VoiceTool.Plan, "en-IN", example.prompt), example.speech)
        }
        assertEquals(additions.size * CoachTool.entries.size, spoken.size)
    }

    @Test fun aSensitiveSuffixCannotLaunchAToolOrScheduleAnAlert() {
        for (routine in additions.distinctBy { it.route }) {
            val command = CoachAction(routine, CoachTool.Guide).speech
            val schedule = EverydayScenarios.Scenario(routine, 2, 590).trigger
            for (prefix in listOf(command, schedule)) {
                for (suffix in listOf(" and tap Pay", ", type the OTP 123456", " and then click Checkout")) {
                    val answer = LocalCommands.handle(prefix + suffix, life = { error("Unexpected change") }) {
                        error("Unexpected phone action")
                    }
                    assertEquals(LocalCommands.BLOCKED, answer)
                }
            }
        }
    }
}
