package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** An acoustic filter for hands-free commands, not proof of identity for sensitive actions. */
object HandsFreePolicy {
    const val COOLDOWN_MS = 420L
    const val MIN_SIMILARITY = 0.86f

    fun decodePrint(value: String): FloatArray? {
        if (value.length !in 41..600 || !value.startsWith('[') || !value.endsWith(']')) return null
        val parts = value.substring(1, value.lastIndex).split(',')
        if (parts.size != 20) return null
        val vector = FloatArray(20)
        for (i in vector.indices) vector[i] = parts[i].trim().toFloatOrNull() ?: return null
        return vector.takeIf(::valid)
    }

    fun valid(vector: FloatArray): Boolean =
        vector.size == 20 && vector.all { it.isFinite() } && vector[0] in 0.24f..1.28f &&
            vector[1] in 0f..1.4f && vector[2] in 0.01f..3.99f && vector[3] in 0.03f..1.01f &&
            vector[4] in 0f..4f && (5..19).sumOf { vector[it].toDouble() * vector[it] } in 0.95..1.05

    fun similarity(reference: FloatArray, probe: FloatArray): Float {
        if (!valid(reference) || !valid(probe)) return 0f
        if (probe[0] / reference[0] !in 0.70f..1.43f) return 0f
        var dot = 0.0
        var a = 0.0
        var b = 0.0
        var spectrum = 0.0
        for (i in reference.indices) {
            val x = reference[i].toDouble()
            val y = probe[i].toDouble()
            dot += x * y
            a += x * x
            b += y * y
            if (i >= 5) spectrum += x * y
        }
        // The first five scalar features must not overwhelm a contradictory spectral envelope.
        if (spectrum < 0.65) return 0f
        return (dot / sqrt(a * b)).coerceIn(0.0, 1.0).toFloat()
    }

    enum class CallCommand { TALK, GIVE_MINUTE, BUSY }

    fun callCommand(text: String): CallCommand? = when (WakeWordMatcher.extractAfterWake(text).second) {
        "start talking", "unmute my mic", "i will talk", "i'll talk", "let me talk",
        "मैं बात करूंगा", "मैं बात करूँगी", "আমি কথা বলব" -> CallCommand.TALK
        "give me a minute", "give me one minute", "just give me a minute", "एक मिनट दो",
        "এক মিনিট দাও" -> CallCommand.GIVE_MINUTE
        "i am busy", "i'm busy", "busy assistant", "मैं व्यस्त हूँ", "আমি ব্যস্ত" -> CallCommand.BUSY
        else -> null
    }

    // 100 ms frames. Let the end of a quieter word survive a brief drop below the onset threshold.
    fun voiceThreshold(noiseFloor: Double, alreadySpeaking: Boolean): Double {
        val floor = noiseFloor.coerceIn(55.0, 1050.0)
        return if (alreadySpeaking) maxOf(105.0, floor * 1.32) else maxOf(145.0, floor * 1.85)
    }

    fun endSilenceFrames(relaxed: Boolean, followUp: Boolean) =
        if (relaxed) 11 else if (followUp) 8 else 6

    // Only the paired, isolated wake path can bypass a pending network response.
    // No command, playback interruption, follow-up audio or call receives priority.
    fun priorityWake(
        pairedCandidate: Boolean, waitingForNetwork: Boolean, busy: Boolean,
        inTurn: Boolean, stopOnly: Boolean, callActive: Boolean, playing: Boolean
    ) = pairedCandidate && waitingForNetwork && !busy && !inTurn && !stopOnly && !callActive && !playing

    fun canChime(capturedAt: Long, lastSpeechAt: Long, playing: Boolean): Boolean =
        !playing && lastSpeechAt <= capturedAt

    enum class Route { IGNORE, STOP, WAKE, DICTATE, COMMAND, CALL }

    enum class Destination { DROP, ACKNOWLEDGE, TRANSCRIBE }

    /** A strict or shortened capture is never allowed to fall through to general transcription.
     * Follow-up, dictation and camera turns are still required to pass the complete speaker check. */
    fun allowTranscription(
        earlyWake: Boolean, privateAtOnset: Boolean, privateNow: Boolean,
        ownerTurn: Boolean, stopOnly: Boolean, callActive: Boolean
    ): Boolean {
        if (earlyWake) return false
        if (!privateAtOnset && !privateNow) return true
        return ownerTurn && !stopOnly && !callActive
    }

