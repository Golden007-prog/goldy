package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.TaskSession
import kotlinx.serialization.json.*
import kotlin.test.*

class TaskSessionTest {
    private val card = buildJsonObject {
        put("id", 1); put("group", 0); put("title", "Fractions + Decimal numbers")
        put("kind", "Two flashcards"); put("left", "Fractions"); put("right", "Decimal numbers")
    }
    private var history: List<String> = emptyList()
    private fun reply(input: String): String {
        val body = Json.parseToJsonElement(input).jsonObject
        val result = when(body.getValue("op").jsonPrimitive.content) {
            "exercises" -> buildJsonObject {
                put("total", 1); put("available", 62370)
                putJsonArray("items") { add(card) }; putJsonArray("groups") { add("Maths") }
            }
            "exercise_step" -> JsonPrimitive(when (body.getValue("text").jsonPrimitive.content) {
                "A little left" -> "A little left"
                "Tap that" -> "Tap that"
                "Stop" -> "Goldy stop"
                else -> "Blocked"
            })
            else -> {
                history = body.getValue("commands").jsonArray.map { it.jsonPrimitive.content }
                buildJsonObject {
                    put("card",card); put("left_detail","left"); put("right_detail","right")
                    put("target", if (history.lastOrNull()=="A little left") JsonPrimitive(0) else JsonNull)
                    put("choosing",false); put("opened",JsonNull); put("feedback","Local")
                    put("next","Tap that"); put("output",""); put("paused",false)
                    put("stopped",false); put("effects",0)
                }
            }
        }
        return buildJsonObject { put("ok",true); put("result",result) }.toString()
    }

    @Test fun onlyCanonicalStepsSurviveAndAnExpiredSelectionCannotActivate() {
        val s = TaskSession("reader",::reply)
        assertEquals(62370,s.browse("#1", null, 0)?.available)
        assertNotNull(s.start("reader", 1, 100))
        assertEquals(0,s.step("reader","A little left",200)?.target)
        s.step("reader","Tap that",15_200)
        assertEquals(listOf("A little left","Expire","Tap that"), history)
        s.step("reader","untrusted private text",15_300)
        assertEquals("Blocked", history.last())
        assertFalse(history.any { it.contains("private") })
    }
    @Test fun accountChangeStopClockRegressionAndMismatchedFrameInvalidateTheSession() {
        for ((owner,command,now) in listOf(Triple("different","Tap that",150L),
                Triple("reader","Stop",150L),Triple("reader","Tap that",50L))) {
            val s = TaskSession("reader",::reply)
            assertNotNull(s.start("reader",1,100))
            assertNull(s.step(owner,command,now))
            assertNull(s.start("reader",1,200))
        }
        assertNull(TaskSession("reader",::reply).start("reader",2,10))
        assertNull(TaskSession("reader") { "bad" }.start("reader",1,1))
    }
}
