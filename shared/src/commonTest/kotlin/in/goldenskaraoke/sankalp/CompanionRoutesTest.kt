package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class CompanionRoutesTest {
    private fun local(what: String) = LocalCommands.handle(what, life = { error("Mutation") }) { error("Hardware action") }
    @Test fun bothModesReachAllActivities() {
        val routes = mutableSetOf<String>()
        for (r in EverydayScenarios.routines) {
            for ((mode, prefix) in listOf("draft" to "prepare a draft to ", "talk" to "talk me through how to ")) {
                val route = local("Hey Goldy, " + prefix + r.trigger)?.substringBefore('|')
                assertEquals("__NAV__:companion:${r.ordinal}:$mode", route, r.trigger)
                assertTrue(routes.add(route!!))
            }
        }
        assertEquals(840, routes.size)
    }
    @Test fun explicitAlertChecksAreLocal() {
        for (query in listOf("Check notifications", "what did I miss", "anything important", "গুরুত্বপূর্ণ নোটিফিকেশন দেখাও")) {
            assertEquals("__NAV__:sheet:brief_say|", local(query))
        }
        assertTrue(local("App shortcuts")!!.startsWith("__NAV__:sheet:apps"))
        assertTrue(local("Show my streaks")!!.startsWith("__NAV__:sheet:streaks"))
        assertEquals("sheet:streaks", ReminderPolicy.destination("sheet:streaks"))
        assertNull(ReminderPolicy.destination("sheet:brief_say"))
    }

    @Test fun noStealthLaunches() {
        assertEquals(LocalCommands.BLOCKED, local("check notifications and tap pay"))
        assertEquals(LocalCommands.BLOCKED, local("show my streaks and type OTP 123456"))
        assertNull(PracticeRequests.companionRoute("message a friend prepare a draft to learn video editing"))
        assertNull(PracticeRequests.companionRoute("prepare a draft to open payments"))
    }
}
