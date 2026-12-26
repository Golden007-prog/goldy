package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.*
import `in`.goldenskaraoke.sankalp.ui.formatPrivatePassword
import kotlin.random.Random
import kotlin.test.*
import kotlin.time.TimeSource

class AdversarialFuzz10kTest {
    private val calls = mutableListOf<String>()
    private fun route(text: String) = LocalCommands.handle(text, life = {
        if (LifeCommands.matches(it)) { calls += "life"; "Recorded." } else null
    }) {
        calls += it::class.simpleName.orEmpty()
        when (it) {
            is BasicVoiceIntent.InAppControl -> "${LocalCommands.NAV}${it.routeOrOp}|${it.confirmation}"
            is BasicVoiceIntent.InstantMathOrConvert -> it.answerText
            else -> "Acted."
        }
    }

    @Test fun macroThemeThenBooks() {
        assertTrue(route("switch to white mode and open Books")!!.startsWith("__NAV__:theme:light,life:books|"))
        assertEquals(listOf("InAppControl", "InAppControl"), calls)
    }
    @Test fun macroCommasAndWakeWord() {
        assertTrue(route("Hey Goldy, vibrate mode, open Focus")!!.startsWith("__NAV__:life:focus|"))
        assertEquals(listOf("AudioMediaControl", "InAppControl"), calls)
    }
    @Test fun macroTimerAndDnd() {
        route("set timer for 20 minutes and turn on do not disturb")
        assertEquals(listOf("SetAlarmOrTimer", "OpenSettingsPanel"), calls)
    }
    @Test fun macroPreservesAmounts() {
        route("saved 1,00,000 rupees and then open money saver")
        assertEquals(listOf("life", "InAppControl"), calls)
    }
    @Test fun macroPreservesTaskTitle() {
        route("add task buy milk and honey, bread")
        assertEquals(listOf("life"), calls)
    }
    @Test fun macroDictationIsLiteral() {
        assertNull(route("type for me hello, open books"))
        assertTrue(calls.isEmpty())
    }
    @Test fun macroRejectsUnknownStep() {
        assertEquals(LocalCommands.UNSUPPORTED, route("drank water and then xyzzy"))
        assertTrue(calls.isEmpty())
    }
    @Test fun macroCannotCall() {
        assertEquals(LocalCommands.UNSUPPORTED, route("drank water and call 112"))
        assertTrue(calls.isEmpty())
    }
    @Test fun macroStopsFirst() {
        assertEquals("__STOP__", route("open books and then stop"))
        assertTrue(calls.isEmpty())
    }
    @Test fun macroLengthBound() {
        assertEquals(LocalCommands.UNSUPPORTED, route(List(6) { "open books" }.joinToString(", ")))
        assertTrue(calls.isEmpty())
    }
    @Test fun privateGeneratorNeverReturnsSecret() {
        assertEquals("__NAV__:sheet:password|Keep your password private.", route("generate a strong random password"))
        assertEquals(64, formatPrivatePassword(ByteArray(64) { it.toByte() }).toSet().size)
        assertEquals(24, formatPrivatePassword(ByteArray(24)).length)
    }
    @Test fun phrasebookIsLocal() = assertTrue(route("open phrasebook")!!.startsWith("__NAV__:sheet:phrases|"))
    @Test fun emergencyCardIsLocal() = assertTrue(route("open emergency card")!!.startsWith("__NAV__:sheet:travel|"))
    @Test fun randomRangeIsNotMacro() = assertNull(route("random number between 3 and 12"))
    @Test fun micLevelFollowsSignedSamplesAndResets() {
        VoiceLevel.reset()
        VoiceLevel.pcm16(byteArrayOf(0, -128, -1, 127, 14), 5)
        val peak = VoiceLevel.amplitude
        assertTrue(peak in 0.5f..1f)
        VoiceLevel.pcm16(ByteArray(4), 4)
        assertTrue(VoiceLevel.amplitude in 0f..peak && VoiceLevel.amplitude < peak)
        VoiceLevel.reset()
        assertEquals(0f, VoiceLevel.amplitude)
    }
    @Test fun fuzzyBoundariesAndLanguages() {
        val rng = Random(812)
        val noise = listOf("", " ", "?!", "।", "hey Goldy, ", "জল", "०", "Hello", "نہیں", "💬", "\u200d", "\n", "தமிழ்", "कृपया", "kholo", "੧੨੩", "ଓଡ଼ିଆ")
        val commands = listOf("open x", "vibrate mode", "log reading", "open books", "డయల్", "ಪಾನಿ", "१२% of २०", "saved 100", "add task", "ram", "", "എത്ര", "મદદ", "0/0", "list my tasks", "morse code for SOS")
        repeat(5_000) { i ->
            val input = when (i % 5) {
                0 -> noise.random(rng) + commands.random(rng) + noise.random(rng)
                1 -> commands.random(rng) + " and then " + noise.random(rng) + commands.random(rng)
                2 -> noise.random(rng).repeat(i % 18) + i + " " + commands.random(rng)
                3 -> List(i % 9) { noise.random(rng) }.joinToString(",")
                else -> "हे गोल्डी " + commands.random(rng) + " " + rng.nextInt()
            }
            val local = route(input)
            if (local == null) BasicActions90kEngine.parseBasicIntent(input)
            val matches = Omni500kFeatureEngine.searchFeatures(input, limit = 4)
            assertTrue(matches.size <= 4)
            assertEquals(matches.size, matches.distinctBy { it.instantCommand }.size)
        }
        println("Completed 5000 multilingual and noisy command cases")
    }
    @Test fun paymentAndOtpFuzzNeverExecutesAnyStep() {
        val starts = listOf("drank water", "switch to white mode", "open books", "saved 500 rupees", "log reading")
        val joins = listOf(" and then ", " and ", ", ", ",")
        val blocked = listOf("tap Pay", "click UPI", "enter PIN", "tap place order", "press checkout",
            "type OTP", "type CVV", "tap भुगतान", "tap PayNow", "tap পেমেন্ট")
        repeat(5_000) { i ->
            val code = (10000000 + i).toString().takeLast(4 + i % 5)
            val action = blocked[i % blocked.size]
            val prefix = starts[(i / 10) % starts.size]
            val join = joins[(i / 50) % joins.size]
            val unsafe = "$action $code"
            val input = if (i % 3 == 0) unsafe + join + prefix else prefix + join + unsafe
            val result = route(input)
            assertEquals(LocalCommands.BLOCKED, result, "Case $i")
            assertTrue(calls.isEmpty(), "A side effect ran before the guard in case $i")
            val digits = if (i % 2 == 0) code.map { '०' + it.digitToInt() }.joinToString(" ") else code
            val redaction = CommandSafety.redactOtp("Bank OTP $digits for login")
            assertTrue(redaction.second && redaction.first.none { it.isDigit() })
        }
        println("Completed 5000 adversarial chains with 5000 bank-code redaction checks")
    }
}

