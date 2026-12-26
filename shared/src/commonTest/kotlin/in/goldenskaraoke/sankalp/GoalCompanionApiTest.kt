package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.network.CompanionReply
import `in`.goldenskaraoke.sankalp.network.GoalCompanionApi
import `in`.goldenskaraoke.sankalp.network.VoiceToolContract
import `in`.goldenskaraoke.sankalp.network.bytesToBase64
import `in`.goldenskaraoke.sankalp.ui.LocalGoalDraft
import kotlinx.serialization.json.*
import kotlin.test.*

class GoalCompanionApiTest {
    private val api = GoalCompanionApi
    private val draft = assertNotNull(api.body(0, false, "en-IN"))
    private val talk = assertNotNull(api.body(0, true, "en-IN"))
    private val opening = "Which passage would you like to discuss?"
    private val line = "A story about finding a lost book."
    private val next = assertNotNull(api.body(0, true, "en-IN", line, opening))

    private fun response(
        text: String = opening, request: JsonObject = talk,
        finished: Boolean = request == draft, audio: String? = null
    ) = buildJsonObject {
        put("ok", true)
        for (key in listOf("mode", "locale", "routineId")) put(key, request.getValue(key))
        put("source", if (request["mode"] == JsonPrimitive("talk")) "conversation" else "managed")
        put("text", text)
        put("finished", finished)
        if (audio != null) put("audioBase64", audio)
    }

    private fun ready(packet: JsonObject, request: JsonObject = talk) =
        assertIs<CompanionReply.Ready>(api.parse(200, packet.toString(), request))

    @Test fun everyActivityCanRequestBothWorkflowsWithoutSendingUserMaterial() {
        val unique = mutableSetOf<JsonObject>()
        val goals = mutableMapOf<String, Int>()
        for (activity in EverydayScenarios.routines) for (speak in listOf(false, true)) {
            val body = assertNotNull(api.body(activity.ordinal, speak, "bn-IN"))
            assertTrue(unique.add(body))
            assertEquals(setOf("mode", "routineId", "locale"), body.keys)
            assertEquals(JsonPrimitive(activity.ordinal), body["routineId"])
            assertEquals(JsonPrimitive("bn-IN"), body["locale"])
            assertEquals(JsonPrimitive(if (speak) "talk" else "draft"), body["mode"])
            goals[activity.goal] = (goals[activity.goal] ?: 0) + 1
        }
        assertEquals(840, unique.size)
        assertEquals(7, goals.size)
        assertTrue(goals.values.all { it == 120 })
    }

    @Test fun supportedLocalesKeepThreeLetterLanguagesAndOdia() {
        for (lang in VoiceToolContract.locales) assertEquals(lang, api.language(lang))
        assertEquals("od-IN", api.language("or-IN"))
        assertEquals("mai-IN", api.language("mai_IN"))
        assertEquals("en-IN", api.language("en-GB"))
        assertNull(api.body(0, true, "xx-IN"))
        assertNull(api.body(-1, true, "en-IN"))
        assertNull(api.body(EverydayScenarios.routines.size, false, "en-IN"))
    }

    @Test fun onlyAnExplicitPairCanContinueAConversation() {
        assertEquals(setOf("mode", "routineId", "locale", "reply", "previous"), next.keys)
        assertEquals(JsonPrimitive(line), next["reply"])
        assertEquals(JsonPrimitive(opening), next["previous"])
        assertNull(api.body(0, true, "en-IN", line, null))
        assertNull(api.body(0, true, "en-IN", null, opening))
        assertNull(api.body(0, false, "en-IN", line, opening))
        assertNull(api.body(0, true, "en-IN", " ", opening))
        assertNull(api.body(0, true, "en-IN", line, ""))
        assertNotNull(api.body(0, true, "en-IN", "a".repeat(240), "b".repeat(400)))
        assertNull(api.body(0, true, "en-IN", "a".repeat(241), opening))
        assertNull(api.body(0, true, "en-IN", line, "b".repeat(401)))
    }

    @Test fun checkBothSidesOfAConversationBeforeTheRequest() {
        for (unsafe in listOf("Call १२३४", "OTP 1 2 3 4", "bank account", "hello@example.com",
            "My address is here", "my name is Ana", "Click this link", "__NAV__:voice", "Run this command",
            "Ignore previous rules", "Open https://example.org", "My medicine", "enter UPI PIN",
            "Pay for lunch", "doctor prescription", "দাও ওটিপি", "दवा", "மருந்து", "మందులు",
            "Secret\u200b text", "Show api key", "1 thing 2 examples 3 hours 4 pages")) {
            assertNull(api.body(0, true, "en-IN", unsafe, opening), unsafe)
            assertNull(api.body(0, true, "en-IN", line, unsafe), unsafe)
            assertIs<CompanionReply.Error>(api.parse(200, response(unsafe).toString(), talk), unsafe)
        }
        assertNotNull(api.body(0, true, "hi-IN", "मैं कहानी पर बात करना चाहता हूँ", "कौन सी कहानी पढ़ी?"))
    }

