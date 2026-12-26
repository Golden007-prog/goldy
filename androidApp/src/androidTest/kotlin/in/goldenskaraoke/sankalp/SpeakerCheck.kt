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
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun clip(speaker: Int, item: Int): ShortArray {
        val data = context.assets.open("test-$speaker-$item.wav").use { it.readBytes() }
        val riff = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        check(riff.getInt(0) == 0x46464952 && riff.getInt(24) == 16000 && riff.getShort(22).toInt() == 1 &&
            riff.getShort(34).toInt() == 16 && riff.getInt(36) == 0x61746164 && riff.getInt(40) == data.size - 44)
        riff.position(44)
        return ShortArray((data.size - 44) / 2).also { riff.asShortBuffer().get(it) }
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val began = SystemClock.elapsedRealtime()
            val infer: (FloatArray) -> FloatArray? = { SpeakerEncoder.encode(targetContext, it) }
            val people = 0..7
            val old = people.map { checkNotNull(HandsFreePolicy.extractVoiceprint(clip(it, 0), 32)) }
            val refs = people.map { checkNotNull(SpeakerGate.enrol(clip(it, 0), infer)) }
            result.putLong("enrol_ms", SystemClock.elapsedRealtime() - began)
            val latencies = mutableListOf<Long>()
            val byVoice = IntArray(people.count())
            var correct = 0
            var incorrect = 0
            var cross = 0
            var switched = 0
            var priorCross = 0
            var priorOK = 0
            var priorSwitch = 0
            var laterOwn = 0
            var laterCross = 0
            var laterMixed = 0
            fun allowed(person: Int, pcm: ShortArray, type: String): Boolean {
                val p = HandsFreePolicy.extractVoiceprint(pcm) ?: return false
                if (HandsFreePolicy.similarity(old[person], p) < HandsFreePolicy.MIN_SIMILARITY) return false
                when (type) {
                    "same" -> priorOK++
                    "cross" -> priorCross++
                    else -> priorSwitch++
                }
                return SpeakerGate.accepts(refs[person], pcm, infer)
            }
            for (i in people) {
                for (n in 2..4) {
                    val start = SystemClock.elapsedRealtime()
                    if (allowed(i, clip(i, n), "same")) {
                        correct++
                        byVoice[i]++
                        if (i >= 4) laterOwn++
                    } else incorrect++
                    latencies.add(SystemClock.elapsedRealtime() - start)
                }
                for (j in people) if (j != i) {
                    for (n in 2..4) if (allowed(i, clip(j, n), "cross")) {
                        cross++
                        if (i >= 4 || j >= 4) laterCross++
                    }
                    // A wake followed by a different synthetic speaker after a short pause.
                    val joined = clip(i, 1) + ShortArray(9600) + clip(j, 2)
                    if (allowed(i, joined, "mixed")) {
                        switched++
                        if (i >= 4 || j >= 4) laterMixed++
                    }
                }
            }
            result.putString("summary", "same=$correct/24 old=$priorOK cross=$cross/168 old=$priorCross mixed=$switched/56 old=$priorSwitch")
            result.putString("calibration_by_voice", byVoice.joinToString(","))
            result.putString("calibration_subset_4_7", "same=$laterOwn/12 cross=$laterCross/132 mixed=$laterMixed/44")
            result.putString("ms", latencies.joinToString(","))
            result.putInt("rejected", incorrect)
            result.putBoolean("ran", true)
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("failure", e.javaClass.simpleName + " " + e.stackTrace.firstOrNull()?.lineNumber)
            finish(Activity.RESULT_CANCELED, result)
        }
    }
}
