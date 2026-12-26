package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.InstantMathConverter
import `in`.goldenskaraoke.sankalp.brain.OfflineClock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdvancedToolsTest {
    private fun answer(q: String): String = assertNotNull(InstantMathConverter.evaluate(q), q)
    private fun checkAnswer(q: String, expected: String) = assertEquals(expected, answer(q))
    private fun contains(q: String, expected: String) = assertContains(answer(q), expected)
    private fun declines(q: String) = assertNull(InstantMathConverter.evaluate(q), q)
    private fun voice(q: String) = assertIs<BasicVoiceIntent.InstantMathOrConvert>(
        BasicActions90kEngine.parseBasicIntent(q)
    ).answerText

    @Test fun emiTotalUsesUnroundedPayment() = checkAnswer(
        "emi for 500000 at 9% for 5 years",
        "Estimated monthly EMI ₹10379.18 · Interest ₹122750.66 · Total ₹622750.66 before fees"
    )
    @Test fun emiInterestFree() = contains("emi for 12000 at 0% for 12 months", "₹1000 · Interest ₹0 · Total ₹12000")
    @Test fun emiMonthTerm() = contains("emi 1 lakh at 8 percent for 12 months", "₹8698.84")
    @Test fun emiOnePeriod() = contains("emi 1000 at 12% for 1 month", "₹1010 · Interest ₹10")
    @Test fun emiAcceptsRupees() = contains("emi for ₹5,00,000 at 9% for 5 years", "₹10379.18")
    @Test fun emiZeroTerm() = contains("emi for 10000 at 4% for 0 years", "1–600 months")
    @Test fun emiZeroPrincipal() = contains("emi for 0 at 5% for 2 years", "positive amount")
    @Test fun emiMissingRate() = declines("emi for 500000 for 5 years")
    @Test fun emiNegativeRate() = declines("emi for 500000 at -9% for 5 years")
    @Test fun emiRejectsTrailingPayment() = declines("emi for 500000 at 9% for 5 years then tap pay")
    @Test fun sipFirstPaymentEarnsInterest() = contains("sip 1000 monthly at 12% for 1 month", "₹1010")
    @Test fun sipProjectedReturns() = contains(
        "sip 5000 per month at 12% for 10 years", "₹1161695.38 · Invested ₹600000 · Gain ₹561695.38"
    )
    @Test fun sipNoGrowth() = contains("sip 5000 per month at 0% for 2 years", "₹120000 · Invested ₹120000 · Gain ₹0")
    @Test fun sipLargeProjectionRefused() = contains("sip 100000 at 100% for 50 years", "too large")
    @Test fun sipMonthlyAndYearlyDurationAgree() = assertEquals(
        answer("sip 1250 at 7.5% for 2 years"), answer("sip 1250 at 7.5% for 24 months")
    )
    @Test fun compoundAnnual() = checkAnswer("compound interest on 1000 at 10% for 2 years",
        "Annual compounding · Interest ₹210 · Total ₹1210")
    @Test fun compoundNoGrowth() = contains("compound interest 5000 at 0% for 30 months", "Interest ₹0 · Total ₹5000")
    @Test fun compoundDoesNotMisreadMonthlyDeposits() = declines("compound interest 2000 per month at 10% for 1 year")
    @Test fun compoundCappedHorizon() = contains("compound interest 2000 at 1% for 51 years", "1–600 months")

    @Test fun lakh() = checkAnswer("5 lakh", "5 lakh = 500000")
    @Test fun crore() = checkAnswer("1.5 crore", "1.5 crore = 15000000")
    @Test fun thousand() = checkAnswer("25 thousand", "25 thousand = 25000")
    @Test fun compoundNumberWords() = contains("twenty five thousand", "= 25000")
    @Test fun lacAlternateSpelling() = contains("five lacs", "= 500000")
    @Test fun percentOfScaledAmount() = checkAnswer("10% of 1.5 crore", "10% of 15000000 is 1500000")
    @Test fun gstUsesNativeDigits() = contains("add १८% gst to ५ लाख", "₹590000")
    @Test fun decimalCentsOnScaledAmount() = contains("1.25001 thousand", "= 1250.01")
    @Test fun malformedGroupingIsNotConcatenated() = declines("10% of 5,00,00")
    @Test fun westernGrouping() = checkAnswer("1,000,000 - 1", "1000000 - 1 = 999999")
    @Test fun mixedScales() = checkAnswer("2 lakh + 1.5 thousand", "200000 + 1500 = 201500")
    @Test fun indianGrouping() = checkAnswer("12,34,567 + 1", "1234567 + 1 = 1234568")
    @Test fun excessiveDigitsDeclined() = declines("9".repeat(200) + " * 7")
    @Test fun noPartialMathOnSensitiveText() = declines("read OTP 456789 and 10% of 100")
    @Test fun discountCannotBecomeNegative() = contains("120% off 1000", "0 to 100%")
    @Test fun zeroDivisionOnScaledInput() = checkAnswer("1 crore / 0", "Cannot divide by zero.")

    @Test fun tippedSplit() = checkAnswer("split 2400 among 4 with 10% tip", "Including 10% tip, ₹2640 split 4 ways is ₹660 each")
    @Test fun fractionalTip() = contains("split 100 between 3 people with 12.5 percent tip", "₹37.5 each")
    @Test fun splitZeroPeopleEvenWithTip() = checkAnswer("split 2400 among 0 with 10% tip", "Cannot divide by zero.")
    @Test fun splitWholePeopleOnly() = declines("split 500 among 2.5 people")
    @Test fun splitMalformedTipDeclined() = declines("split 2400 among 4 with 10 dollars tip")
    @Test fun splitTrailingInstructionDeclined() = declines("split 2400 among 4 and enter PIN")

    @Test fun bmiCmKg() = checkAnswer("bmi height 175 weight 70", "BMI 22.86 kg/m²")
    @Test fun bmiMetres() = checkAnswer("bmi height 1.75 m weight 70 kg", "BMI 22.86 kg/m²")
    @Test fun bmiZeroHeight() = contains("bmi height 0 weight 70", "Check height")
    @Test fun bmiMissingUnitDoesNotGuessMetres() = contains("bmi height 1.75 weight 70", "Check height")
    @Test fun bmiIncompatibleUnit() = declines("bmi height 175 cm weight 150 pounds")
    @Test fun restingEnergyMale() = contains("bmr male height 175 weight 70 age 30", "1649 kcal/day")
    @Test fun restingEnergyFemale() = contains("bmr height 175 cm weight 70 kg age 30 female", "1483 kcal/day")
    @Test fun noEnergyEstimateForChild() = contains("bmr female height 135 weight 40 age 12", "19 to 78")
    @Test fun noSexAssumptionForEnergy() = contains("bmr height 175 weight 70 age 30", "Use one sex")
    @Test fun waterIncludesFood() = contains("daily water intake target", "including food and drinks")
    @Test fun waterWeightIsNotAPrescription() = contains("water target for 70kg", "Individual needs vary")
    @Test fun waterFemaleReference() = contains("water intake for female", "2 L daily")
    @Test fun waterMaleReference() = contains("water goal for male", "2.5 L daily")
    @Test fun paceKm() = checkAnswer("pace for 5 km in 28 minutes", "5:36 min/km")
    @Test fun paceMiles() = checkAnswer("pace 6 miles in 1 hour", "10:00 min/mile")
    @Test fun paceRoundsIntoNextMinute() = checkAnswer("pace for 1 km in 359.8 seconds", "6:00 min/km")
    @Test fun paceZeroDistance() = contains("pace for 0 km in 20 minutes", "positive")
    @Test fun paceZeroTime() = contains("pace for 5 km in 0 minutes", "positive")

    @Test fun squareFeet() = checkAnswer("convert 100 sq ft to sq meter", "100 sq ft = 9.29 sq m")
    @Test fun squareMetres() = checkAnswer("convert 10 square metres to square feet", "10 sq m = 107.64 sq ft")
    @Test fun metricAreaSymbol() = contains("convert 20 m² to ft²", "215.28 sq ft")
    @Test fun areaAcres() = contains("convert 10 acres to hectares", "4.05 ha")
    @Test fun areaHectares() = contains("convert 10 hectares to acres", "24.71 acres")
    @Test fun storageSmallResult() = checkAnswer("1 MB to GB", "1 MB = 0.001 GB")
    @Test fun storageGigabytes() = checkAnswer("convert 5 gigabytes to megabytes", "5 GB = 5000 MB")
    @Test fun binaryScaleExplicit() = checkAnswer("1 GiB in MiB", "1 GiB = 1024 MiB")
    @Test fun speedKph() = checkAnswer("100 km/h to mph", "100 km/h = 62.14 mph")
    @Test fun speedMph() = checkAnswer("60 mph to km/h", "60 mph = 96.56 km/h")
    @Test fun massGrams() = checkAnswer("convert 100 grams to oz", "100 g = 3.53 oz")
    @Test fun massOunces() = checkAnswer("convert 1 ounce to grams", "1 oz = 28.35 g")
    @Test fun fluidOuncesStaySeparate() = checkAnswer("1 L to oz", "1 L = 33.81 US fl oz")
    @Test fun noMassFromFluid() = declines("10 fluid ounces to grams")
    @Test fun noMixingSpeedAndDistance() = declines("60 mph to km")
    @Test fun noCurrencyAsMass() = declines("250 inr to kg")
    @Test fun dirhamToRupees() = contains("100 AED to INR", "2529.47 INR")
    @Test fun rupeesToDirham() = contains("1000 rupees to dirhams", "39.53 AED")
    @Test fun rupeesToSingapore() = contains("1000 INR to SGD", "13.99 SGD")
    @Test fun singaporeToRupees() = contains("100 SGD to INR", "7150.15 INR")
    @Test fun yenToRupees() = contains("100 yen to INR", "57.39 INR")
    @Test fun rupeesToYen() = contains("1000 INR to JPY", "1742.58 JPY")
    @Test fun rupeesToAustralian() = contains("1000 INR to AUD", "16.5 AUD")
    @Test fun australianToRupees() = contains("100 AUD to INR", "6060.06 INR")
    @Test fun canadianToRupees() = contains("100 CAD to INR", "6477.11 INR")
    @Test fun rupeesToCanadian() = contains("1000 INR to CAD", "15.44 CAD")
    @Test fun exchangeEstimateDated() = contains("convert 25 AED to INR", "estimate · 25 Dec 2026")
    @Test fun noCrossRateWithExampleQuotes() = declines("1 USD to AED")

    @Test fun coinOnlyHeadsOrTails() { repeat(20) { assertTrue(answer("flip a coin") in setOf("Heads", "Tails")) } }
    @Test fun dieBounds() { repeat(20) { assertTrue(answer("roll dice").substringAfterLast(' ').toInt() in 1..6) } }
    @Test fun randomInclusive() = contains("random number between 4 and 4", "· 4")
    @Test fun randomNegativeRange() {
        repeat(20) { assertTrue(answer("random number from -10 to -1").substringAfterLast(' ').toInt() in -10..-1) }
    }
    @Test fun randomInvalidRange() = contains("random number between 2 and 1", "smaller number")
    @Test fun passwordNotSpokenByCalculator() = declines("generate a strong random password")
    @Test fun noNumericMorseForSecrets() = declines("morse code for 123456")
    @Test fun morse() = checkAnswer("morse code for SOS", "... --- ...")
    @Test fun morseWords() = checkAnswer("spell HI ME in morse", ".... .. / -- .")
    @Test fun phoneticAlphabet() = checkAnswer("spell Goldy phonetically", "Golf Oscar Lima Delta Yankee")
    @Test fun phoneticWordLimits() = declines("spell " + "a".repeat(49) + " phonetically")

    @Test fun routedEmi() = assertContains(voice("Hey Goldy, emi for 5,00,000 at 9% for 5 years"), "₹10379.18")
    @Test fun routedDecimalCrore() = assertContains(voice("Hey Goldy, 1.5 crore"), "15000000")
    @Test fun routedSpellName() = assertEquals("Golf Oscar Lima Delta Yankee", voice("spell Goldy phonetically"))
    @Test fun routedWorldClock() = assertContains(voice("what time in London"), "London")
    @Test fun routedPace() = assertEquals("5:36 min/km", voice("pace for 5 km in 28 minutes"))
}

