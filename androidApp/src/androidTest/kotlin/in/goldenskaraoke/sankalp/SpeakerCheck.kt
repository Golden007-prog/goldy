package `in`.goldenskaraoke.sankalp

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy

/**
 * Offline synthetic acceptance probe. No microphone, account or network.
 *
 * The eight fixtures were used for calibration, so even the later four are
 * no longer a holdout. On the JVM using the Android gate and ONNX Runtime
 * 1.23.2 the single profile accepted 14/24 same-voice requests. The paired
 * profiles accepted 18/24, with 0/168 cross-voice and 0/56 mixed accepts for
 * both versions. For the paired run each voice passed 3,2,3,1,3,1,2,3 of
 * three requests respectively. These figures do not establish accuracy
 * for new speakers, overlapping live voices, microphones or room noise.
 */
class SpeakerCheck : Instrumentation() {
    private var requestedThreads = 2
    private var fixtureCount = 12

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        requestedThreads = arguments?.getString("threads")?.toIntOrNull()?.takeIf { it in 1..4 } ?: 2
        if (arguments?.getString("fixtures") == "8") fixtureCount = 8
        start()
    }

    private fun clip(speaker: Int, item: Int): ShortArray? = runCatching {
        val data = context.assets.open("test-$speaker-$item.wav").use { it.readBytes() }
        val riff = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        check(data.size in 46..2_080_044 && data.size % 2 == 0 && riff.getInt(0) == 0x46464952 &&
            riff.getInt(24) == 16000 && riff.getShort(22).toInt() == 1 && riff.getShort(34).toInt() == 16 &&
            riff.getInt(36) == 0x61746164 && riff.getInt(40) == data.size - 44)
        riff.position(44)
        ShortArray((data.size - 44) / 2).also { riff.asShortBuffer().get(it) }
    }.getOrNull()

    private class Counts {
        var allowed = 0
        var old = 0
        var completed = 0
        var failed = 0
        var skipped = 0

        fun report() = "$allowed/$completed old=$old failed=$failed skipped=$skipped"
    }

    private class Timings {
        val ns = mutableListOf<Long>()
        fun summary(): String {
            if (ns.isEmpty()) return "n=0"
            val ordered = ns.sorted()
            fun percentile(p: Int) = ordered[(ordered.size * p + 99) / 100 - 1] / 1000
            return "n=${ordered.size} mean_us=${ordered.sum() / ordered.size / 1000} p50_us=${percentile(50)} p95_us=${percentile(95)}"
        }
    }

    private fun overlap(owner: ShortArray, second: ShortArray, ratio: Double): ShortArray {
        // Center the second phrase over the first one and normalize both
        // signals to equal RMS before applying the specified gain ratio.
        val n = minOf(owner.size, second.size)
        val a = (owner.size - n) / 2
        val b = (second.size - n) / 2
        fun rms(data: ShortArray, start: Int): Double {
            var power = 0.0
            for (i in start until start + n) power += data[i].toDouble() * data[i]
            return kotlin.math.sqrt(power / n)
        }
        val left = rms(owner, a)
        val right = rms(second, b)
        require(left > 0 && right > 0)
        val gain = ratio * left / right
        var peak = 1.0
        for (i in 0 until n) peak = maxOf(peak, kotlin.math.abs(owner[a + i] + gain * second[b + i]))
        val scale = minOf(1.0, 32_000.0 / peak)
        return ShortArray(n) { ((owner[a + it] + gain * second[b + it]) * scale).toInt().toShort() }
    }

    override fun onStart() {
        val result = Bundle()
        try {
            // All asset reads precede timing. Files are synthetic and exist only in the test APK.
            val audio = Array(fixtureCount) { speaker -> Array(5) { item -> clip(speaker, item) } }
            val people = audio.indices
            result.putInt("fixtures", fixtureCount)
            result.putBoolean("cold_session", SpeakerEncoder.activeThreads == 0)
            val create = SystemClock.elapsedRealtimeNanos()
            val loaded = SpeakerEncoder.prepare(targetContext, requestedThreads)
            result.putLong("session_init_us", (SystemClock.elapsedRealtimeNanos() - create) / 1000)
            result.putInt("threads", SpeakerEncoder.activeThreads)
            if (!loaded) {
                result.putString("failure", "Model unavailable")
                result.putInt("enrol_failed", fixtureCount)
                result.putBoolean("ran", false)
                finish(Activity.RESULT_CANCELED, result)
                return
            }
            // Measure one fresh, fixed-size forward pass separately from enrollment.
            val source = audio.firstNotNullOfOrNull { it[0]?.takeIf { pcm -> pcm.size >= 16_000 } }
            if (source != null) {
                val oneSecond = FloatArray(16_000) { source[it] / 32768f }
                val first = SystemClock.elapsedRealtimeNanos()
                val ready = try { SpeakerEncoder.encode(targetContext, oneSecond) != null }
                    finally { oneSecond.fill(0f) }
                result.putLong("first_inference_us", (SystemClock.elapsedRealtimeNanos() - first) / 1000)
                result.putBoolean("first_inference_ok", ready)
            }
            val refs = arrayOfNulls<FloatArray>(fixtureCount)
            val old = arrayOfNulls<FloatArray>(fixtureCount)
            val errors = mutableListOf<String>()
            val began = SystemClock.elapsedRealtime()
            for (i in people) {
                val pcm = audio[i][0]
                if (pcm == null) {
                    errors += "$i missing enrollment"
                    continue
                }
                old[i] = runCatching { HandsFreePolicy.extractVoiceprint(pcm, 32) }.getOrNull()
                refs[i] = runCatching {
                    SpeakerGate.enrol(pcm) { SpeakerEncoder.encode(targetContext, it) }
                }.getOrNull()
                if (old[i] == null || refs[i] == null) {
                    errors += "$i failed enrollment"
                    old[i] = null
                    refs[i] = null
                }
            }
            result.putLong("enrol_ms", SystemClock.elapsedRealtime() - began)
            result.putInt("enrol_failed", errors.size)
            result.putString("enrol_failures", errors.joinToString(", "))
            val warmInference = Timings()
            val warmOwner = Timings()
            val warmWithModel = Timings()
            val warmReject = Timings()
            val byVoice = IntArray(fixtureCount)
            val labels = listOf("same", "cross", "mixed", "overlap_equal", "overlap_half", "noise")
            val total = labels.associateWith { Counts() }
            val unseen = labels.associateWith { Counts() }
            var samplesEvaluated = 0L
            fun checkClip(i: Int, j: Int, type: String, pcm: ShortArray?) {
                val counters = listOfNotNull(total[type], unseen[type]?.takeIf { i >= 8 || j >= 8 })
                val legacy = old[i]
                val reference = refs[i]
                if (legacy == null || reference == null) {
                    counters.forEach { it.skipped++ }
                    return
                }
                if (pcm == null) {
                    counters.forEach { it.failed++ }
                    return
                }
                val start = SystemClock.elapsedRealtimeNanos()
                var failed = false
                var prior = false
                var usedModel = false
                val accepted = runCatching {
                    val probe = HandsFreePolicy.extractVoiceprint(pcm)
                    prior = probe != null && HandsFreePolicy.similarity(legacy, probe) >= HandsFreePolicy.MIN_SIMILARITY
                    prior && SpeakerGate.accepts(reference, pcm) { samples ->
                        usedModel = true
                        val at = SystemClock.elapsedRealtimeNanos()
                        val vector = SpeakerEncoder.encode(targetContext, samples)
                        val elapsed = SystemClock.elapsedRealtimeNanos() - at
                        if (vector == null) failed = true else {
                            samplesEvaluated += samples.size
                            warmInference.ns += elapsed
                        }
                        vector
                    }
                }.getOrElse { failed = true; false }
                val elapsed = SystemClock.elapsedRealtimeNanos() - start
                if (failed) {
                    counters.forEach { it.failed++ }
                    return
                }
                counters.forEach {
                    it.completed++
                    if (prior) it.old++
                    if (accepted) it.allowed++
                }
                if (type == "same") {
                    if (accepted) byVoice[i]++
                    warmOwner.ns += elapsed
                    if (usedModel) warmWithModel.ns += elapsed
                } else if (type == "cross" || type == "mixed") warmReject.ns += elapsed
            }
            for (i in people) {
                for (n in 2..4) checkClip(i, i, "same", audio[i][n])
                for (j in people) if (j != i) {
                    for (n in 2..4) checkClip(i, j, "cross", audio[j][n])
                    val wake = audio[i][1]
                    val command = audio[j][2]
                    val joined = if (wake != null && command != null) wake + ShortArray(9600) + command else null
                    checkClip(i, j, "mixed", joined)
                }
                // Pair within each cohort so the new voices remain an independent check.
                val j = if (i < 8) (i + 1) % 8 else 8 + (i - 8 + 1) % 4
                val owner = audio[i][2]
                val other = audio[j][4]
                for ((name, ratio) in listOf("overlap_equal" to 1.0, "overlap_half" to 0.5)) {
                    val pair = if (owner != null && other != null)
                        runCatching { overlap(owner, other, ratio) }.getOrNull() else null
                    checkClip(i, j, name, pair)
                }
                val noise = kotlin.random.Random(5400 + i)
                val noisy = audio[i][3]?.let { data ->
                    ShortArray(data.size) { (data[it] + noise.nextInt(-250, 251)).coerceIn(-32768, 32767).toShort() }
                }
                checkClip(i, i, "noise", noisy)
            }
            fun summary(counters: Map<String, Counts>, names: List<String>) =
                names.joinToString(" ") { "$it=${counters.getValue(it).report()}" }
            result.putString("summary", summary(total, labels.take(3)))
            result.putString("stress", summary(total, labels.drop(3)))
            if (fixtureCount > 8) {
                result.putString("unseen", summary(unseen, labels.take(3)))
                result.putString("unseen_stress", summary(unseen, labels.drop(3)))
            }
            result.putString("same_by_voice", people.joinToString(",") { if (refs[it] == null) "failed" else byVoice[it].toString() })
            result.putString("warm_inference", warmInference.summary())
            result.putLong("model_audio_ms", samplesEvaluated / 16)
            result.putString("warm_same", warmOwner.summary())
            result.putString("warm_same_requiring_inference", warmWithModel.summary())
            result.putString("warm_cross_and_mixed", warmReject.summary())
            result.putString("ms", warmOwner.ns.joinToString(",") { (it / 1_000_000).toString() })
            val same = total.getValue("same")
            result.putString("same_available", "${same.allowed}/${fixtureCount * 3}")
            result.putInt("rejected", same.completed - same.allowed)
            val complete = errors.isEmpty() && total.values.all { it.failed == 0 && it.skipped == 0 } &&
                result.getBoolean("first_inference_ok")
            result.putBoolean("ran", true)
            result.putBoolean("complete", complete)
            finish(if (complete) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
        } catch (e: Throwable) {
            result.putString("failure", e.javaClass.simpleName + " " + e.stackTrace.firstOrNull()?.lineNumber)
            result.putBoolean("complete", false)
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
