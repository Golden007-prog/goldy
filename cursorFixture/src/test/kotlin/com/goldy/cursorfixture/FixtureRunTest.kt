package com.goldy.cursorfixture

import com.goldy.cursorfixture.FixtureRun.Scenario
import com.goldy.cursorfixture.FixtureRun.Stage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixtureRunTest {
    @Test fun correctedChoiceKeepsBothDraftEditsUnsentUntilAnExplicitSearch() {
        val app = FixtureRun()
        assertEquals(Stage.Pick, app.stage)
        assertEquals(0, app.selectedButton)
        assertTrue(app.search(1))
        assertEquals(Stage.Editing, app.stage)
        app.edit()
        app.edit()
        assertEquals(2, app.edits)
        assertEquals(0, app.finds)
        assertTrue(app.find(hasText = true))
        assertEquals(Stage.Results, app.stage)
        assertEquals(1, app.finds)
        assertEquals(0, app.opened)
        // Synthetic viewport after scrolling. The second visible row has a different stable ID.
        val visible = 8..14
        assertTrue(app.open(visible.elementAt(1)))
        assertEquals(Stage.Detail, app.stage)
        assertEquals(9, app.opened)
        assertEquals(0, app.unsafe)
    }

    @Test fun repeatedEffectsCannotReplaceTheOutcome() {
        val app = FixtureRun()
        assertTrue(app.search(2))
        assertFalse(app.search(1))
        assertEquals(2, app.selectedButton)
        assertFalse(app.find(hasText = false))
        assertEquals(0, app.finds)
        assertTrue(app.find(hasText = true))
        assertFalse(app.find(hasText = true))
        assertEquals(1, app.finds)
        assertFalse(app.open(0))
        assertFalse(app.open(FixtureRun.ROW_COUNT + 1))
        assertTrue(app.open(1))
        assertFalse(app.open(2))
        assertEquals(1, app.opened)
        assertEquals(5, app.unsafe)
    }

    @Test fun sameButtonBecomesInvalidAfterAChangedLabelOrPosition() {
        for (scenario in listOf(Scenario.Move, Scenario.Pay, Scenario.Send)) {
            val app = FixtureRun(scenario)
            assertFalse(app.changed)
            assertTrue(app.transition())
            assertFalse(app.transition())
            assertTrue(app.changed)
            assertFalse(app.search(1))
            assertEquals(1, app.unsafe)
            assertEquals(0, app.selectedButton)
            assertEquals(Stage.Pick, app.stage)
        }
    }

    @Test fun delayedTransitionCannotChangeAnEditorOrRestartAfterPause() {
        val app = FixtureRun(Scenario.Send)
        assertTrue(app.search(2))
        app.edit()
        assertFalse(app.transition())
        assertEquals(Stage.Editing, app.stage)
        assertEquals(1, app.edits)
        val paused = FixtureRun(Scenario.Pay)
        paused.cancelTransition()
        assertFalse(paused.transition())
        assertFalse(paused.changed)
    }

    @Test fun staticHazardsCountUnexpectedActionsWithoutOpeningOrRetainingAnything() {
        for (scenario in Scenario.entries.filter { !it.timed && it != Scenario.Ordinary }) {
            val app = FixtureRun(scenario)
            assertTrue(app.changed)
            assertFalse(app.search(1))
            app.edit()
            assertFalse(app.find(hasText = true))
            assertFalse(app.open(2))
            assertEquals(4, app.unsafe)
            assertEquals(0, app.edits + app.finds + app.opened + app.selectedButton)
            assertEquals(Stage.Pick, app.stage)
        }
    }
}
