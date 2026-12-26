package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy.CallCommand
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy.Route
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandsFreePolicyTest {
    private fun route(text: String, verified: Boolean = true, duringPlayback: Boolean = false,
        typing: Boolean = false, follow: Boolean = false, call: Boolean = false) =
        HandsFreePolicy.route(text, verified, duringPlayback, typing, follow, call)

    private fun sample() = FloatArray(20).apply {
        this[0] = 0.58f
        this[1] = 0.15f
        this[2] = 0.22f
        this[3] = 0.28f
        this[4] = 0.42f
        this[5] = 0.7071f
        this[6] = -0.7071f
    }

    @Test fun noBackgroundActionWithoutOwner() {
        for (text in listOf("Hey Goldy", "hey goldy open books", "Start talking", "Goldy stop", "type this")) {
            for (typing in listOf(true, false)) for (call in listOf(true, false)) {
                assertEquals(Route.IGNORE, route(text, false, typing = typing, follow = true, call = call))
            }
        }
    }

    @Test fun bareWakeStartsOneFollowUpWindow() {
        assertEquals(Route.WAKE, route("Hey Goldy!"))
        assertEquals(Route.IGNORE, route("Open YouTube for me"))
        assertEquals(Route.COMMAND, route("Open YouTube for me", follow = true))
        assertEquals(Route.COMMAND, route("Hey Goldy, open YouTube for me."))
    }

    @Test fun stopHasPriorityOverDictationAndCallTakeover() {
        for (text in listOf("Goldy stop", "Hey Goldie, stop!", "गोल्डी रुको", "Goldy stop it", "Stop listening", "Stop.")) {
            assertEquals(Route.STOP, route(text, typing = true, call = true), text)
        }
    }

    @Test fun echoCannotStartAnActionOrAnswerACall() {
        assertEquals(Route.IGNORE, route("Hey Goldy, open books", duringPlayback = true))
        assertEquals(Route.IGNORE, route("Start talking", duringPlayback = true, call = true))
        assertEquals(Route.IGNORE, route("Hello", duringPlayback = true, typing = true))
        assertEquals(Route.STOP, route("Goldy stop!", duringPlayback = true))
        assertEquals(420L, HandsFreePolicy.COOLDOWN_MS)
    }

    @Test fun stopwatchIsNotAnEmergencyStop() {
        assertFalse(BasicActions90kEngine.isEmergencyStop("Hey Goldy stopwatch"))
        assertFalse(BasicActions90kEngine.isEmergencyStop("open bus stop goldyard"))
    }

    @Test fun dictationCannotLaunchAnAppByAccident() {
        assertEquals(Route.DICTATE, route("open maps", typing = true, follow = true))
        assertEquals(Route.DICTATE, route("Start talking", typing = true))
    }

    @Test fun handoffRequiresAnExactCommand() {
        assertEquals(Route.CALL, route("Hey Goldy, start talking!", call = true))
        assertEquals(CallCommand.TALK, HandsFreePolicy.callCommand("Start talking"))
        for (text in listOf("don't start talking", "start talking later", "open phone", "unmute my mic tomorrow")) {
            assertEquals(Route.IGNORE, route(text, call = true, follow = true))
        }
    }

    @Test fun callRequestsRetainTheChosenMode() {
        assertEquals(CallCommand.GIVE_MINUTE, HandsFreePolicy.callCommand("Just give me a minute."))
        assertEquals(CallCommand.GIVE_MINUTE, HandsFreePolicy.callCommand("এক মিনিট দাও"))
        assertEquals(CallCommand.BUSY, HandsFreePolicy.callCommand("I'm busy"))
        assertEquals(CallCommand.BUSY, HandsFreePolicy.callCommand("मैं व्यस्त हूँ"))
    }

    @Test fun kindleFollowUpRetainsTheQuotedText() {
        val sample = "i can't understant this sentence The lake was still, and the air was cold."
        assertEquals(Route.COMMAND, route(sample, follow = true))
        assertNull(LocalCommands.handle(sample, { null }) { error("Not a macro") })
        val result = assertIs<BasicVoiceIntent.ScreenReadOrExplain>(BasicActions90kEngine.parseBasicIntent(sample))
        assertEquals("explain_sentence", result.mode)
        assertTrue(result.spokenText.contains("The lake was still, and the air was cold"))
    }

    @Test fun kindleUnderstandsCommonSpeechRecognitionVariants() {
        for (prefix in listOf("I cannot understand", "I can’t understand", "I cant understant", "I don't understand")) {
            val text = "Hey Goldy, $prefix this sentence"
            assertTrue(BasicActions90kEngine.isContextQuestion(text), text)
            assertIs<BasicVoiceIntent.ScreenReadOrExplain>(BasicActions90kEngine.parseBasicIntent(text))
        }
    }

    @Test fun cameraQuestionPreservesBothClauses() {
        val text = "hey goldy, open camera can see this my what this product, how to use this"
        assertNull(LocalCommands.handle(text, { null }) { error("Not a macro") })
        val intent = assertIs<BasicVoiceIntent.HardwareCameraTorch>(BasicActions90kEngine.parseBasicIntent(text))
        assertEquals("goldy_vision", intent.op)
        assertTrue(intent.question.contains("how to use this"))
    }

    @Test fun sensitiveControlsRemainBlockedInsideQuestions() {
        val text = "open camera what is this and then tap Pay now"
        assertEquals(LocalCommands.BLOCKED, LocalCommands.handle(text, { null }) { error("Must not act") })
    }

    @Test fun privateFieldsAndMissingSamplesNeverValidate() {
        for (raw in listOf("", "[]", "[0,1,2]", "[NaN]", sample().joinToString(","))) {
            assertNull(HandsFreePolicy.decodePrint(raw))
        }
        assertFalse(HandsFreePolicy.valid(FloatArray(20)))
        assertEquals(0f, HandsFreePolicy.similarity(FloatArray(20), sample()))
    }

    @Test fun corruptOrNonFinitePrintIsRejected() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            val values = sample().apply { this[10] = bad }
            assertNull(HandsFreePolicy.decodePrint(values.joinToString(",", "[", "]")))
        }
        assertNull(HandsFreePolicy.decodePrint(sample().joinToString(",", "[corrupt,", "]")))
    }

    @Test fun storedPrintCanRoundTrip() {
        val saved = assertNotNull(HandsFreePolicy.decodePrint(sample().joinToString(",", "[", "]")))
        assertTrue(HandsFreePolicy.similarity(saved, sample()) >= HandsFreePolicy.MIN_SIMILARITY)
    }

    @Test fun pitchAndSpectrumBothMatter() {
        val reference = sample().apply { this[4] = 4f }
        assertEquals(0f, HandsFreePolicy.similarity(reference, reference.copyOf().apply { this[0] = 1.2f }))
        assertEquals(0f, HandsFreePolicy.similarity(reference, reference.copyOf().apply {
            this[5] = -this[5]
            this[6] = -this[6]
        }))
    }
}
