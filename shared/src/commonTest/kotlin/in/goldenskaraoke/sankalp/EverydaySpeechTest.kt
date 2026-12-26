package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.EverydaySpeech
import `in`.goldenskaraoke.sankalp.brain.LifeCommands
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EverydaySpeechTest {
    private fun basic(text: String) = BasicActions90kEngine.parseBasicIntent(EverydaySpeech.canonical(text))

    private fun unchanged(vararg utterances: String) {
        for (text in utterances) assertEquals(text, EverydaySpeech.canonical(text), text)
    }

    @Test fun simpleTimeQuestionsUseTheDeviceClock() {
        val cases = listOf(
            "हे गोल्डी, अभी कितने बजे हैं?", "Hey Goldy, zara time bata do!", "Can you tell me what time it is?",
            "এখন কটা বাজে", "இப்போ மணி என்ன", "ఇప్పుడు సమయం ఎంత", "आता किती वाजले", "અત્યારે કેટલા વાગ્યા",
            "ಈಗ ಸಮಯ ಎಷ್ಟು", "ഇപ്പോൾ സമയം എത്രയായി", "ਹੁਣ ਕਿੰਨੇ ਵਜੇ ਹਨ", "ଏବେ କେତେ ବାଜିଲା", "ابھی کیا وقت ہے"
        )
        for (text in cases) assertEquals(BasicVoiceIntent.ReadDeviceStatus("time"), basic(text), text)
    }

    @Test fun dateAndBatteryAreLocalLookups() {
        assertEquals(BasicVoiceIntent.ReadDeviceStatus("date"), basic("आज की तारीख बताओ"))
        assertEquals(BasicVoiceIntent.ReadDeviceStatus("date"), basic("aaj kya tareekh hai"))
        assertEquals(BasicVoiceIntent.ReadDeviceStatus("battery"), basic("ফোনে কত চার্জ আছে"))
        assertEquals(BasicVoiceIntent.ReadDeviceStatus("battery"), basic("How much charge is left?"))
    }

    @Test fun torchDirectionsStayDistinct() {
        for (text in listOf("टॉर्च जला दो", "torch jalao", "টর্চ জ্বালিয়ে দাও", "ಟಾರ್ಚ್ ಆನ್ ಮಾಡಿ",
            "Hey Goldy, could you please switch on the torch for me?")) {
            assertEquals(BasicVoiceIntent.HardwareCameraTorch("torch_on"), basic(text), text)
        }
        for (text in listOf("टॉर्च बुझाओ", "torch band kar do", "టార్చ్ ఆఫ్ చెయ్యి", "ടോർച്ച് ഓഫാക്കൂ",
            "Turn my flashlight off")) {
            assertEquals(BasicVoiceIntent.HardwareCameraTorch("torch_off"), basic(text), text)
        }
    }

    @Test fun plainPhotoRequestsAlwaysOpenTheSystemCamera() {
        for (text in listOf("camera kholo", "camera खोलो", "ক্যামেরা চালু করো", "கேமரா ஓபன் பண்ணு",
            "Get my camera ready", "હે ગોલ્ડી, કેમેરો ખોલો")) {
            assertEquals(BasicVoiceIntent.HardwareCameraTorch("native_camera"), basic(text), text)
        }
        unchanged("Open camera what is this product", "scan this page", "read this product label")
    }

    @Test fun readingScreenAndExplainingSentenceStaySeparate() {
        for (text in listOf("screen padh ke sunao", "स्क्रीन पर क्या लिखा है", "स्क्रीन वाचून दाखव",
            "Read my screen aloud")) {
            assertEquals("read_screen", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(basic(text)).mode)
        }
        for (text in listOf("ये लाइन समझाओ", "Explain this line on Kindle", "এই বাক্যটা বুঝিয়ে দাও",
            "ఈ వాక్యం అర్థం చెప్పు")) {
            assertEquals("explain_sentence", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(basic(text)).mode)
        }
        unchanged("I can't understand this sentence: Books are doors", "What does this mean?")
    }

    @Test fun studyCommandsUseTheExistingFocusTimer() {
        for (text in listOf("padhai ka timer lagao", "पढ़ाई का टाइमर लगाओ", "Start a study session")) {
            assertEquals("start focus", EverydaySpeech.canonical(text))
            assertTrue(LifeCommands.matches(EverydaySpeech.canonical(text)))
        }
        assertEquals("pause focus", EverydaySpeech.canonical("Pause my study timer"))
        assertTrue(LifeCommands.matches(EverydaySpeech.canonical("पढ़ाई का टाइमर रोक दो")))
    }

    @Test fun timedStudyAcceptsOnlySupportedDurations() {
        for (minutes in 1..180) {
            val phrase = EverydaySpeech.canonical("study for $minutes minutes")
            assertEquals("start focus for $minutes minutes", phrase)
            assertTrue(LifeCommands.matches(phrase))
        }
        assertEquals("start focus for 25 minutes", EverydaySpeech.canonical("२५ मिनट पढ़ाई शुरू करो"))
        assertEquals("start focus for 30 minutes", EverydaySpeech.canonical("30 minute ka focus timer lagao"))
        unchanged("study for 0 minutes", "study for 181 minutes", "study for 0001 minutes",
            "study for -2 minutes", "focus for 2.5 minutes", "study for 30 minutes and open camera")
    }

    @Test fun everydayTasksReachTheTaskList() {
        for (text in listOf("aaj kya karna hai", "आज क्या करना है", "నా పనులు చూపించు",
            "show my to-do list", "ਮੇਰੇ ਕੰਮ ਦਿਖਾਓ", "ମୋ କାମ ଦେଖାଅ")) {
            val request = EverydaySpeech.canonical(text)
            assertEquals("list my tasks", request)
            assertTrue(LifeCommands.matches(request))
        }
    }

    @Test fun navigationDoesNotDialAnyone() {
        assertEquals(BasicVoiceIntent.SystemGlobal("home"), basic("home screen pe le chalo"))
        assertEquals("family", assertIs<BasicVoiceIntent.InAppControl>(basic("show my family")).routeOrOp)
        assertEquals("life:books", assertIs<BasicVoiceIntent.InAppControl>(basic("show my reading list")).routeOrOp)
        val card = EverydaySpeech.canonical("इमरजेंसी कार्ड खोलो")
        assertEquals("open emergency card", card)
        assertTrue(LocalCommands.handle(card) { error("Must not dial") }!!.startsWith("__NAV__:sheet:travel|"))
        unchanged("call 112", "dial 108", "call my family", "open emergency card and dial 100")
    }

    @Test fun quotedNegatedAndLiteralRequestsStayLiteral() {
        unchanged("don't start my study timer", "do not read my screen", "torch mat jalao",
            "अभी कैमरा मत खोलो", "Message Dad: time batao", "add task camera kholo", "type read my screen",
            "How do I turn on the torch?", "\"torch band karo\"", "  Read my SCREEN and type it  ",
            "open home loan", "show my family photos", "!!!", "", " ".repeat(2000))
    }

    @Test fun neverRemoveProtectedTermsOrMacroDelimiters() {
        for (text in listOf("time batao", "turn on the torch", "camera kholo", "read my screen",
            "start a study timer", "show my tasks", "explain this line on kindle")) {
            for (secret in listOf("tap pay", "type OTP 1234", "enter PIN", "CVV 123", "place order",
                "भुगतान", "পেমেন্ট", "checkout", "Goldy stop")) {
                unchanged("$text and $secret", "$secret, $text", "$text, $secret", "$text and then $secret")
            }
        }
        val dangerous = EverydaySpeech.canonical("Show my tasks and then tap Pay")
        assertEquals(LocalCommands.BLOCKED, LocalCommands.handle(dangerous) { error("Payment must stop") })
    }

    @Test fun preservesEmergencyStopAsSpoken() {
        for (text in listOf("Goldy stop", "Hey Goldy, stop it!", "रुको", "থামো", "நிறுத்து")) {
            unchanged(text)
            assertEquals(BasicVoiceIntent.EmergencyStop, basic(text))
        }
    }
}
