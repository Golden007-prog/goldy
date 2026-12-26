package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import `in`.goldenskaraoke.sankalp.brain.VoiceFrameBuffer
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class VoiceDispatchPerformanceTest {
    private fun parse(text: String) = BasicActions90kEngine.parseBasicIntent(text)

    private fun verifyCamera(op: String, vararg commands: String) {
        for (command in commands) {
            val intent = assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(command), command)
            assertEquals(op, intent.op, command)
            if (op != "goldy_vision") assertEquals("", intent.question)
        }
    }

    @Test fun opensDefaultCameraForPhotoRequests() {
        verifyCamera("native_camera", "Hey Goldy, open camera!", "camera", "please open my camera for me",
            "open the camera app", "launch rear camera", "start back camera", "open native camera",
            "take a photo", "capture a picture", "click a photo", "snap a pic", "take a photograph")
    }

    @Test fun cameraCommandsRecognizeRegionalSpeech() {
        verifyCamera("native_camera", "camera kholo", "photo lo", "ক্যামেরা খোলো", "ছবি তোলো", "कैमरा खोलो",
            "फोटो खींचो", "கேமரா திற", "కెమెరా తెరువు", "कॅमेरा उघड", "કેમેરા ખોલો", "ಕ್ಯಾಮೆರಾ ತೆರೆ",
            "ക്യാമറ തുറക്കൂ", "ਕੈਮਰਾ ਖੋਲ੍ਹੋ", "କ୍ୟାମେରା ଖୋଲ")
    }

    @Test fun frontAndVideoRequestsPreserveMode() {
        verifyCamera("selfie", "take a selfie", "open the front camera", "switch to selfie camera")
        verifyCamera("video_camera", "record video", "shoot a video", "open video camera", "open camcorder")
    }

    @Test fun explicitQuestionsStayIntactForAnalysis() {
        for (command in listOf("scan product", "what is this product", "open camera and explain this",
            "scan this page", "read this page with my camera", "open camera and read this page",
            "open camera and identify this bottle, how do I use it")) {
            assertTrue(BasicActions90kEngine.isContextQuestion(command), command)
            assertNull(LocalCommands.handle(command, { null }) { error("Unexpected macro step") })
            val intent = assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(command))
            assertEquals("goldy_vision", intent.op)
            assertEquals(command, intent.question)
        }
    }

    @Test fun screenReadingAndQrHaveDistinctRoutes() {
        assertEquals("read_screen", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(parse("read this page")).mode)
        verifyCamera("qr_scanner", "scan QR", "scan this QR code", "open Google Lens")
        verifyCamera("torch_on", "turn on flashlight")
        verifyCamera("torch_off", "torch off")
    }

    @Test fun literalAndNegatedRequestsCannotOpenCamera() {
        for (text in listOf("type take a selfie", "write record video", "type open front camera", "note scan QR",
            "don't take a photo", "never record video", "don't open the camera", "search for front camera")) {
            assertFalse(parse(text) is BasicVoiceIntent.HardwareCameraTorch, text)
        }
    }

    @Test fun stopAndPaymentProtectionPrecedeAllCameraRoutes() {
        assertEquals(BasicVoiceIntent.EmergencyStop, parse("Goldy stop, open camera"))
        for (command in listOf("open camera then tap Pay", "scan product and then type OTP 123456",
            "take a photo and then click Checkout")) {
            assertEquals(LocalCommands.BLOCKED, LocalCommands.handle(command, { null }) { error("Unsafe step") })
            assertTrue(assertIs<BasicVoiceIntent.ClickOnScreen>(parse(command)).paymentBlocked)
        }
    }

    @Test fun cameraRequiresAVerifiedWakeOutsideCallsAndPlayback() {
        fun route(verified: Boolean = true, playing: Boolean = false, call: Boolean = false) =
            HandsFreePolicy.route("Hey Goldy, take a photo", verified, playing, false, false, call)
        assertEquals(HandsFreePolicy.Route.IGNORE, route(verified = false))
        assertEquals(HandsFreePolicy.Route.IGNORE, route(playing = true))
        assertEquals(HandsFreePolicy.Route.IGNORE, route(call = true))
        assertEquals(HandsFreePolicy.Route.COMMAND, route())
    }

    @Test fun preRollWrapsAndSpeechUsesRemainingCapacityInOrder() {
        val frames = VoiceFrameBuffer(1, 4)
        val first = frames.writeFrame
        for (i in 1..8) {
            frames.writeFrame[0] = i.toShort()
            frames.commit(1, 2)
        }
        assertTrue(first === frames.writeFrame)
        assertEquals(2, frames.size)
        for (i in 9..10) {
            frames.writeFrame[0] = i.toShort()
            frames.commit(1, 4)
        }
        assertContentEquals(byteArrayOf(7, 0, 8, 0, 9, 0, 10, 0), frames.pcm16())
    }

    @Test fun shortReadsAndResetCannotLeakPriorSamples() {
        val frames = VoiceFrameBuffer(3, 1)
        shortArrayOf(Short.MIN_VALUE, Short.MAX_VALUE, -1).copyInto(frames.writeFrame)
        frames.commit(3, 1)
        val snapshot = frames.pcm16()
        frames.clear()
        assertEquals(0, frames.pcm16().size)
        frames.writeFrame[0] = 258
        frames.commit(1, 1)
        assertContentEquals(byteArrayOf(2, 1), frames.pcm16())
        assertContentEquals(byteArrayOf(0, -128, -1, 127, -1, -1), snapshot)
        assertFailsWith<IllegalArgumentException> { frames.commit(4, 1) }
    }

    private fun syntheticPcm() = ShortArray(32_000) { i ->
        (10_000 * sin(2 * PI * i * 167 / 16_000) + 3_500 * cos(2 * PI * i * 575 / 16_000)).toInt().toShort()
    }

    @Test fun voiceprintCompatibleWithPreviousEnrolment() {
        // Captured with the previous 5.1.1 extractor for the same synthetic waveform.
        val reference = floatArrayOf(0.59903616f, 0.0029410685f, 0.08795363f, 0.03578568f, 1.6570688E-4f,
            0.96585953f, -0.0653084f, -0.048534505f, -0.070989884f, -0.070934616f, -0.07099464f,
            -0.071010575f, -0.07100853f, -0.07101001f, -0.07101606f, -0.071013786f, -0.07101116f,
            -0.071003236f, -0.071010515f, -0.07101364f)
        val actual = assertNotNull(HandsFreePolicy.extractVoiceprint(syntheticPcm()))
        for (i in reference.indices) assertEquals(reference[i], actual[i], 0.00001f, "band $i")
        assertTrue(HandsFreePolicy.similarity(reference, actual) >= HandsFreePolicy.MIN_SIMILARITY)
    }

    @Test fun silenceAndTooShortSpeechFailClosed() {
        assertNull(HandsFreePolicy.extractVoiceprint(ShortArray(32_000)))
        assertNull(HandsFreePolicy.extractVoiceprint(syntheticPcm().copyOf(1_600)))
        assertNull(HandsFreePolicy.extractVoiceprint(syntheticPcm().copyOf(12_000), minFrames = 32))
    }

    @Test fun warmCommandDispatchAndVoiceprintTimings() {
        val commands = listOf("Hey Goldy, open YouTube for me.", "Hi Goldy, open camera", "Goldy, take a photo",
            "Hey Goldy, go back", "Hey Goldy, scroll down", "Goldy, set a timer for 5 minutes",
            "Goldy, open camera what is this product", "Hey Goldy, open Focus", "Hey Goldy, tap Pay now",
            "Hey Goldy, volume up", "Goldy, find the best architects near me", "Goldy stop")
        val pcm = syntheticPcm()
        fun measure(name: String, rounds: Int, run: (Int) -> Boolean): Double {
            repeat(rounds / 2) { assertTrue(run(it)) }
            val times = LongArray(rounds) {
                val start = TimeSource.Monotonic.markNow()
                val ok = run(it)
                val ns = start.elapsedNow().inWholeNanoseconds
                assertTrue(ok)
                ns
            }
            times.sort()
            val avgUs = times.average() / 1000.0
            println("$name n=$rounds mean_us=$avgUs p50_us=" + times[rounds / 2] / 1000.0 +
                " p95_us=" + times[rounds * 95 / 100] / 1000.0)
            return avgUs
        }
        assertTrue(measure("wake", 12_000) { WakeWordMatcher.extractAfterWake(commands[it % commands.size]).first } < 2000)
        assertTrue(measure("parse", 6_000) { parse(commands[it % commands.size]) != null } < 2000)
        measure("voiceprint_2s", 60) { HandsFreePolicy.extractVoiceprint(pcm) != null }
    }
}
