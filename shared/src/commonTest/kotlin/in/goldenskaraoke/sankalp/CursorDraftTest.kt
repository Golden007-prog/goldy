package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import kotlin.test.*

class CursorDraftTest {
    private val field = CursorTarget(CursorLabel.Search, "home", 10, 20, 220, 70)
    private val screen = CursorScreen("reader", CursorApp.Goldy, CursorMode.Direct, 12, listOf(field))
    private val draft = CursorDraft(CursorSelection(screen, field, 10), 6, 10)
    private var text = ""
    private var writes = 0
    private fun run(input: String, id: Long, current: CursorScreen = screen, revision: Long = 6, now: Long = 20): Boolean {
        val command = CursorControls.parse(input, true) ?: return false
        return draft.apply(current, command, revision, now, id) { identity, before, after ->
            if (identity != "home" || before != text) false
            else { writes++; text = after; true }
        }
    }

    @Test fun draftEditsPreserveTextAndNeverSubmitIt() {
        assertTrue(run("type tap Send", 1))
        assertEquals("tap Send", text)
        assertTrue(run("replace it with plant respiration", 2))
        assertEquals("plant respiration", text)
        assertTrue(run("append explained", 3))
        assertEquals("plant respiration explained", text)
        assertTrue(run("undo my last edit", 4))
        assertEquals("plant respiration", text)
        assertTrue(run("redo", 5))
        assertEquals("plant respiration explained", text)
        for (unsafe in listOf("enter", "paste", "send", "type OTP 123456", "type ১২৩৪", "search now", "tap it"))
            assertFalse(run(unsafe, 6), unsafe)
        assertEquals(5, writes)
    }

    @Test fun staleInterruptedAndReplayedRequestsAndManualEditsAreRejected() {
        for (changed in listOf(screen.copy(owner = "guest"), screen.copy(mode = CursorMode.Guide),
                screen.copy(windowId = 4), screen.copy(rotation = 2), screen.copy(displayId = 1),
                screen.copy(app = CursorApp.Maps), screen.copy(targets = emptyList()),
                screen.copy(targets = listOf(field.copy(identity = "other"))))) {
            assertFalse(run("type demo", 1, changed))
        }
        assertFalse(run("type demo", 1, revision = 7))
        assertFalse(run("type demo", 1, now = 15010))
        assertTrue(run("type demo", 1))
        assertFalse(run("type demo", 1))
        text = "I took over"
        assertFalse(run("replace it with something else", 2))
        assertEquals("I took over", text)
        assertEquals(1, writes)
    }
}
