package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class WakeConversationTest {
    private fun route(text: String, owner: Boolean = true, echo: Boolean = false, follow: Boolean = false) =
        HandsFreePolicy.route(text, owner, echo, dictating = false, followUp = follow, callActive = false)

    @Test fun nativeAndMixedStandaloneWake() {
        val greetings = listOf("Hey, Goldy!", "हे गोल्डी।", "হেই গোল্ডি", "ஹே கோல்டீ", "హే గోల్డీ", "ಹೇ ಗೋಲ್ಡೀ",
            "હાય ગોલ્ડી", "ਹੈਲੋ ਗੋਲਡੀ", "ഹേ ഗോൾഡീ", "ହେ ଗୋଲ୍ଡୀ", "hey गोल्डी", "হে goldy", "ہیلو گولڈی؟", "हॅलो गोल्डी")
        for (text in greetings) {
            assertEquals(HandsFreePolicy.Route.WAKE, route(text), text)
            assertEquals(HandsFreePolicy.Route.IGNORE, route(text, owner = false))
            assertEquals(HandsFreePolicy.Route.IGNORE, route(text, echo = true))
        }
    }

    @Test fun verifiedFollowUpAndCombinedCommands() {
        for (request in listOf("time batao", "এখন কটা বাজে", "what do you see", "क्या दिख रहा है")) {
            assertEquals(HandsFreePolicy.Route.IGNORE, route(request))
            assertEquals(HandsFreePolicy.Route.COMMAND, route(request, follow = true))
            assertEquals(HandsFreePolicy.Route.COMMAND, route("Hey Goldy, $request"))
            assertEquals(HandsFreePolicy.Route.IGNORE, route(request, owner = false, follow = true))
        }
    }

    @Test fun nativeStopInterruptsEvenDuringPlayback() {
        for (text in listOf("Goldy stop", "गोल्डी रुक जाओ", "গোল্ডি থামুন", "கோல்டி நிறுத்துங்கள்",
            "గోల్డీ ఆపండి", "ಗೋಲ್ಡಿ ನಿಲ್ಲಿಸಿ", "گولڈی رک جاؤ", "ਗੋਲਡੀ ਰੁਕ ਜਾਓ", "Goldy bas karo")) {
            assertEquals(HandsFreePolicy.Route.STOP, route(text, echo = true), text)
        }
    }

    @Test fun sceneRequestsGoToVisionOnly() {
        for (text in listOf("what do you see", "describe the scene", "what am I looking at",
            "kya dikh raha hai", "क्या दिख रहा है", "কী দেখতে পাচ্ছ")) {
            assertEquals("goldy_vision", assertIs<BasicVoiceIntent.HardwareCameraTorch>(
                BasicActions90kEngine.parseBasicIntent("hey goldy $text"), text).op)
        }
        assertFalse(BasicActions90kEngine.parseBasicIntent("type what do you see") is BasicVoiceIntent.HardwareCameraTorch)
    }

    @Test fun audioHysteresisAndPauseTiming() {
        assertTrue(HandsFreePolicy.voiceThreshold(55.0, false) < 190)
        for (level in listOf(0.0, 65.0, 200.0, 780.0)) {
            assertTrue(HandsFreePolicy.voiceThreshold(level, false) > HandsFreePolicy.voiceThreshold(level, true))
        }
        assertEquals(6, HandsFreePolicy.endSilenceFrames(false, false))
        assertEquals(8, HandsFreePolicy.endSilenceFrames(false, true))
        assertEquals(11, HandsFreePolicy.endSilenceFrames(true, false))
        assertEquals(420L, HandsFreePolicy.COOLDOWN_MS)
    }

    @Test fun acknowledgementCannotInterruptTheNextUtterance() {
        assertTrue(HandsFreePolicy.canChime(20,20,false))
        assertFalse(HandsFreePolicy.canChime(20,21,false))
        assertFalse(HandsFreePolicy.canChime(20,20,true))
    }
}
