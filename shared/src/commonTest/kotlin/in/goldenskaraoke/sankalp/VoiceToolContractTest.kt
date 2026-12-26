package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.network.VoiceTool
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Offline worker contracts. No HTTP client, microphone, platform account or subscription is used. */
class VoiceToolContractTest {
    private fun translate(raw: String, locale: String = "hi-IN") =
        VoiceToolContract.parse(VoiceTool.Translate, locale, "Good morning", raw)
    private fun plan(raw: String) = VoiceToolContract.parse(VoiceTool.Plan, "en-IN", "Study", raw)
    private fun dictate(raw: String) = VoiceToolContract.parse(VoiceTool.Dictate, "hi-IN", "", raw)

    @Test fun plansSendOnlySelectedTextAndLanguage() {
        val data = assertNotNull(VoiceToolContract.textBody(VoiceTool.Plan, "bn-IN", "Learn video editing in a week"))
        assertEquals(setOf("action", "locale", "taskTitle"), data.keys)
        assertEquals("cowork_execute", data.getValue("action").jsonPrimitive.content)
        assertEquals("bn-IN", data.getValue("locale").jsonPrimitive.content)
    }

    @Test fun translationRequestsNoAudio() {
        val data = assertNotNull(VoiceToolContract.textBody(VoiceTool.Translate, "od-IN", "Good morning"))
        assertEquals(setOf("action", "locale", "text", "withAudio"), data.keys)
        assertEquals("karaoke_prepare", data.getValue("action").jsonPrimitive.content)
        assertEquals("false", data.getValue("withAudio").jsonPrimitive.content)
    }

    @Test fun localesMatchExistingCatalog() {
        VoiceToolContract.locales.forEach { assertEquals(it, LanguageAndVoiceCatalog.findLanguage(it).id) }
        assertEquals("od-IN", VoiceToolContract.language("or-IN"))
        assertEquals("bn-IN", VoiceToolContract.language("bn-IN-kolkata"))
        assertEquals("en-IN", VoiceToolContract.language("unknown"))
    }

    @Test fun privateCodeInputsBlockedBeforeRequest() {
        val unsafe = listOf("OTP 1234", "my password", "bank code ५६७८", "1 2 3 4", "১২৩৪", "पिन", "CVV", "tap Pay")
        for (text in unsafe) for (tool in listOf(VoiceTool.Translate, VoiceTool.Plan)) {
            assertNull(VoiceToolContract.textBody(tool, "en-IN", text))
        }
    }

    @Test fun rejectsBlankOrOverlongInput() {
        assertNull(VoiceToolContract.textBody(VoiceTool.Plan, "ta-IN", " "))
        assertNull(VoiceToolContract.textBody(VoiceTool.Plan, "ta-IN", "x".repeat(951)))
        assertNull(VoiceToolContract.textBody(VoiceTool.Plan, "unknown", "Read"))
    }

    @Test fun textCannotBecomeAudio() = assertNull(VoiceToolContract.textBody(VoiceTool.Dictate, "hi-IN", "sample"))

    @Test fun recordedClipRequiresSuccessfulOwnerCheck() {
        val sample = ByteArray(18_000)
        var count = 0
        assertNull(VoiceToolContract.audioBody("hi-IN", sample) { count++; false })
        assertEquals(1, count)
    }

    @Test fun invalidRecordingNeverReachesOwnerCheck() {
        listOf(0, 100, 650000).forEach {
            assertNull(VoiceToolContract.audioBody("en-IN", ByteArray(it)) { error("Invalid sample reached matching") })
        }
    }

    @Test fun positiveMatchUsesDictationOnly() {
        val sample = ByteArray(18_000)
        val data = assertNotNull(VoiceToolContract.audioBody("od-IN", sample) { it === sample })
        assertEquals(setOf("action", "locale", "audioBase64"), data.keys)
        assertEquals("dictate_clean", data.getValue("action").jsonPrimitive.content)
        assertEquals("od-IN", data.getValue("locale").jsonPrimitive.content)
    }

    @Test fun translationAndRomanReading() {
        val result = assertNotNull(translate("""{"indicScript":"सुप्रभात","romanPhonetic":"Suprabhat"}"""))
        assertEquals("सुप्रभात", result.text)
        assertEquals("Suprabhat", result.pronunciation)
    }

    @Test fun failedTranslationEchoSuppressed() {
        assertNull(translate("""{"indicScript":"Good morning","romanPhonetic":"Good morning"}"""))
    }

    @Test fun transliterationEchoSuppressed() {
        assertNull(assertNotNull(translate("""{"indicScript":"सुप्रभात","romanPhonetic":"Good morning"}""")).pronunciation)
        assertNull(assertNotNull(translate("""{"indicScript":"सुप्रभात","romanPhonetic":"सुप्रभात"}""")).pronunciation)
    }

    @Test fun translationOnlyLocaleHasNoInventedReading() {
        val result = assertNotNull(translate("""{"indicScript":"শুভ প্ৰভাত","romanPhonetic":"unavailable"}""", "as-IN"))
        assertNull(result.pronunciation)
    }

    @Test fun emptyFallbackPlanIsNotSuccess() = assertNull(plan("""{"ok":true,"summary":"Plan ready","steps":[]}"""))

    @Test fun observedPlaceholderFromProviderIsNotAPlan() {
        assertNull(plan("""{"ok":true,"steps":[{"title":"...","duration":"2 min"}]}"""))
        assertNull(plan("""{"ok":true,"steps":[{"title":"..."},{"title":"Next thing"}]}"""))
        assertNull(plan("""{"ok":true,"steps":[{"title":"Repeat"},{"title":"Repeat"}]}"""))
    }

    @Test fun usablePlanContainsOnlyActionableContent() {
        val raw = """{"ok":true,"latencyMs":50,"steps":[{"title":"Pick a course","duration":"5 min","artifact":"Course shortlist"},{"title":"Watch the first lesson"}]}"""
        val output = assertNotNull(plan(raw)).text
        assertContains(output, "1. Pick a course")
        assertContains(output, "Course shortlist")
        assertContains(output, "2. Watch the first lesson")
        assertFalse("latency" in output)
    }

    @Test fun unsafeStepOrArtifactRejectsTheWholeDraft() {
        assertNull(plan("""{"ok":true,"steps":[{"title":"Prepare a lesson","artifact":"PIN 5555"}]}"""))
        assertNull(plan("""{"ok":true,"steps":[{"title":"Tap Pay"}]}"""))
    }

    @Test fun malformedResponsesDoNotCreateDrafts() {
        listOf("", "{}", "null", "[]", """{"error":"unavailable"}""", """{"ok":true,"steps":[{}]}""").forEach {
            assertNull(plan(it))
            assertNull(translate(it))
            assertNull(dictate(it))
        }
    }

    @Test fun dictationAcceptsCleanTextAndDiscardsUnsafeRawTranscripts() {
        assertEquals("Meet after lunch.", assertNotNull(dictate("""{"ok":true,"text":"Meet after lunch."}""")).text)
        assertNull(dictate("""{"ok":true,"text":"Redacted","transcript":"My OTP is 654321"}"""))
        assertNull(dictate("""{"ok":false,"text":"unused"}"""))
        assertTrue(VoiceToolContract.safe("Book club on Tuesday at noon."))
    }
}
