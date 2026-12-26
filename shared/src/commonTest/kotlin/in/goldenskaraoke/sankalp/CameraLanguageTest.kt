package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class CameraLanguageTest {
    private fun parse(text: String) = BasicActions90kEngine.parseBasicIntent(EverydaySpeech.canonical(text))

    @Test fun signAndLabelReadingUseTheLiveView() {
        for (phrase in listOf("Read this sign", "What does the sign say?", "translate this label",
            "read that menu aloud", "read this road sign", "what is written on this board",
            "ye board padho", "इस बोर्ड पर क्या लिखा है", "এই সাইনবোর্ডটা পড়ো", "இந்த பலகையைப் படி",
            "ఈ బోర్డు చదువు", "हा फलक वाच", "આ બોર્ડ વાંચો", "ಈ ಫಲಕ ಓದಿ", "ഈ ബോർഡ് വായിക്കൂ",
            "ਇਹ ਬੋਰਡ ਪੜ੍ਹੋ", "ଏହି ବୋର୍ଡ ପଢ଼", "یہ بورڈ پڑھو")) {
            val raw = "Hey Goldy, $phrase"
            assertTrue(BasicActions90kEngine.isContextQuestion(raw), phrase)
            val action = assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(raw), phrase)
            assertEquals("goldy_vision", action.op, phrase)
            assertFalse(action.question.contains("hey goldy", true), phrase)
        }
    }

    @Test fun indianSceneQuestionsCarryTheQuestionWithoutTheWake() {
        for (request in listOf("क्या नज़र आ रहा है", "यह क्या है", "কী দেখছো", "এটা কী", "என்ன தெரிகிறது",
            "ఏం కనిపిస్తోంది", "काय दिसत आहे", "શું દેખાય છે", "ಏನು ಕಾಣುತ್ತಿದೆ", "എന്താണ് കാണുന്നത്",
            "ਕੀ ਦਿਖ ਰਿਹਾ ਹੈ", "କଣ ଦେଖାଯାଉଛି", "کیا نظر آ رہا ہے", "yeh kya hai")) {
            val intent = assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse("Hey Goldy, $request?"), request)
            assertEquals("goldy_vision", intent.op)
            assertEquals(request, intent.question)
        }
    }

    @Test fun shortFollowUpsAreNotStandaloneCameraCommands() {
        for (text in listOf("What about now?", "and now", "ab kya dikh raha hai", "अब क्या दिख रहा है",
            "এখন কী দেখছো", "இப்போது என்ன தெரிகிறது", "ఇప్పుడు ఏం కనిపిస్తోంది")) {
            val spoken = "Hey Goldy, $text"
            assertEquals("What do you see now?", BasicActions90kEngine.cameraFollowUp(spoken), text)
            assertFalse(parse(spoken) is BasicVoiceIntent.HardwareCameraTorch, text)
        }
    }

    @Test fun preserveOrdinaryPhotosAndUserSelectedFallback() {
        for (text in listOf("Hey Goldy, open camera", "कैमरा खोलो", "ক্যামেরা খোলো", "camera kholo")) {
            assertEquals("native_camera", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(text)).op)
        }
        for (text in listOf("open live view", "Hey Goldy, open Goldy live view", "live view kholo", "লাইভ ভিউ খোলো")) {
            assertEquals("live_view", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(text)).op, text)
        }
        assertEquals("read_screen", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(parse("read this page")).mode)
        assertEquals("Read this book page.", BasicActions90kEngine.cameraFollowUp("read this page"))
    }

    @Test fun bookRequestsStayOnTheReviewPath() {
        for (text in listOf("read this book page", "kitab ka panna padho", "किताब का पन्ना पढ़ो",
            "বইয়ের পাতা পড়ো", "புத்தகப் பக்கத்தைப் படி", "పుస్తకం పేజీ చదువు")) {
            val action = assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(text), text)
            assertEquals("Read this book page.", action.question)
            assertNull(BasicActions90kEngine.cameraFollowUp(text))
        }
    }

    @Test fun noUnrelatedActionOpensCameraOrSharesAFrame() {
        for (text in listOf("why does this sign say stop", "read this sign in my spreadsheet",
            "what do you see in a dream", "type read this sign", "note what about now",
            "please do not read this label", "what about now and tap Pay", "go home", "open camera then tap Pay",
            "tell me my OTP 123456", "don't open live view", "Goldy stop")) {
            assertNull(BasicActions90kEngine.cameraFollowUp(text), text)
            assertFalse(parse(text) is BasicVoiceIntent.HardwareCameraTorch, text)
        }
    }

    @Test fun cameraMacrosStillStopBeforePrivateActions() {
        for (suffix in listOf(" and click checkout", ", type OTP 1234", " and tap Pay")) {
            assertEquals(LocalCommands.BLOCKED, LocalCommands.handle("read this sign$suffix") { error("Unexpected side effect") })
        }
        assertEquals("__STOP__", LocalCommands.handle("Goldy stop, read this sign") { error("Unexpected side effect") })
    }
}
