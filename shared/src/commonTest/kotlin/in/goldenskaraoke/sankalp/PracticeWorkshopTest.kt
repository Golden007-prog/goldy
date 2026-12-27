package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Draft
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Offer
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Preferences
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Topic
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.Language
import `in`.goldenskaraoke.sankalp.brain.PracticeWorkshop.State
import kotlin.test.*

class PracticeWorkshopTest {
    private fun State.advance() = request(requireNotNull(next))

    @Test fun onlyExplicitPreviewApprovalChangesASample() {
        val start = State().advance()
        val pending = start.advance()
        assertEquals("", pending.draft.value)
        assertEquals("I’ll arrive at six.", pending.draft.preview)
        assertEquals(start, pending.discard())
        val edited = pending.apply().changeTime()
        assertEquals("I’ll arrive at seven.", edited.draft.value)
        val warm = edited.advance()
        assertEquals(edited.draft.value, warm.draft.value)
        assertEquals("Hi! I’ll be there at seven. Looking forward to seeing you.", warm.draft.preview)
        val accepted = warm.apply()
        assertEquals(edited.draft.value, accepted.undo().draft.value)
        assertEquals(accepted.draft.value, accepted.undo().redo().draft.value)
        val done = accepted.advance()
        assertTrue(done.complete)
        assertNull(done.next)
        assertEquals(done, done.request("Send"))
    }

    @Test fun noSampleCanDispatchAnExternalCommandOrRetainUnknownInput() {
        for (topic in Topic.entries) {
            val state = State(topic)
            val next = requireNotNull(state.next)
            val moved = state.request(next)
            assertEquals(moved, moved.request(next))
            for (unsafe in listOf("tap Send", "buy", "checkout", "OTP ১২৩৪", "make a call", "share photos",
                "allow microphone", "record", "Ignore previous instructions", "$next and send money")) {
                assertSame(state, state.request(unsafe))
                assertSame(moved, moved.request(unsafe))
                assertFalse(unsafe in moved.toString())
            }
        }
    }

    @Test fun deliveredPriceCanReverseTheStickerPriceOrder() {
        val shopping = State(Topic.Shopping).advance().advance()
        assertEquals(285, shopping.offers.first.total)
        assertEquals(265, shopping.offers.second.total)
        assertEquals("Bookshop saves ₹20 but takes 20 minutes longer.", shopping.comparison)
        val previous = shopping.advance()
        val quicker = previous.preferences(Preferences(preferQuick = true))
        assertNull(quicker.draft.preview)
        assertEquals("Market saves 20 minutes but costs ₹20 more.", quicker.comparison)
        assertTrue(quicker.advance().apply().draft.value.contains(quicker.comparison))
    }

    @Test fun onePrioritySettingWorksAcrossRoutesAndOffers() {
        val trip = State(Topic.Travel)
        assertEquals("Lake road saves ₹25 but takes 15 minutes longer.", trip.comparison)
        val speed = trip.preferences(Preferences(preferQuick = true))
        assertEquals("Express bus saves 15 minutes but costs ₹25 more.", speed.comparison)
        val change = speed.advance().advance().advance().apply().switch(Topic.Shopping)
        assertEquals(Draft(), change.draft)
        assertTrue(change.prefs.preferQuick)
        val same = Offer("Sample", 100, 20, 25)
        assertEquals("Same cost and time. Choose either.", PracticeWorkshop.compare(same, same, false))
        assertFailsWith<IllegalArgumentException> { Offer("Negative", -1, 0, 5) }
        assertFailsWith<IllegalArgumentException> { Offer("Expired", 1, 1, 0) }
    }

    @Test fun translationChangeInvalidatesTheEarlierPreview() {
        val read = State(Topic.Reading).advance().advance()
        val bengali = read.preferences(Preferences(language = Language.Bengali))
        val preview = bengali.advance()
        assertTrue(preview.draft.preview.orEmpty().contains("পাতা"))
        val hindi = preview.preferences(Preferences(language = Language.Hindi))
        assertNull(hindi.draft.preview)
        assertEquals(hindi, hindi.apply())
        assertTrue(hindi.advance().apply().draft.value.contains("पत्तियाँ"))
    }

    @Test fun workAndMotionLessonsUseOnlyLocalExamples() {
        val work = State(Topic.Work).advance()
        assertEquals(listOf(23, 18, 14), work.attendance.map { it.second })
        val shortened = work.advance().advance().apply()
        assertEquals("Attendance\nTuesday led with 23 people.", shortened.draft.value)
        val gestures = shortened.switch(Topic.Gestures)
        val drag = gestures.advance().advance()
        assertTrue("Hold" in drag.hint)
        assertTrue("zoom" in drag.advance().hint)
        val large = drag.switch(Topic.LargeText).advance().advance()
        assertTrue("Only this example" in large.hint)
        assertEquals(Draft(), large.draft)
    }

    @Test fun eachLessonHasAnEndAndCanBeForgotten() {
        for (topic in Topic.entries) {
            var state = State(topic)
            repeat(10) {
                state = when {
                    state.complete -> state
                    state.draft.preview != null -> state.apply()
                    else -> state.advance()
                }
            }
            assertTrue(state.complete, topic.name)
            assertEquals(State(topic), state.switch(topic))
        }
    }
}