class OfflinePlanExecutionTest {
    @Test fun everyIndexedCommandRoundTripsAndRuns() {
        // A left inverse proves injectivity without a half-million-element set.
        repeat(Omni500kFeatureEngine.totalFeatureCount()) { i ->
            val f = Omni500kFeatureEngine.featureAt(i)
            val request = assertNotNull(OfflinePlans.parse(f.instantCommand))
            assertEquals(i, request.index())
            assertEquals(f.sampleTrigger, f.instantCommand)
            val result = request.run()
            val routed = LocalCommands.handle(f.instantCommand, { error("Unexpected Life mutation") }) {
                error("Unexpected device action for ${f.instantCommand}")
            }
            assertEquals(result, routed, f.instantCommand)
            assertTrue(result.isNotBlank() && "NaN" !in result && "Infinity" !in result)
        }
        println("Executed 524288 distinct planning input pairs across 32 tools")
    }
    @Test fun allRateVariantsUseTheLocalRouter() {
        for (c in Omni500kFeatureEngine.ALL_CLUSTERS) {
            val result = LocalCommands.handle(c.defaultAction, { null }) { error("Unexpected phone action") }
            assertEquals(OfflinePlans.evaluate(c.defaultAction), result, c.defaultAction)
        }
    }
    @Test fun downloadUsesMegabits() = assertTrue(OfflinePlans.evaluate("download 100 mb at 20 mbps")!!.contains("40s"))
    @Test fun workoutExcludesFinalRest() = assertEquals("Total rest 1m 30s", OfflinePlans.evaluate("rest 30 seconds between 4 sets"))
    @Test fun readingRoundsUp() = assertTrue(OfflinePlans.evaluate("finish 51 pages at 25 pages per day")!!.startsWith("3 days"))
    @Test fun preventsZeroRate() = assertNull(OfflinePlans.evaluate("drive 50 km at 0 km per litre"))
    @Test fun rejectsInvalidUnit() = assertNull(OfflinePlans.evaluate("drive 50 km at 10 mph"))
    @Test fun powerHasUnits() = assertTrue(OfflinePlans.evaluate("power 15 wh at 5 watts")!!.contains("3h"))
    @Test fun searchExactPresets() {
        for (i in listOf(0, 42, 120032, 524287)) {
            val f = Omni500kFeatureEngine.featureAt(i)
            assertEquals(f, Omni500kFeatureEngine.searchFeatures(f.instantCommand).single())
            assertEquals(f, Omni500kFeatureEngine.searchFeatures(f.id).single())
        }
    }
    @Test fun emptyLimitIsSafe() {
        assertTrue(Omni500kFeatureEngine.searchFeatures("gst", limit = -1).isEmpty())
        assertTrue(Omni500kFeatureEngine.searchFeatures("", limit = 0).isEmpty())
    }
    @Test fun searchAverageUnderTwoMilliseconds() {
        val queries = listOf("youtube", "gst", "open", "in hindi", "पानी", "", "emergency", "photo", "omni-524288", "drive 50 km at 20 km per litre")
        repeat(100) { Omni500kFeatureEngine.searchFeatures(queries[it % queries.size]) }
        val start = TimeSource.Monotonic.markNow()
        repeat(1000) { Omni500kFeatureEngine.searchFeatures(queries[it % queries.size]) }
        val nanos = start.elapsedNow().inWholeNanoseconds / 1000
        println("Omni search mean across 1000 queries: $nanos ns")
        assertTrue(nanos < 2_000_000L, "Mean $nanos ns")
    }
}
