package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.SpeechBacklog
import `in`.goldenskaraoke.sankalp.brain.SpeechSegmenter
import `in`.goldenskaraoke.sankalp.brain.VoiceTurn
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SteadySpeechCaptureTest {
    private class Recorder(pause: Int = 6) {
        val starts = mutableListOf<Long>()
        val clips = mutableListOf<SpeechSegmenter.Clip>()
        val stream = SpeechSegmenter { starts += it; pause }
        private var clock = 0L

        fun write(rms: Int, length: Int = 1600, playing: Boolean = false, cooling: Boolean = false,
            muted: Boolean = false, chunk: Int = 1600) {
            var remaining = length
            while (remaining > 0) {
                val n = minOf(chunk, remaining, stream.remaining)
                stream.writeFrame.fill(rms.toShort(), stream.offset, stream.offset + n)
                stream.accept(n, clock / 16, playing, cooling, muted)?.let { clips += it }
                remaining -= n
                clock += n
            }
        }

        fun silence(frames: Int, chunk: Int = 1600) = repeat(frames) { write(0, chunk = chunk) }
        fun word(frames: Int, chunk: Int = 1600, gain: Int = 500) =
            repeat(frames) { write(gain + 81 * (it % 3), chunk = chunk) }
    }

    @Test fun aRecognisedLocalWakeMayFinishAtFourQuietFrames() {
        val r = Recorder()
        r.stream.earlyWakeEnabled = true
        r.stream.earlyWakeMatch = { true }
        r.silence(6); r.word(8); r.silence(3)
        assertTrue(r.clips.isEmpty())
        r.silence(1)
        assertTrue(r.clips.single().earlyWake)
        assertEquals(4, r.clips.single().silentFrames)
    }

    @Test fun wakeFirstCompletesOnlyAfterAMatchedPauseAndWipesNonMatches() {
        for (chunk in listOf(1, 259, 1600)) {
            val r = Recorder()
            r.stream.wakeFirst = true
            r.stream.earlyWakeEnabled = true
            r.stream.earlyWakeMatch = { true }
            r.word(9, chunk); r.silence(1, chunk)
            assertTrue(r.clips.isEmpty())
            r.silence(1, chunk)
            assertTrue(r.clips.single().earlyWake)
            assertEquals(2, r.clips.single().silentFrames)
            val normal = Recorder()
            normal.stream.wakeFirst = true
            normal.stream.earlyWakeEnabled = true
            var snapshot: ByteArray? = null
            normal.stream.earlyWakeMatch = { snapshot = it; false }
            normal.word(9, chunk); normal.silence(8, chunk)
            assertTrue(normal.clips.isEmpty())
            assertTrue(snapshot!!.all { it == 0.toByte() })
            normal.word(4, chunk); normal.silence(9, chunk)
            assertEquals(30 * 3200, normal.clips.single().pcm.size)
        }
    }

    @Test fun wakeFirstLongPauseSettingOnlyShortensAnIsolatedMatch() {
        for (matches in listOf(true, false)) {
            val r = Recorder(11)
            r.stream.wakeFirst = true
            r.stream.earlyWakeEnabled = true
            r.stream.earlyWakeMatch = { matches }
            r.word(7); r.silence(4)
            assertEquals(matches, r.clips.isNotEmpty())
            if (!matches) r.silence(7)
            assertEquals(matches, r.clips.single().earlyWake)
        }
    }

    @Test fun nonMatchesRemainIntactAndWipeThePreview() {
        val r = Recorder()
        var candidate: ByteArray? = null
        r.stream.earlyWakeEnabled = true
        r.stream.earlyWakeMatch = { candidate = it; false }
        r.silence(6); r.word(8); r.silence(5); r.word(5); r.silence(9)
        assertTrue(candidate!!.all { it == 0.toByte() })
        assertFalse(r.clips.single().earlyWake)
        assertEquals(9,r.clips.single().silentFrames)
    }

    @Test fun noEarlyChimeDuringFollowUpOrRelaxedCapture() {
        for (pause in listOf(8,11)) {
            val r = Recorder(pause)
            var attempts = 0
            r.stream.earlyWakeEnabled = true
            r.stream.earlyWakeMatch = { attempts++; true }
            r.word(10); r.silence(11)
            assertFalse(r.clips.single().earlyWake)
            assertEquals(0, attempts)
        }
    }

    @Test fun onlyAnIsolatedLocalWakeMaySkipTheNetworkQueue() {
        for (flags in 0 until 128) {
            fun bit(n: Int) = flags and (1 shl n) != 0
            val fast = HandsFreePolicy.priorityWake(bit(0), bit(1), bit(2), bit(3), bit(4), bit(5), bit(6))
            assertEquals(flags == 3, fast)
            if (fast) {
                assertFalse(HandsFreePolicy.allowTranscription(bit(0), false, false, true, false, false))
                assertFalse(HandsFreePolicy.allowTranscription(bit(0), true, true, true, false, false))
            }
        }
    }

    @Test fun wakeFirstNeverUploadsIdleSpeechOrAPartialCapture() {
        repeat(64) { bits ->
            val flags = BooleanArray(6) { bits and (1 shl it) != 0 }
            val result = HandsFreePolicy.allowTranscription(flags[0],flags[1],flags[2],flags[3],flags[4],flags[5])
            if (flags[0]) assertFalse(result)
            else if (flags[1] || flags[2]) assertEquals(flags[3] && !flags[4] && !flags[5],result)
            else assertTrue(result)
        }
    }

    @Test fun shortReadsNeverAcceleratePauseDetection() {
        fun render(chunk: Int): SpeechSegmenter.Clip {
            val r = Recorder()
            r.silence(8, chunk)
            r.word(8, chunk)
            r.silence(7, chunk)
            assertTrue(r.clips.isEmpty())
            r.word(10, chunk)
            r.silence(9, chunk)
            return r.clips.single()
        }
        val whole = render(1600)
        for (n in listOf(1, 17, 160, 240, 400, 517, 1599)) {
            val short = render(n)
            assertEquals(whole.onsetMs, short.onsetMs)
            assertContentEquals(whole.pcm, short.pcm)
        }
    }

    @Test fun preRollPreservesQuietOnsetAndWordTail() {
        val r = Recorder()
        r.silence(8)
        r.write(93)
        r.word(4)
        r.write(87)
        r.silence(5)
        val clip = r.clips.single()
        assertEquals(900L, clip.onsetMs)
        assertEquals(93, clip.pcm[4 * 3200].toInt())
        assertEquals(87, clip.pcm[9 * 3200].toInt())
        assertFalse(clip.stopOnly)
    }

    @Test fun shortWakesKeepExistingLatency() {
        val r = Recorder()
        r.word(4)
        r.silence(5)
        assertTrue(r.clips.isEmpty())
        r.silence(1)
        assertEquals(1, r.clips.size)
    }

    @Test fun sustainedSpeechSurvivesAnEightFramePause() {
        val r = Recorder()
        r.word(6)
        r.silence(8)
        r.word(7)
        r.silence(9)
        assertEquals(1, r.starts.size)
        assertEquals(1, r.clips.size)
    }

    @Test fun relaxedModeAllowsOneSecondBetweenWords() {
        val r = Recorder(pause = 11)
        r.word(5)
        r.silence(10)
        r.word(8)
        r.silence(11)
        assertEquals(1, r.clips.size)
        assertEquals(1, r.starts.size)
    }

    @Test fun distinctTurnsRemainDistinct() {
        val r = Recorder()
        r.word(7)
        r.silence(10)
        r.word(8)
        r.silence(10)
        assertEquals(2, r.clips.size)
        assertTrue(r.clips[0].onsetMs < r.clips[1].onsetMs)
    }

    @Test fun steadyNoiseAtStartupDoesNotFillTheUtteranceLimit() {
        val r = Recorder()
        repeat(300) { r.write(340 + (it % 5) * 6) }
        assertTrue(r.clips.isEmpty())
        r.word(9, gain = 1300)
        repeat(10) { r.write(350) }
        val clip = r.clips.single()
        assertTrue(clip.pcm.size < 32_000 * 3)
        assertFalse(clip.stopOnly)
    }

    @Test fun louderStationaryNoiseStillAllowsAStrongerUtterance() {
        val r = Recorder()
        repeat(50) { r.write(740 + it % 5 * 5) }
        assertTrue(r.clips.isEmpty())
        r.word(9, gain = 3400)
        repeat(20) { r.write(750) }
        assertFalse(r.clips.single().stopOnly)
    }

    @Test fun quietSpeakerAfterFanStopsCanStillStart() {
        val r = Recorder()
        repeat(25) { r.write(400) }
        r.silence(10)
        r.word(4, gain = 172)
        r.silence(7)
        assertEquals(1, r.clips.size)
        assertFalse(r.clips.single().stopOnly)
    }

    @Test fun manualMicAndCooldownErasePartialFrames() {
        val r = Recorder()
        r.write(4444, length = 800)
        r.write(4444, length = 800, muted = true)
        assertEquals(0, r.stream.offset)
        r.write(1234)
        r.write(2000, cooling = true)
        r.word(4)
        r.silence(6)
        val clip = r.clips.single()
        assertEquals(300L, clip.onsetMs)
        assertEquals(10 * 3200, clip.pcm.size)
        assertEquals(420L, HandsFreePolicy.COOLDOWN_MS)
    }

    @Test fun playbackInOnlyPartOfOneReadMakesTheWholeClipStopOnly() {
        val r = Recorder()
        r.write(1000, length = 400, playing = true)
        r.write(1000, length = 1200, cooling = true)
        repeat(3) { r.write(1100, cooling = true) }
        r.silence(6)
        val clip = r.clips.single()
        assertTrue(clip.stopOnly)
        for (text in listOf("Hey Goldy open camera", "start talking", "give me a minute")) {
            assertEquals(HandsFreePolicy.Route.IGNORE,
                HandsFreePolicy.route(text, true, clip.stopOnly, true, true, true))
        }
        assertEquals(HandsFreePolicy.Route.STOP,
            HandsFreePolicy.route("Goldy stop", true, clip.stopOnly, true, true, true))
    }

    @Test fun overlappingPlaybackPreservesSoftFirstFrameOfStopRequest() {
        val r = Recorder()
        r.write(240, playing = true)
        r.write(280, playing = true)
        repeat(6) { r.write(0, cooling = true) }
        assertTrue(r.clips.single().stopOnly)
        assertEquals(8 * 3200, r.clips.single().pcm.size)
    }

    @Test fun truncatedClipAndItsContinuationCannotIssueCommands() {
        val r = Recorder()
        r.word(140)
        r.silence(10)
        r.word(4)
        r.silence(8)
        assertEquals(listOf(true, true, false), r.clips.map { it.stopOnly })
        assertEquals(130 * 3200, r.clips.first().pcm.size)
    }

    @Test fun singleClickDoesNotProduceAClip() {
        val r = Recorder()
        r.write(2000)
        r.silence(12)
        assertTrue(r.clips.isEmpty())
    }

    private class Pending(val at: Long, val protectedClip: Boolean = false) {
        val sample = byteArrayOf(1)
    }

    private fun queue() = SpeechBacklog<Pending>({ it.at }, { it.protectedClip }) { it.sample.fill(0) }

    @Test fun queuePreservesTwoPendingClipsInOrder() {
        val q = queue()
        val one = Pending(1000)
        val two = Pending(2000)
        q.add(one)
        q.add(two)
        assertTrue(q.take(2500) === one)
        assertTrue(q.take(3300) === two)
        assertNull(q.take(3400))
    }

    @Test fun queueWipesReplacedAndExpiredAudio() {
        val q = queue()
        val discarded = Pending(100)
        val expired = Pending(200)
        val current = Pending(300)
        q.add(discarded)
        q.add(expired)
        q.add(current)
        assertEquals(0, discarded.sample[0].toInt())
        assertTrue(q.take(3701) === current)
        assertEquals(0, expired.sample[0].toInt())
        assertNull(q.take(3801))
    }

    @Test fun interruptionClipsSurviveBackpressureAndStopClearsEverything() {
        val q = queue()
        val first = Pending(100, true)
        val second = Pending(200, true)
        val later = Pending(300)
        q.add(first)
        q.add(second)
        q.add(later)
        assertEquals(0, later.sample[0].toInt())
        assertEquals(1, first.sample[0].toInt())
        q.clear()
        assertEquals(0, first.sample[0].toInt())
        assertEquals(0, second.sample[0].toInt())
        assertNull(q.take(400))
    }

    @Test fun olderAudioCannotBorrowANewWakeOrAnotherAccount() {
        val turn = VoiceTurn("account", 1000L, 7000L)
        assertFalse(turn.covers("account", 999L))
        assertTrue(turn.covers("account", 1000L))
        assertFalse(turn.covers("other", 1300L))
        assertFalse(turn.covers("account", 7000L))
        assertFalse(VoiceTurn("", 0, 8000).covers("", 10L))
    }

    @Test fun cameraRequiresSamePreviewWindowAndExactSceneQuestion() {
        val turn = VoiceTurn("owner", 1420L, 7420L)
        val other = VoiceTurn("owner", 1420L, 7420L)
        assertTrue(turn.acceptsCamera(turn, "owner", 1500L, 1700L, true))
        assertFalse(turn.acceptsCamera(other, "owner", 1500L, 1700L, true))
        assertFalse(turn.acceptsCamera(turn, "owner", 1419L, 1700L, true))
        assertFalse(turn.acceptsCamera(turn, "other", 1500L, 1700L, true))
        assertFalse(turn.acceptsCamera(turn, "owner", 1500L, 7420L, true))
        assertFalse(turn.acceptsCamera(turn, "owner", 1500L, 1700L, false))
    }

    @Test fun shortPhraseOwnerCheckCannotAuthorizeCloudAudio() {
        for (bits in 0 until 32) {
            val eligible = bits and 1 != 0
            val paired = bits and 2 != 0
            val matched = bits and 4 != 0
            val shortApproved = bits and 8 != 0
            val fullApproved = bits and 16 != 0
            var shortChecks = 0
            var fullChecks = 0
            val result = HandsFreePolicy.destination(eligible, paired, {
                assertTrue(eligible)
                matched
            }, { shortChecks++; shortApproved }, { fullChecks++; fullApproved })
            val phrase = eligible && matched
            val shortPath = paired && phrase
            assertEquals(if (shortPath) 1 else 0, shortChecks)
            assertEquals(if (shortPath) 0 else 1, fullChecks)
            val approved = if (shortPath) shortApproved else fullApproved
            val expected = when {
                !approved -> HandsFreePolicy.Destination.DROP
                phrase -> HandsFreePolicy.Destination.ACKNOWLEDGE
                else -> HandsFreePolicy.Destination.TRANSCRIBE
            }
            assertEquals(expected, result)
            if (result == HandsFreePolicy.Destination.TRANSCRIBE) {
                assertTrue(fullApproved)
                assertEquals(0, shortChecks)
            }
        }
    }

    @Test fun everyFollowUpNeedsAnIndependentCommandCheck() {
        val ack = HandsFreePolicy.destination(true, true, { true }, { true }, { error("Unexpected full check") })
        assertEquals(HandsFreePolicy.Destination.ACKNOWLEDGE, ack)
        for (activeCamera in listOf(true, false)) {
            val next = HandsFreePolicy.destination(activeCamera, true, { false },
                { error("A different speaker cannot borrow the preceding wake") }, { false })
            assertEquals(HandsFreePolicy.Destination.DROP, next)
        }
    }
}
