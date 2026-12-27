package `in`.goldenskaraoke.sankalp

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import `in`.goldenskaraoke.sankalp.brain.SpeechSegmenter
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator

/**
 * Offline synthetic acceptance probe. No microphone, account or network.
 *
 * Use -e fixtures 16 for 12 calibration settings and four additional
 * synthetic settings. Clips 0..4 are enrollment, wake and three requests.
 * For a wake-only probe use -e wake_only yes -e fixtures 20. Settings
 * 12–19 have five independent setup takes, a separate wake and a stop.
 * No results are written into the installed user’s preferences.
 */
class SpeakerCheck : Instrumentation() {
    private var requestedThreads = 2
    private var fixtureCount = 12
    private var wakeOnly = false

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        requestedThreads = arguments?.getString("threads")?.toIntOrNull()?.takeIf { it in 1..4 } ?: 2
        fixtureCount = arguments?.getString("fixtures")?.toIntOrNull()?.takeIf { it in listOf(8, 12, 16) } ?: 12
        wakeOnly = arguments?.getString("wake_only") == "yes"
        if (wakeOnly && arguments?.getString("fixtures") == "20") fixtureCount = 20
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
        var beforeOverlap = 0
        var old = 0
        var completed = 0
        var failed = 0
        var skipped = 0

        fun report() = "$allowed/$completed beforeOverlap=$beforeOverlap legacy=$old failed=$failed skipped=$skipped"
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