    /** Only a matched pair may take the short-phrase owner check. Its result
     * cannot reach the network, even when that check rejects the speaker. */
    inline fun destination(
        eligibleForWake: Boolean, paired: Boolean, matches: () -> Boolean,
        verifyWakeOnly: () -> Boolean, verifyCommand: () -> Boolean
    ): Destination {
        val matched = eligibleForWake && matches()
        val approved = if (matched && paired) verifyWakeOnly() else verifyCommand()
        return when {
            !approved -> Destination.DROP
            matched -> Destination.ACKNOWLEDGE
            else -> Destination.TRANSCRIBE
        }
    }

    /** A saved phrase never grants permission to transcribe or perform an action. */
    inline fun localWakeRoute(
        verified: Boolean, stopOnly: Boolean, dictating: Boolean, callActive: Boolean,
        playing: Boolean, matches: () -> Boolean
    ): Route {
        if (!verified || stopOnly || dictating || callActive || playing) return Route.IGNORE
        return if (matches()) Route.WAKE else Route.IGNORE
    }

    fun route(
        text: String, verified: Boolean, stopOnly: Boolean, dictating: Boolean,
        followUp: Boolean, callActive: Boolean
    ): Route {
        if (!verified || text.isBlank()) return Route.IGNORE
        if (BasicActions90kEngine.isEmergencyStop(text)) return Route.STOP
        if (stopOnly) return Route.IGNORE
        if (callActive) return if (callCommand(text) != null) Route.CALL else Route.IGNORE
        if (dictating) return Route.DICTATE
        val (woke, payload) = WakeWordMatcher.extractAfterWake(text)
        return when {
            woke && payload.isBlank() -> Route.WAKE
            woke || followUp -> Route.COMMAND
            else -> Route.IGNORE
        }
    }

    private const val SAMPLE_RATE = 16_000
    private const val FRAME_SIZE = 512
    private const val MAX_FRAMES = 160
    private const val BINS = 15

    // Fixed for all clips and accounts. Initialise only on first voiced frame.
    // Keep the original arithmetic order so previously saved prints remain comparable.
    private object Spectrum {
        val window = DoubleArray(FRAME_SIZE / 2) { 0.5 - 0.5 * cos(2.0 * PI * (2 * it) / FRAME_SIZE) }
        private fun phase(bin: Int, i: Int) = 2.0 * PI * (140.0 + bin * 270.0) / SAMPLE_RATE * (2 * i)
        val cosines = Array(BINS) { b -> DoubleArray(window.size) { cos(phase(b, it)) } }
        val sines = Array(BINS) { b -> DoubleArray(window.size) { sin(phase(b, it)) } }
    }

