package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CursorPractice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CursorPracticeReplayTest {
    @Test fun replayLocalLesson() {
        val practice = CursorPractice("demo")
        val script = listOf(
            "Show the cursor", "Point to Search", "The second one", "No, the one above",
            "What does this do?", "Tap it", "Type photosynthesis", "Replace it with plant respiration",
            "Scroll down a little", "Show me the second result", "Open that result", "I’ll take over", "Goldy stop"
        )
        val effects = listOf(0,0,0,0,0,1,2,3,4,4,5,5,0)
        for ((i, words) in script.withIndex()) {
            val id = i.toLong() + 1
            val scene = practice.step("demo", id, words, id * 1000L)
            assertEquals(effects[i], scene.effects, words)
            if (i == 10) assertEquals("Compare day and night", scene.opened)
            println(listOf("practice-v1", id, words, scene.feedback, scene.target?.name.orEmpty(),
                scene.choosing, scene.draft, scene.page, scene.visible[0], scene.visible[1],
                scene.opened.orEmpty(), scene.paused, scene.effects).joinToString("|"))
        }
        assertTrue(practice.step("demo", 14, "Tap it", 14_000).paused)
    }
}
