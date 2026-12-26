package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.BixbySkydiveBrain
import `in`.goldenskaraoke.sankalp.brain.Touchless40kRegistry
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
import `in`.goldenskaraoke.sankalp.network.bytesToBase64
import `in`.goldenskaraoke.sankalp.catalog.Catalog440
import `in`.goldenskaraoke.sankalp.engine.FrameDeltaGate
import `in`.goldenskaraoke.sankalp.engine.PhoneticWordResolver
import `in`.goldenskaraoke.sankalp.engine.ViewportWord
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.IndicLanguage
import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.model.TrackRing
import `in`.goldenskaraoke.sankalp.platform.encodeUrlParam
import `in`.goldenskaraoke.sankalp.platform.normalizeWhatsAppDigits
import `in`.goldenskaraoke.sankalp.workflow.Catalog1040
import `in`.goldenskaraoke.sankalp.workflow.ViewportSentenceExtractor
import `in`.goldenskaraoke.sankalp.workflow.WorkflowEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SankalpCoreTest {
    @Test fun birthdayRejectsImpossibleCalendarDays() {
        for (dob in listOf("2025-02-29", "1999-04-31", "", "2035-01-01"))
            assertEquals(-1, ConsumerHelpers.calculateAge(dob, 2026, 12, 26))
    }

    @Test fun birthdayBoundaryUsesTheProvidedDay() {
        assertEquals(25, ConsumerHelpers.calculateAge("2000-12-26", 2026, 12, 25))
        assertEquals(26, ConsumerHelpers.calculateAge("2000-12-26", 2026, 12, 26))
        assertEquals(0, ConsumerHelpers.calculateAge("2026-12-26", 2026, 12, 26))
    }


    @Test
    fun catalogHas440Features55PerTrack() {
        assertEquals(440, Catalog440.ALL_FEATURES.size)
        for (track in 1..8) {
            assertEquals(55, Catalog440.byTrack(track).size, "Track $track must have exactly 55 features")
        }
        assertEquals("F-001", Catalog440.ALL_FEATURES.first().id)
        assertEquals("F-440", Catalog440.ALL_FEATURES.last().id)
    }

    @Test
    fun catalog1040HasExactly130PerEqualTrack() {
        assertEquals(1040, Catalog1040.ALL.size)
        assertEquals("W-0001", Catalog1040.ALL.first().id)
        assertEquals("W-1040", Catalog1040.ALL.last().id)
        for (track in 1..8) {
            val count = Catalog1040.ALL.count { it.trackNum == track }
            assertEquals(130, count, "Track $track must have exactly 130 ambient workflows")
        }
        val uniqueIds = Catalog1040.ALL.map { it.id }.toSet()
        assertEquals(1040, uniqueIds.size)
        assertNotNull(Catalog1040.byId("W-0521"))
        assertNotNull(Catalog1040.byId("W-0750"))
        assertNotNull(Catalog1040.byId("W-0752"))
    }

    @Test
    fun viewportSentenceExtractorIsolatesFullSentence() {
        val passage = "Article 14 ensures equality. The Constitution is the epitome of democratic accountability. Article 21 protects life."
        val sentence = ViewportSentenceExtractor.extractSentenceForWord(passage, "epitome")
        assertTrue(sentence.contains("epitome"))
        assertTrue(sentence.contains("democratic accountability"))
        assertFalse(sentence.contains("Article 14"))
    }

    @Test
    fun workflowEngineEnforcesPaymentGuardAndOtpBlock() {
        assertTrue(WorkflowEngine.isPaymentOrSensitiveScreen("BookMyShow Checkout INR 764", "Proceed to Pay via UPI"))
        assertFalse(WorkflowEngine.shouldAllowAutoTap(null, "BookMyShow Checkout INR 764", "Proceed to Pay", 0.99))
        assertFalse(WorkflowEngine.shouldAllowAutoTap(null, "DigiLocker Dashboard", "Fetch License", 0.82))
        assertTrue(WorkflowEngine.shouldAllowAutoTap(null, "DigiLocker Dashboard", "Fetch License", 0.95))

        val (redacted, blocked) = WorkflowEngine.redactSensitiveOtp("My bank OTP is 482910")
        assertTrue(blocked)
        assertFalse(redacted.contains("482910"))
        assertTrue(redacted.contains("[BLOCKED_OTP]"))
    }

    @Test
    fun languagesCover22ScheduledPlusEnglish() {
        assertEquals(23, IndicLanguage.ALL.size)
        assertEquals("or-IN", IndicLanguage.byCode("od-IN").dictateCode)
        assertTrue(IndicLanguage.byCode("ur-IN").isRtl)
        assertTrue(IndicLanguage.byCode("ks-IN").isRtl)
        assertTrue(IndicLanguage.byCode("sd-IN").isRtl)
        assertFalse(IndicLanguage.byCode("hi-IN").isRtl)
    }

    @Test
    fun tracksAreAllEqual8Peers() {
        assertEquals(8, TrackRing.ALL.size)
        assertEquals("r01", TrackRing.ALL.first().xpKey)
        assertEquals("r08", TrackRing.ALL.last().xpKey)
    }

    @Test
    fun frameDeltaGateSuppressesSmallNoise() {
        val a = IntArray(64) { if (it < 32) 10 else 200 }
        val b = IntArray(64) { if (it < 32) 12 else 198 }
        val c = IntArray(64) { if (it < 16) 10 else 200 }
        val ha = FrameDeltaGate.compute64BitHash(a)
        val hb = FrameDeltaGate.compute64BitHash(b)
        val hc = FrameDeltaGate.compute64BitHash(c)
        assertFalse(FrameDeltaGate.shouldTransmitFrame(ha, hb))
        assertTrue(FrameDeltaGate.shouldTransmitFrame(ha, hc))
    }

    @Test
    fun phoneticResolverDetectsStumbledWord() {
        val words = listOf(
            ViewportWord("epitome", 0.42f, 0.31f, "This is the epitome of engineering."),
            ViewportWord("clarity", 0.65f, 0.31f, "Built for clarity.")
        )
        val match = PhoneticWordResolver.detectStumbledViewportWord("this is the epi-tome", words)
        assertNotNull(match)
        assertEquals("epitome", match.target.word)
    }

    @Test
    fun bixbySkydiveBrainRoutesEverydayAndAccessibilityIntents() {
        assertEquals(10799, BixbySkydiveBrain.TOTAL_BRAINSTORMED_IDEAS)
        assertEquals(108, BixbySkydiveBrain.TOTAL_SUBAGENT_CLUSTERS)
        assertEquals("family", BixbySkydiveBrain.matchIntent("Call Maa right now")?.targetRoute)
        assertEquals("life:gym", BixbySkydiveBrain.matchIntent("I missed gym today")?.targetRoute)
        assertEquals("life:money", BixbySkydiveBrain.matchIntent("Should I buy this offline or on Amazon?")?.targetRoute)
        assertEquals("life:skills", BixbySkydiveBrain.matchIntent("Open video editing course link")?.targetRoute)
        assertEquals("life:focus", BixbySkydiveBrain.matchIntent("I am procrastinating, footballer next step")?.targetRoute)
        assertEquals("post", BixbySkydiveBrain.matchIntent("Draft a LinkedIn post in Buffer")?.targetRoute)
        assertEquals("camera", BixbySkydiveBrain.matchIntent("Scan medicine bottle expiry")?.targetRoute)
    }

    @Test
    fun consumerOnboardingAgeAndAdaptiveGymWorkCleanly() {
        assertEquals(26, ConsumerHelpers.calculateAge("2000-06-15", 2026, 12, 25))
        assertEquals(25, ConsumerHelpers.calculateAge("2000-12-30", 2026, 12, 25))
        val (nextSplit, adaptedCount) = ConsumerHelpers.adaptGymAfterMissedDay(2, 3, 0)
        assertEquals(2, nextSplit)
        assertEquals(1, adaptedCount)
        assertEquals("919876543210", normalizeWhatsAppDigits("9876543210"))
        assertEquals("919876543210", normalizeWhatsAppDigits("+91 98765-43210"))
        assertEquals("Hello%20Maa%21", encodeUrlParam("Hello Maa!"))
    }

    @Test
    fun touchless40kRegistryCoversAllDomainsAndStopCommand() {
        assertEquals(16, Touchless40kRegistry.DOMAINS.size)
        assertEquals(208, Touchless40kRegistry.TOTAL_SUBAGENTS)
        assertTrue(Touchless40kRegistry.totalScenarioCount() >= 40_000)
        assertTrue(Touchless40kRegistry.isEmergencyStopPhrase("Hey Goldy stop right now"))
        assertTrue(Touchless40kRegistry.searchScenarios("whatsapp").isNotEmpty())
        assertTrue(Touchless40kRegistry.searchScenarios("kindle").isNotEmpty())
        assertEquals("SGVsbG8=", bytesToBase64("Hello".encodeToByteArray()))
    }

    @Test
    fun basicActions90kCoversWakeVariantsOpenForMeTypeForMeAnd90kCount() {
        assertTrue(BasicActions90kEngine.totalBasicActionCount() >= 90_000)
        assertEquals(92_160, BasicActions90kEngine.totalBasicActionCount())
        assertEquals(18, BasicActions90kEngine.FAMILIES.size)

        // Wake word phonetic & Indic native-script variants
        val (m1, r1) = WakeWordMatcher.extractAfterWake("Hey Goldie, open YouTube for me.")
        assertTrue(m1)
        assertEquals("open youtube for me", r1)
        assertTrue(WakeWordMatcher.extractAfterWake("गोल्डी").first)
        assertTrue(WakeWordMatcher.extractAfterWake("গোল্ডি").first)

        // Core user-reported basic actions
        val openYt = BasicActions90kEngine.parseBasicIntent("Hey Goldy, open YouTube for me")
        assertTrue(openYt is BasicVoiceIntent.OpenApp)
        assertEquals("com.google.android.youtube", openYt.packageHint)

        val bareType = BasicActions90kEngine.parseBasicIntent("type for me")
        assertTrue(bareType is BasicVoiceIntent.StartDictationMode)

        val typeHello = BasicActions90kEngine.parseBasicIntent("Hey Goldy, type for me hello how are you")
        assertTrue(typeHello is BasicVoiceIntent.TypeText)
        assertEquals("hello how are you", typeHello.text.lowercase())

        // Exact Saaras v4 transcript punctuation case ("type for me. Hello from Goldy.")
        val typeSaarasPunct = BasicActions90kEngine.parseBasicIntent("Hey Goldy, type for me. Hello from Goldy.")
        assertTrue(typeSaarasPunct is BasicVoiceIntent.TypeText)
        assertEquals("Hello from Goldy", typeSaarasPunct.text)

        val ytPlay = BasicActions90kEngine.parseBasicIntent("play arijit singh on youtube")
        assertTrue(ytPlay is BasicVoiceIntent.YouTubeSearchOrPlay)
        assertEquals("arijit singh", ytPlay.query)

        val alarm = BasicActions90kEngine.parseBasicIntent("set alarm for 6:30 am")
        assertTrue(alarm is BasicVoiceIntent.SetAlarmOrTimer)
        assertEquals(6, alarm.hour)
        assertEquals(30, alarm.minute)

        val timer = BasicActions90kEngine.parseBasicIntent("set timer for 5 minutes")
        assertTrue(timer is BasicVoiceIntent.SetAlarmOrTimer)
        assertTrue(timer.isTimer)
        assertEquals(300, timer.durationSeconds)

        assertTrue(BasicActions90kEngine.parseBasicIntent("wifi settings") is BasicVoiceIntent.OpenSettingsPanel)
        assertTrue(BasicActions90kEngine.parseBasicIntent("battery percentage") is BasicVoiceIntent.ReadDeviceStatus)
        assertTrue(BasicActions90kEngine.parseBasicIntent("scroll down") is BasicVoiceIntent.GestureMove)
        assertTrue(BasicActions90kEngine.parseBasicIntent("press enter") is BasicVoiceIntent.EditFieldAction)

        // Hard financial guard on sensitive taps
        val payTap = BasicActions90kEngine.parseBasicIntent("tap pay now")
        assertTrue(payTap is BasicVoiceIntent.ClickOnScreen)
        assertTrue(payTap.paymentBlocked)
    }

    @Test
    fun languageCatalog230PlusVoicePersonas260AndWakeFillerFixes() {
        assertTrue(LanguageAndVoiceCatalog.ALL_LANGUAGES.size >= 230, "Expected 230+ languages, got ${LanguageAndVoiceCatalog.ALL_LANGUAGES.size}")
        assertTrue(LanguageAndVoiceCatalog.ALL_VOICES.size >= 259, "Expected 259+ voices, got ${LanguageAndVoiceCatalog.ALL_VOICES.size}")
        assertEquals("cloned_owner", LanguageAndVoiceCatalog.ALL_VOICES.first().id)

        // Native scripts for clone reading prompt & preview (no hardcoded Hindi for Bengali/Tamil/English)
        assertTrue(LanguageAndVoiceCatalog.cloneSampleScript("bn-IN").any { it in '\u0980'..'\u09FF' })
        assertTrue(LanguageAndVoiceCatalog.clonePreviewSentence("bn-IN").any { it in '\u0980'..'\u09FF' })
        assertTrue(LanguageAndVoiceCatalog.clonePreviewSentence("ta-IN").any { it in '\u0B80'..'\u0BFF' })
        assertTrue(LanguageAndVoiceCatalog.clonePreviewSentence("en-IN").contains("minute", ignoreCase = true))

        // Conversational self-echo filler stripping ("Yes, I'm listening. Can you open YouTube?")
        val echoYt = BasicActions90kEngine.parseBasicIntent("Yes, I'm listening. Can you open YouTube?")
        assertTrue(echoYt is BasicVoiceIntent.OpenApp)
        assertEquals("com.google.android.youtube", echoYt.packageHint)

        // "Goldy stop" pauses speech only; "stop listening" disables Always Listen
        assertTrue(BasicActions90kEngine.isEmergencyStop("Goldy stop"))
        assertFalse(BasicActions90kEngine.isStopListeningCompletely("Goldy stop"))
        assertTrue(BasicActions90kEngine.isStopListeningCompletely("Goldy stop listening"))
    }
}
