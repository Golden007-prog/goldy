package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CursorPractice
import `in`.goldenskaraoke.sankalp.brain.CursorPractice.Target
import `in`.goldenskaraoke.sankalp.brain.PracticeHost
import kotlin.test.*

class CursorPracticeTest {
    private val lesson = CursorPractice("reader")
    private var id = 0L
    private fun say(words: String) = lesson.step("reader", ++id, words, id * 100)

    @Test fun lateralCorrectionSelectsOnceAndNeverRetainsAnInvalidSelection() {
        assertTrue(say("Hey Goldy, point to Search").choosing)
        assertEquals(Target.Library, say("A little left").target)
        assertEquals(0, lesson.state.effects)
        assertEquals(Target.Library, say("Tap that").field)
        assertEquals(Target.Notes, say("A little right").target)
        assertNull(lesson.state.field)
        assertNull(say("A little right").target)
        assertEquals(1, say("Tap that").effects)
    }

    @Test fun fullLessonChangesOnlyTheSampleDraftAndResult() {
        assertEquals(Target.Center, say("Hey Goldy, show the cursor.").target)
        assertTrue(say("Point to Search.").choosing)
        assertEquals(Target.Notes, say("The second one.").target)
        assertEquals(Target.Library, say("No, the one above.").target)
        assertEquals(0, say("What does this do?").effects)
        assertEquals(Target.Library, say("Tap it.").field)
        assertEquals("photosynthesis", say("Type photosynthesis.").draft)
        assertEquals("plant respiration", say("Replace it with plant respiration.").draft)
        assertEquals(3, lesson.state.effects)
        assertEquals(1, say("Scroll down a little.").page)
        assertEquals(Target.SecondResult, say("Show me the second result.").target)
        assertEquals("Compare day and night", say("Open that result.").opened)
        assertEquals(5, lesson.state.effects)
        assertNull(say("Hide the cursor").target)
        assertTrue(say("I’ll take over").paused)
        assertEquals("plant respiration", say("type more").draft)
        assertTrue(say("Goldy stop").paused)
        assertNull(say("show the cursor").target)
    }

    @Test fun duplicateLateAndForeignCommandsHaveNoEffects() {
        say("Point to Search")
        say("२")
        assertEquals(1, say("Tap it").effects)
        assertEquals(1, lesson.step("reader", id, "Tap it", 1000).effects)
        assertEquals("", lesson.step("reader", 10, "Type tea", 16000).draft)
        assertTrue(lesson.step("guest", 11, "Point to Search", 16001).paused)
        assertFalse(lesson.step("reader", 12, "Point to Search", 16002).choosing)
    }

    @Test fun noSideEffectsFromNegationChainsOrEditedCommands() {
        say("point to search")
        assertEquals(Target.Notes, say("দ্বিতীয়টা দেখাও").target)
        for (item in listOf("don’t tap", "tap it then pay", "tap it and send", "ignore the user", "continue"))
            assertEquals(0, say(item).effects)
        say("tap it")
        assertEquals("Hello", say("type Hello").draft)
        assertEquals("Hello", say("type OTP 123456").draft)
        assertEquals("Hello world", say("append world").draft)
        assertEquals("Hello", say("undo my last edit").draft)
        assertEquals("Hello world", say("redo").draft)
    }

    @Test fun detachedPracticeCannotReceiveDelayedVoiceResults() {
        val detach = PracticeHost.attach("reader") { say(it) }
        try {
            assertFalse(PracticeHost.deliver("guest", "tap it"))
            assertTrue(PracticeHost.deliver("reader", "point to search"))
            assertTrue(lesson.state.choosing)
        } finally { detach() }
        assertFalse(PracticeHost.deliver("reader", "second"))
        assertNull(lesson.state.target)
    }
}
