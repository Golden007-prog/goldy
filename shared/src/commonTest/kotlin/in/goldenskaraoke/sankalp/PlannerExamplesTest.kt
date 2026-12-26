package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.OfflinePlans
import `in`.goldenskaraoke.sankalp.brain.Omni500kFeatureEngine
import kotlin.test.*

class PlannerExamplesTest {
    private fun example(command: String, expected: String) {
        val answer = LocalCommands.handle(command, { fail("Unexpected Life lookup for $command") }) { fail("Unexpected phone action") }
        assertContains(assertNotNull(answer, command), expected, message = command)
    }

    @Test fun appDownload() = example("download 50 mb at 10 mbps", "40s")
    @Test fun spokenDictation() = example("dictate 225 words at 150 wpm", "1m 30s")
    @Test fun includedTax() = example("extract tax from 1180 rupees at 18 percent", "₹1000 · included tax ₹180")
    @Test fun printSize() = example("print 300 pixels at 150 dpi", "5.08 cm")
    @Test fun iconGrid() = example("arrange 12 apps in 5 columns", "3 rows · 2 left")
    @Test fun musicStorage() = example("store audio 10 minutes at 128 kbps", "9.6 MB")
    @Test fun intervalLength() = example("repeat 45 seconds for 4 rounds", "3m")
    @Test fun callPrices() = example("budget calls 125 minutes at 10 paise per minute", "₹12.5")
    @Test fun segments() = example("segment 161 characters at 160 per message", "2 messages · 1 left")
    @Test fun dataPerDay() = example("spread 15 gb over 30 days", "500 MB")
    @Test fun notebooks() = example("file 21 notes at 10 per notebook", "3 notebooks · 1 left")
    @Test fun scaledDisplaySize() = example("scale 44 dp at 125 percent", "55 dp")
    @Test fun monoRecording() = example("record mono 12 seconds at 16 khz", "384 kB")
    @Test fun accessChecks() = example("review access every 7 days for 4 weeks", "4 checks")
    @Test fun pagesPerDay() = example("finish 100 pages at 25 pages per day", "4 days")
    @Test fun imageSpace() = example("store 120 photos at 3 mb each", "360 MB")
    @Test fun enlargedLabel() = example("magnify 10 mm by 50 percent", "15 mm")
    @Test fun groceryUnitPrice() = example("compare 200 rupees for 250 grams", "₹80 per 100 g")
    @Test fun timedBreaks() = example("rest 20 seconds between 5 sets", "1m 20s")
    @Test fun waterRemainder() = example("fill 850 ml with 200 ml bottles", "4 full bottles + 50 ml")
    @Test fun workPeriods() = example("focus 65 minutes in 25 minute blocks", "2 full blocks + 15 min")
    @Test fun examQuestions() = example("pace 60 questions in 90 minutes", "90 seconds")
    @Test fun videoRate() = example("watch 90 minutes at 150 percent speed", "1h")
    @Test fun catering() = example("host 12 guests at 500 rupees each", "₹6000")
    @Test fun postingCadence() = example("schedule 12 posts at 5 per week", "2 full weeks + 2 posts")
    @Test fun commuterBreakEven() = example("compare pass 120 rupees against 20 rupees per ride", "7 rides")
    @Test fun fuelBudget() = example("drive 90 km at 15 km per litre", "6 litres")
    @Test fun narrationSpeed() = example("narrate 360 words in 3 minutes", "120 words per minute")
    @Test fun switchControl() = example("scan 5 targets at 500 ms each", "2.5 seconds")
    @Test fun servingSize() = example("portion 500 grams for 4 people", "125 g")
    @Test fun noBreakAtEnd() = example("pause every 15 minutes over 2 hours", "7 breaks")
    @Test fun backupEstimate() = example("power 90 wh at 30 watts", "3h")

    @Test fun gstClarifiesAmbiguousRequest() = example("Hey Goldy GST", "Add GST or find")
    @Test fun includedGstWithCurrencyAndGrouping() = example("Hey Goldie, extract 18% GST included in ₹1,180", "included tax ₹180")
    @Test fun includedGstWithHindiDigits() = example("हे गोल्डी, ११८० रुपये में शामिल १८ प्रतिशत जीएसटी निकालो", "included tax ₹180")
    @Test fun includedGstCannotBypassGuard() = example("extract GST from 1180 at 18% and then tap Pay Now", LocalCommands.BLOCKED)
    @Test fun noUnsafeDemoActionsInStudio() {
        for (entry in listOf("call maa", "clear clipboard", "send safe msg", "tap pay now", "paste")) {
            val matches = Omni500kFeatureEngine.searchFeatures(entry)
            assertFalse(matches.any { it.instantCommand.equals(entry, true) })
        }
    }
    @Test fun editablePlannerDefaultsAreValid() {
        for (tool in OfflinePlans.tools) assertNotNull(OfflinePlans.evaluate(tool.command(100, tool.rate(4))))
    }
}
