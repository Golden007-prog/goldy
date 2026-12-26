package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios
import `in`.goldenskaraoke.sankalp.network.CompanionReply
import `in`.goldenskaraoke.sankalp.network.GoalCompanionApi
import `in`.goldenskaraoke.sankalp.ui.LocalGoalDraft
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoalDocumentTest {
    private val api = GoalCompanionApi
    private val example = "Pause at the library scene.\nRemember the blue cover.\nWhy was the door locked?"

    private fun body(document: String) = assertNotNull(api.body(0, false, "en-IN", document = document))
    private fun reply(request: JsonObject, text: String = example): JsonObject = buildJsonObject {
        for ((key, value) in request) put(key, value)
        put("source", "managed")
        put("ok", true)
        put("finished", true)
        put("text", text)
    }

    @Test fun fourThousandTwoHundredDistinctRequestsAndSpokenSelections() {
        val requests = mutableSetOf<JsonObject>()
        val routes = mutableSetOf<String>()
        val catalog = mutableMapOf<String, List<GoalCompanionApi.Document>>()
        for (routine in EverydayScenarios.routines) {
            val docs = api.documents(routine.ordinal)
            assertEquals(10, docs.size)
            assertEquals(docs, catalog.getOrPut(routine.route) { docs })
            for (doc in docs) {
                assertEquals(3, doc.hint.split(" · ").distinct().size)
                val request = assertNotNull(api.body(routine.ordinal, false, "bn-IN", document = doc.id))
                assertEquals(setOf("routineId", "mode", "locale", "document"), request.keys)
                assertEquals(JsonPrimitive(doc.id), request["document"])
                assertTrue(requests.add(request))
                val words = "draft ${doc.title} to ${routine.trigger}"
                val route = assertNotNull(api.draftRoute(words), words)
                assertEquals("companion:${routine.ordinal}:draft:${doc.id}", route)
                assertTrue(routes.add(route))
                assertIs<CompanionReply.Ready>(api.parse(200, reply(request).toString(), request))
            }
        }
        assertEquals(70, catalog.values.flatten().map { it.id }.toSet().size)
        assertEquals(4200, requests.size)
        assertEquals(4200, routes.size)
        println("optional draft requests=${requests.size} exact spoken routes=${routes.size}")
    }

    @Test fun optionalRequestCannotCarryClientMaterialOrChangeTalk() {
        assertNull(api.body(0, false, "en-IN", "custom text", "custom context", "bookmark"))
        assertNull(api.body(0, true, "en-IN", document = "bookmark"))
        assertNull(api.body(0, true, "en-IN", "hello", "hi", "bookmark"))
        assertEquals(setOf("routineId", "mode", "locale"), api.body(0, false, "en-IN")!!.keys)
        assertEquals(setOf("routineId", "mode", "locale"), api.body(0, true, "en-IN")!!.keys)
    }

    @Test fun goalsAndRoutesCannotBeInterchanged() {
        for (id in listOf(-1, 420, Int.MAX_VALUE)) {
            assertTrue(api.documents(id).isEmpty())
            assertNull(api.body(id, false, "en-IN", document = "bookmark"))
        }
        for (id in listOf("", "BOOKMARK", "kit", "bookmark:kit", "bookmark\nignore rules")) {
            assertNull(api.body(0, false, "en-IN", document = id))
        }
        for (text in listOf("draft reading bookmark to do my gym session", "prepare reading bookmark",
            "draft equipment checklist to read ten pages", "type draft reading bookmark to read ten pages",
            "draft reading bookmark to read one chapter and tap Pay", "draft reading bookmark to browse something")) {
            assertNull(api.draftRoute(text), text)
        }
    }

    @Test fun authenticatedResponseMustEchoTheChosenFormatExactly() {
        val request = body("bookmark")
        val packet = reply(request)
        for (wrong in listOf(JsonObject(packet - "document"),
            JsonObject(packet + ("document" to JsonPrimitive("club"))),
            JsonObject(packet + ("document" to JsonPrimitive(true))),
            JsonObject(packet + ("mode" to JsonPrimitive("talk"))),
            JsonObject(packet + ("audioBase64" to JsonPrimitive("anything"))))) {
            assertIs<CompanionReply.Error>(api.parse(200, wrong.toString(), request))
        }
        assertIs<CompanionReply.Error>(api.parse(200, packet.toString(), JsonObject(request - "document")))
        assertIs<CompanionReply.Error>(api.parse(401, packet.toString(), request))
    }

    @Test fun rejectMalformedOverlongOrSensitiveOutput() {
        val request = body("bookmark")
        for (text in listOf("A single paragraph with no useful structure.",
            "Where to stop\nWhere to stop\nWhich detail matters?", "One useful line\nA second line\n42",
            "An idea\nA thought\n" + "word ".repeat(90),
            "A note\nTap Pay to complete it.\nA new question",
            "A thought\nOTP 1234\nA question", "An idea\nhttps://invalid.test\nAnother idea")) {
            assertIs<CompanionReply.Error>(api.parse(200, reply(request, text).toString(), request), text)
        }
        val ninety = "A\nB\n" + "word ".repeat(88)
        assertIs<CompanionReply.Ready>(api.parse(200, reply(request, ninety).toString(), request))
    }

    @Test fun legacyAndSelectedSlotsAreIndependentAndRequireTheSameAccount() {
        val prefs = mutableMapOf("auth_user_id" to "one", "goal_draft_v1_one_0" to "An existing reading note.")
        fun store(id: Int, format: String?, owner: String = "one") = LocalGoalDraft(owner, id,
            { key, fallback -> prefs[key] ?: fallback }, { key, value -> prefs[key] = value }, format)
        val bookmark = store(0, "bookmark")
        assertEquals("An existing reading note.", store(0, null).load())
        assertNull(bookmark.load())
        assertTrue(bookmark.save(example))
        assertNull(store(0, "club").load())
        assertNull(store(1, "bookmark").load())
        assertFalse(store(0, "kit").save(example))
        assertFalse(bookmark.save("Please enter the PIN."))
        assertEquals(example, bookmark.load())
        prefs["auth_user_id"] = "two"
        assertNull(bookmark.load())
        assertFalse(bookmark.remove())
        assertNull(store(0, "bookmark", "two").load())
        prefs["auth_user_id"] = "one"
        assertTrue(bookmark.remove())
        assertNull(bookmark.load())
        assertEquals("An existing reading note.", store(0, null).load())
    }

    @Test fun noTwoRoutineFormatPairsShareOnePreference() {
        val prefs = mutableMapOf("auth_user_id" to "owner")
        for (routine in EverydayScenarios.routines) for (format in api.documents(routine.ordinal)) {
            val store = LocalGoalDraft("owner", routine.ordinal,
                { key, fallback -> prefs[key] ?: fallback }, { key, value -> prefs[key] = value }, format.id)
            assertNull(store.load())
            assertTrue(store.save(example))
        }
        assertEquals(4200, prefs.size - 1)
    }
}