class OfflineClockTest {
    private val winter = Instant.parse("2026-12-31T23:30:00Z")
    private val summer = Instant.parse("2026-06-21T12:00:00Z")
    private fun clock(q: String, at: Instant = winter, local: String = "UTC") =
        assertNotNull(OfflineClock.evaluate(q, at, TimeZone.of(local)), q)

    @Test fun countdownTomorrow() = assertEquals("1 day until 2027-01-01", clock("days until 2027-01-01"))
    @Test fun countdownLocalMidnight() = assertEquals("2027-01-01 is today", clock("days until 2027-01-01", local = "Asia/Kolkata"))
    @Test fun countdownPast() = assertEquals("2026-12-30 was 1 day ago", clock("days until 2026-12-30"))
    @Test fun countdownInvalidLeapDay() = assertContains(clock("days until 2027-02-29"), "Check")
    @Test fun countdownLeapYear() = assertContains(clock("days until 2028-03-01", Instant.parse("2028-02-28T00:00:00Z")), "2 days")
    @Test fun londonWinter() = assertEquals("London 23:30 · 2026-12-31", clock("what time in london"))
    @Test fun londonSummer() = assertEquals("London 13:00 · 2026-06-21", clock("what time is it in london", summer))
    @Test fun newYorkWinter() = assertEquals("New York 18:30 · 2026-12-31", clock("time in new york"))
    @Test fun newYorkSummer() = assertEquals("New York 08:00 · 2026-06-21", clock("time in new york", summer))
    @Test fun dubai() = assertEquals("Dubai 03:30 · 2027-01-01", clock("time in dubai"))
    @Test fun tokyo() = assertEquals("Tokyo 08:30 · 2027-01-01", clock("time in tokyo"))
    @Test fun singapore() = assertEquals("Singapore 07:30 · 2027-01-01", clock("time in singapore"))
    @Test fun midnightIst() = assertContains(clock("12 am ist to utc"), "UTC 18:30 · 2026-12-31")
    @Test fun noonIst() = assertContains(clock("12 pm ist to dubai"), "Dubai 10:30")
    @Test fun halfHourConversion() = assertContains(clock("convert 9:30 am ist to new york", summer), "New York 00:00")
    @Test fun previousDay() = assertContains(clock("1:15 ist to london on 2026-01-01"), "London 19:45 · 2025-12-31")
    @Test fun forwardDstGap() = assertContains(clock("1:30 london to ist on 2026-03-29"), "skip")
    @Test fun repeatedHour() = assertContains(clock("1:30 new york to ist on 2026-11-01"), "twice")
    @Test fun invalidHour() = assertContains(clock("24:00 ist to dubai"), "Check")
    @Test fun invalidMeridiem() = assertContains(clock("13 pm ist to tokyo"), "Check")
    @Test fun invalidMinutes() = assertContains(clock("14:61 ist to tokyo"), "Check")
    @Test fun unknownCityDeclined() = assertNull(OfflineClock.evaluate("what time in unknown"))
}
