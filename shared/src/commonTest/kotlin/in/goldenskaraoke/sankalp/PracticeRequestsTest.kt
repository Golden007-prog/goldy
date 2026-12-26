package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class PracticeRequestsTest {
    @Test fun allSpokenPracticeRoutesResolveOnceWithoutSideEffects() {
        val spoken = mutableSetOf<String>()
        val routes = mutableSetOf<String>()
        val requests = mutableSetOf<String>()
        val byGoal = mutableMapOf<String,Int>()
        for (r in EverydayScenarios.routines) for (tool in PracticeTool.entries) {
            val selection = PracticeRequests.Selection(r, tool)
            assertTrue(spoken.add(selection.command), selection.command)
            assertTrue(routes.add(selection.route), selection.route)
            assertTrue(requests.add(assertNotNull(PracticeExercise.request(r.ordinal, tool, "en-IN"))))
            assertNull(GoalCoach.parse(selection.command))
            val nav = LocalCommands.handle("Hey Goldy, ${selection.command}.", life = { error("unexpected mutation") }) { error("device operation") }
            assertEquals(selection.route, nav?.removePrefix(LocalCommands.NAV)?.substringBefore('|'), selection.command)
            assertEquals(selection, PracticeRequests.fromRoute(selection.route))
            byGoal[r.goal] = byGoal.getOrElse(r.goal) { 0 } + 1
        }
        assertEquals(4200, spoken.size)
        assertEquals(7, byGoal.size)
        assertTrue(byGoal.values.all { it == 600 })
    }

    @Test fun arbitraryCommandsCannotStartExercises() {
        for (route in listOf("", "practice:-1:match", "practice:2:open", "practice:9999:repair", "practice:2:sequence:more"))
            assertNull(PracticeRequests.fromRoute(route))
        for (q in listOf("practice speaking to call my mother and then open camera", "spot a mistake to pay now",
            "type practice speaking to learn video editing", "practice speaking to unknown")) assertNull(PracticeRequests.recognize(q))
    }
}