    private fun wakeTrials(result: Bundle, refs: Array<FloatArray?>, prints: Array<FloatArray?>): Boolean {
        val model = Timings()
        var failed = 0
        var pairs = 0
        var selfMatches = 0
        var foreignMatches = 0
        var wrongWord = 0
        var wrongTested = 0
        var retries = 0
        var moreAttempts = 0
        val pairStatus = mutableListOf<String>()
        val pairingTimes = Timings()
        var liveSelf = 0
        var liveOther = 0
        var earlySelf = 0
        val counts = Array(4) { Counts() }
        fun wave(i: Int, item: Int) = context.assets.open("test-$i-$item.wav").use { it.readBytes() }
        val cache = Array(fixtureCount) { arrayOfNulls<FloatArray>(2) }
        fun accepted(i: Int, j: Int, item: Int, streamClip: ShortArray? = null): Boolean {
            val x = streamClip ?: requireNotNull(clip(j,item))
            val start = SystemClock.elapsedRealtimeNanos()
            WakeGain.normalize(x)
            val probe = HandsFreePolicy.extractVoiceprint(x)
            val sim = probe?.let { HandsFreePolicy.similarity(requireNotNull(prints[i]), it) } ?: 0f
            var passIndex = 0
            val pass = probe != null && WakeSpeaker.accepts(requireNotNull(refs[i]), x, sim) { samples ->
                // Cache only repeated synthetic cross-comparisons. Time uncached
                // same-voice inference and never reuse it in the actual app.
                val phase = passIndex++
                val cached = if (item == 1 && i != j) cache[j][phase] else null
                cached?.copyOf() ?: SpeakerEncoder.encode(targetContext, samples).also {
                    if (it == null) failed++ else if (item == 1) cache[j][phase] = it.copyOf()
                }
            }
            if (item == 1) {
                val c = counts[(if (i == j) 0 else 1) + (if (i >= 12 || j >= 12) 2 else 0)]
                c.completed++
                if (sim >= HandsFreePolicy.MIN_SIMILARITY) c.old++
                if (pass) c.allowed++
                if (i == j) model.ns += SystemClock.elapsedRealtimeNanos() - start
            }
            return pass
        }
        fun streamMatch(pair: WakeTemplate, owner: Int, candidate: Int): Boolean {
            val stream = SpeechSegmenter { 6 }
            stream.wakeFirst = true
            stream.earlyWakeEnabled = true
            stream.earlyWakeMatch = { pair.matches(AndroidAudioCoordinator.wrapPcmAsWav(it,16000,1,16)) }
            val pcm = ShortArray(8000) + requireNotNull(clip(candidate, 1)) + ShortArray(20800)
            val size = SpeechSegmenter.FRAME
            for (start in 0..pcm.size - size step size) {
                pcm.copyInto(stream.writeFrame, 0, start, start + size)
                val part = stream.accept(size, start / 16L, false, false, false) ?: continue
                if (part.stopOnly || !pair.matches(AndroidAudioCoordinator.wrapPcmAsWav(part.pcm,16000,1,16))) continue
                val x = ShortArray(part.pcm.size / 2)
                ByteBuffer.wrap(part.pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(x)
                if (accepted(owner, candidate, -1, x)) {
                    if (owner == candidate && part.earlyWake && part.silentFrames == 2) earlySelf++
                    return true
                }
            }
            return false
        }
        val identity = Array(fixtureCount) { i -> BooleanArray(fixtureCount) { j -> accepted(i,j,1) } }
        for (i in 12 until fixtureCount) {
            val calibration = WakeTemplate.Calibration()
            try {
                val steps = mutableListOf<String>()
                var ready: WakeTemplate? = null
                for (take in listOf(5, 6, 8, 9, 10)) {
                    if (take == 9) moreAttempts++
                    if (take == 8) retries++
                    val sample = calibration.add(wave(i,take)) { accepted(i,i,take) }
                    when (sample) {
                        is WakeTemplate.Setup.First -> steps.add("first")
                        is WakeTemplate.Setup.Ready -> { ready = sample.template; steps.add("pair"); break }
                        is WakeTemplate.Setup.Retry -> steps.add(sample.name)
                    }
                }
                val pair = ready?.let { WakeTemplate.parse(it.serialize()) }
                if (pair == null) {
                    pairStatus += "$i=" + steps.joinToString("/")
                    continue
                }
                pairs++
                for (j in refs.indices) {
                    val streamed = streamMatch(pair, i, j)
                    if (streamed) {
                        if (i == j) liveSelf++ else liveOther++
                    }
                    val wav = wave(j, 1)
                    val before = SystemClock.elapsedRealtimeNanos()
                    val matches = pair.matches(wav)
                    if (i == j) {
                        pairingTimes.ns += SystemClock.elapsedRealtimeNanos() - before
                        steps.add("shape=$matches,owner=${identity[i][j]},stream=$streamed")
                    }
                    if (matches && identity[i][j]) {
                        if (i == j) selfMatches++ else foreignMatches++
                    }
                }
                pairStatus += "$i=" + steps.joinToString("/")
                for (n in if (i < 16) listOf(2, 3, 4, 7) else listOf(2,7)) {
                    wrongTested++
                    if (pair.matches(wave(i,n))) wrongWord++
                }
            } finally { calibration.clear() }
        }
        fun outcome(n: Int) = counts[n].run { "$allowed/$completed legacy=$old" }
        result.putString("wake_identity", "same=${outcome(0)} cross=${outcome(1)}")
        result.putString("wake_new", "same=${outcome(2)} cross=${outcome(3)}")
        cache.forEach { phases -> phases.forEach { it?.fill(0f) } }
        result.putString("pair_status", pairStatus.joinToString(" "))
        result.putString("pair_time", pairingTimes.summary())
        result.putString("wake_setup", "pairs=$pairs/${maxOf(fixtureCount-12,0)} self=$selfMatches/$pairs cross=$foreignMatches/${pairs*(fixtureCount-1)} wrongWord=$wrongWord/$wrongTested retries=$retries extended=$moreAttempts")
        result.putString("wake_stream", "same=$liveSelf/$pairs early=$earlySelf cross=$liveOther/${pairs*(fixtureCount-1)}")
        result.putString("wake_model", model.summary())
        result.putInt("wake_errors", failed)
        return failed == 0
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
            if (wakeOnly) {
                val complete = errors.isEmpty() && wakeTrials(result, refs, old)
                result.putBoolean("ran", true)
                result.putBoolean("complete", complete)
                finish(if (complete) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
                return
            }
            val warmInference = Timings()
            val warmOwner = Timings()
            val warmWithModel = Timings()
            val warmReject = Timings()
            val byVoice = IntArray(fixtureCount)
            val labels = listOf("same", "cross", "mixed", "overlap_equal", "overlap_half", "noise")
            val total = labels.associateWith { Counts() }
            val unseen = labels.associateWith { Counts() }
            val original = labels.associateWith { Counts() }
            val detector = Timings()
            var samplesEvaluated = 0L
            fun checkClip(i: Int, j: Int, type: String, pcm: ShortArray?) {
                val counters = listOfNotNull(total[type], unseen[type]?.takeIf { i >= 12 || j >= 12 },
                    original[type]?.takeIf { i < 12 && j < 12 })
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
                var base = false
                val accepted = runCatching {
                    val probe = HandsFreePolicy.extractVoiceprint(pcm)
                    prior = probe != null && HandsFreePolicy.similarity(legacy, probe) >= HandsFreePolicy.MIN_SIMILARITY
                    base = prior && SpeakerGate.accepts(reference, pcm) { samples ->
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
                    if (base) {
                        val beganCheck = SystemClock.elapsedRealtimeNanos()
                        val collision = ConcurrentSpeech.suspected(pcm)
                        detector.ns += SystemClock.elapsedRealtimeNanos() - beganCheck
                        !collision
                    } else false
                }.getOrElse { failed = true; false }
                val elapsed = SystemClock.elapsedRealtimeNanos() - start
                if (failed) {
                    counters.forEach { it.failed++ }
                    return
                }
                counters.forEach {
                    it.completed++
                    if (prior) it.old++
                    if (base) it.beforeOverlap++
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
                val j = if (i < 8) (i + 1) % 8 else i / 4 * 4 + (i + 1) % 4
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
            result.putString("overlap_timing", detector.summary())
            result.putString("original", summary(original, labels.take(3)))
            result.putString("original_stress", summary(original, labels.drop(3)))
            if (fixtureCount > 12) {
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
            val complete = wakeTrials(result, refs, old) && errors.isEmpty() && total.values.all { it.failed == 0 && it.skipped == 0 } &&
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
