package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.PriceQuestion
import kotlin.test.*

class PriceQuestionTest {
    private fun answer(request: String) =
        LocalCommands.handleChecked(request, life = { error("No tracker changes") }) { error("No device action") }

    @Test fun exactDeliveredCostAndNoSideEffects() {
        assertEquals("Delivered ₹540, local shop ₹520. Save ₹20 at the shop.",
            answer("Hey Goldy, compare online 500 plus delivery 40 versus local 520"))
        assertEquals("Delivered ₹109.75, local shop ₹110. Save ₹0.25 online.",
            answer("Online ₹99.50 shipping 10.25 local shop 110"))
        assertEquals("Delivered ₹120, local shop ₹120. Same price.", answer("online 120 delivery 0 local 120"))
    }

    @Test fun nativeNumeralsAndNoMissingFees() {
        assertContains(answer("ऑनलाइन ५०० डिलीवरी ४० दुकान ५२०").orEmpty(), "दुकान में ₹20 कम")
        assertContains(answer("অনলাইন ৫০০ ডেলিভারি ৪০ দোকান ৫৬০").orEmpty(), "অনলাইনে ₹20 কম")
        for (invalid in listOf("online 100 local 101", "online 100 delivery -1 local 120",
            "online 100 delivery 5 local 90 and place order", "online 100 delivery 5 local 80.567"))
            assertNull(PriceQuestion.answer(invalid))
        assertEquals(LocalCommands.BLOCKED, answer("online 100 delivery 5 local 90 and place order"))
    }
}