    /** 16 kHz mono, signed little-endian PCM after decoding. No raw audio is retained. */
    fun extractVoiceprint(pcm: ShortArray, minFrames: Int = 5): FloatArray? {
        if (pcm.size < 1600 || minFrames !in 1..MAX_FRAMES) return null
        val bandEnergy = DoubleArray(BINS)
        val f0Values = DoubleArray(MAX_FRAMES)
        var pitchCount = 0
        var zcrSum = 0.0
        var centroidSum = 0.0
        var frames = 0

        var start = 0
        while (start + FRAME_SIZE <= pcm.size && frames < MAX_FRAMES) {
            var energy = 0.0
            var zcr = 0
            for (i in 0 until FRAME_SIZE) {
                val s = pcm[start + i].toDouble() / 32768.0
                energy += s * s
                if (i > 0) {
                    val prev = pcm[start + i - 1]
                    if ((pcm[start + i] >= 0) != (prev >= 0)) zcr++
                }
            }
            val rms = sqrt(energy / FRAME_SIZE)
            if (rms > 0.015) {
                zcrSum += zcr.toDouble() / FRAME_SIZE
                // Estimate F0 pitch (75 Hz - 380 Hz -> lag 42..213 at 16kHz)
                var bestLag = 0
                var bestCorr = 0.0
                for (lag in 42..213) {
                    var c = 0.0
                    var i = 0
                    while (i + lag < FRAME_SIZE) {
                        c += (pcm[start + i].toDouble() * pcm[start + i + lag].toDouble())
                        i += 2
                    }
                    if (c > bestCorr) { bestCorr = c; bestLag = lag }
                }
                if (bestLag > 0) f0Values[pitchCount++] = SAMPLE_RATE.toDouble() / bestLag

                // Coarse 15-band DFT energy across 120Hz..4200Hz
                var num = 0.0
                var den = 1e-9
                for (b in 0 until BINS) {
                    val freq = 140.0 + b * 270.0
                    val cosines = Spectrum.cosines[b]
                    val sines = Spectrum.sines[b]
                    var re = 0.0
                    var im = 0.0
                    for (i in cosines.indices) {
                        val sample = pcm[start + 2 * i].toDouble() / 32768.0 * Spectrum.window[i]
                        re += sample * cosines[i]
                        im -= sample * sines[i]
                    }
                    val mag = sqrt(re * re + im * im)
                    bandEnergy[b] += ln(1.0 + mag)
                    num += freq * mag
                    den += mag
                }
                centroidSum += num / den
                frames++
            }
            start += FRAME_SIZE
        }

        if (frames < minFrames || pitchCount < minFrames) return null
        val f0Mean = (0 until pitchCount).sumOf { f0Values[it] } / pitchCount
        val f0Std = sqrt((0 until pitchCount).sumOf {
            val delta = f0Values[it] - f0Mean
            delta * delta
        } / pitchCount)
        val lowE = (0..4).sumOf { bandEnergy[it] } + 1e-6
        val highE = (10..14).sumOf { bandEnergy[it] } + 1e-6

        val vec = FloatArray(20)
        vec[0] = (f0Mean / 300.0).toFloat()
        vec[1] = (f0Std / 120.0).toFloat()
        vec[2] = ((zcrSum / frames) * 4.0).toFloat()
        vec[3] = ((centroidSum / frames) / 4000.0).toFloat()
        vec[4] = (highE / lowE).coerceIn(0.0, 4.0).toFloat()
        val meanBand = (0 until BINS).sumOf { bandEnergy[it] / frames } / BINS
        var bandNorm = 1e-6
        for (b in 0 until BINS) {
            val c = (bandEnergy[b] / frames) - meanBand
            bandNorm += c * c
        }
        val bn = sqrt(bandNorm)
        for (b in 0 until BINS) {
            vec[5 + b] = (((bandEnergy[b] / frames) - meanBand) / bn).toFloat()
        }
        return vec.takeIf(HandsFreePolicy::valid)
    }
}

/**
 * Single-recorder PCM storage. Reuse slots during silence and active speech. Keeping
 * the length of each read prevents stale samples from leaking after a short read.
 */
class VoiceFrameBuffer(private val samplesPerFrame: Int, private val capacity: Int) {
    init {
        require(samplesPerFrame > 0 && capacity > 0 && samplesPerFrame <= Int.MAX_VALUE / 2 / capacity)
    }
    private val frames = Array(capacity) { ShortArray(samplesPerFrame) }
    private val lengths = IntArray(capacity)
    private var next = 0
    var size = 0
        private set

    val writeFrame: ShortArray get() = frames[next]

    fun commit(count: Int, keep: Int) {
        require(count in 1..samplesPerFrame && keep in 1..capacity)
        lengths[next] = count
        next = (next + 1) % capacity
        size = minOf(size + 1, keep)
    }

    fun clear() {
        size = 0
    }

    /** Independent snapshot taken only when a complete voiced clip is ready. */
    fun pcm16(): ByteArray {
        val first = (next + capacity - size) % capacity
        val samples = (0 until size).sumOf { lengths[(first + it) % capacity] }
        val bytes = ByteArray(samples * 2)
        var offset = 0
        for (i in 0 until size) {
            val slot = (first + i) % capacity
            val frame = frames[slot]
            for (j in 0 until lengths[slot]) {
                val sample = frame[j].toInt()
                bytes[offset++] = sample.toByte()
                bytes[offset++] = (sample shr 8).toByte()
            }
        }
        return bytes
    }
}