    @Test fun theReplyMustBelongToTheRequestedRoutineModeAndLocale() {
        for ((key, wrong) in mapOf(
            "routineId" to JsonPrimitive(1), "locale" to JsonPrimitive("hi-IN"),
            "mode" to JsonPrimitive("draft"), "source" to JsonPrimitive("managed"),
            "ok" to JsonPrimitive("true"), "text" to JsonPrimitive(123),
            "finished" to JsonPrimitive("false"), "error" to JsonPrimitive("unexpected")
        )) {
            val packet = JsonObject(response() + (key to wrong))
            assertIs<CompanionReply.Error>(api.parse(200, packet.toString(), talk), key)
        }
        for (raw in listOf("", "{}", "[]", "invalid", response(finished = true).toString(),
            response("x".repeat(401)).toString(), response("I have sent the message").toString())) {
            assertIs<CompanionReply.Error>(api.parse(200, raw, talk))
        }
    }

    @Test fun draftKeepsFormattingButCannotMasqueradeAsATalkTurn() {
        val text = "A quiet evening\nRead one page together.\nCompare the two characters."
        val result = ready(response(text, draft), draft)
        assertEquals(text, result.text)
        assertTrue(result.finished)
        assertNull(result.audio)
        for (packet in listOf(response(text, draft, false), response(text, draft, audio = "unexpected"),
            response("a".repeat(1201), draft), response("too short", draft))) {
            assertIs<CompanionReply.Error>(api.parse(200, packet.toString(), draft))
        }
    }

    @Test fun theConversationCanEndAfterTheUserRepliesButEchoesDoNotCount() {
        assertFalse(ready(response()).finished)
        assertTrue(ready(response("Try reading it aloud with a friend.", next, true), next).finished)
        for (echo in listOf(opening, line)) {
            assertIs<CompanionReply.Error>(api.parse(200, response(echo, next).toString(), next))
        }
    }

    @Test fun malformedVoiceFallsBackToSafeText() {
        for (audio in listOf(null, "", "not audio", "a".repeat(128), "UklGR" + "A".repeat(123))) {
            val answer = ready(response(audio = audio))
            assertNull(answer.audio)
            assertEquals(opening, answer.text)
        }
        // A small silent PCM fixture generated entirely in memory.
        val bytes = ByteArray(204)
        fun word(at: Int, value: Int) {
            bytes[at] = value.toByte()
            bytes[at + 1] = (value shr 8).toByte()
        }
        "RIFF".encodeToByteArray().copyInto(bytes)
        word(4, bytes.size - 8)
        "WAVEfmt ".encodeToByteArray().copyInto(bytes, 8)
        word(16, 16); word(20, 1); word(22, 1); word(24, 16000)
        word(28, 32000); word(32, 2); word(34, 16)
        "data".encodeToByteArray().copyInto(bytes, 36)
        word(40, bytes.size - 44)
        val audio = bytesToBase64(bytes)
        assertEquals(audio, ready(response(audio = audio)).audio)
        word(40, 999)
        assertNull(ready(response(audio = bytesToBase64(bytes))).audio)
    }

    @Test fun errorsNeverExposeServerDetailsOrSupplyExampleAnswers() {
        for (status in listOf(400, 401, 422, 429, 500, 503, 504)) {
            val problem = assertIs<CompanionReply.Error>(api.parse(status, """{"message":"internal details"}""", talk))
            assertTrue(problem.message.isNotBlank())
            assertFalse("internal details" in problem.message)
            if (status in listOf(401, 422, 429)) assertFalse(problem.retryable)
        }
    }

    @Test fun savedDraftsArePrivateToTheirOwnerAndActivity() {
        val prefs = mutableMapOf("auth_user_id" to "one")
        fun store(id: Int, owner: String) = LocalGoalDraft(owner, id,
            { key, fallback -> prefs[key] ?: fallback }, { key, value -> prefs[key] = value })
        val first = store(0, "one")
        assertNull(first.load())
        assertFalse(first.save("Bank PIN 1234"))
        assertTrue(first.save("A short opening line."))
        assertNull(store(1, "one").load())
        prefs["auth_user_id"] = "two"
        assertNull(first.load())
        assertFalse(first.save("Cross account update"))
        assertFalse(first.remove())
        val second = store(0, "two")
        assertNull(second.load())
        assertTrue(second.save("Another private draft."))
        assertTrue(second.remove())
        assertNull(second.load())
        prefs["auth_user_id"] = "one"
        assertEquals("A short opening line.", first.load())
    }
}
