package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.util.Base64
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * On-device acoustic filter for background speech. Matching runs before network transcription.
 * Computes fundamental pitch estimate (F0 autocorrelation), pitch variance, zero-crossing rate,
 * spectral centroid, low/high band ratio, and a 15-bin log-magnitude spectral envelope from 16kHz PCM.
 */
object VoiceIdentityVerifier {

    private const val PREF_NAME = "goldy_v4_voice_bio"
    private const val KEY_PRINT = "owner_voiceprint_20d"
    private const val KEY_LOCK = "owner_only_lock_v42"
    private const val KEY_REF_B64 = "owner_ref_wav_b64"
    private const val REF_FILE_NAME = "owner_ref_voice.b64"
    private const val SAMPLE_RATE = 16000

    // A signed-in upgrade retains its existing print and private WAV in place.
    // Never let the next login claim unowned files left by a signed-out install.
    internal fun accountSlot(context: Context): String? {
        val owner = ReminderReceiver.currentOwner(context) ?: return null
        val prefs = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val original = prefs.getString("voice_legacy_owner", null)
        if (owner == original) return ""
        return "_" + Base64.encodeToString(owner.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun isEnrolled(context: Context): Boolean {
        return loadStoredPrint(context) != null
    }

    fun isOwnerLockEnabled(context: Context): Boolean {
        val slot = accountSlot(context) ?: return false
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_LOCK + slot, false)
    }

    fun setOwnerLockEnabled(context: Context, enabled: Boolean) {
        val slot = accountSlot(context) ?: return
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOCK + slot, enabled).apply()
    }

    fun isReadyForHandsFree(context: Context): Boolean =
        isOwnerLockEnabled(context) && isEnrolled(context)

    private fun saveReferenceWavBase64(context: Context, slot: String, b64: String) {
        // Persist up to ~3 MB base64 in app-private file so 12-15s voice clone samples never get dropped
        if (b64.length in 200..3_000_000) {
            runCatching {
                File(context.filesDir, REF_FILE_NAME + slot).writeText(b64)
            }
        }
        if (b64.length in 200..750_000) {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putString(KEY_REF_B64 + slot, b64).apply()
        }
    }

    fun getReferenceWavBase64(context: Context): String {
        val slot = accountSlot(context) ?: return ""
        val fileRef = runCatching {
            val f = File(context.filesDir, REF_FILE_NAME + slot)
            if (f.exists() && f.length() > 200) f.readText() else ""
        }.getOrDefault("")
        val result = fileRef.ifBlank {
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_REF_B64 + slot, "").orEmpty()
        }
        return if (accountSlot(context) == slot) result else ""
    }

    fun getOwnerPrintJson(context: Context): String {
        val slot = accountSlot(context) ?: return ""
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getString(KEY_PRINT + slot, "").orEmpty()
    }

    fun enrollFromWavBytes(context: Context, wavBytes: ByteArray, keepReference: Boolean): FloatArray? {
        val slot = accountSlot(context) ?: return null
        val pcm = wavToPcm16(wavBytes) ?: return null
        if (pcm.size < SAMPLE_RATE * 8) return null
        val vec = extractVoiceprint(pcm, minFrames = 32) ?: return null
        val serialized = vec.joinToString(",") { "%.5f".format(Locale.ROOT, it) }
        if (accountSlot(context) != slot) return null
        if (keepReference) saveReferenceWavBase64(context, slot, Base64.encodeToString(wavBytes, Base64.NO_WRAP))
        // Enrollment opts in to owner matching. Starting the listener is a separate choice.
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRINT + slot, "[$serialized]")
            .putBoolean(KEY_LOCK + slot, true)
            .apply()
        return vec.takeIf { accountSlot(context) == slot }
    }

    fun verifyIsOwner(context: Context, wavBytes: ByteArray): Pair<Boolean, Float> {
        val slot = accountSlot(context) ?: return false to 0f
        if (!isOwnerLockEnabled(context)) return false to 0f
        val stored = loadStoredPrint(context) ?: return false to 0f
        val pcm = wavToPcm16(wavBytes) ?: return false to 0f
        val probe = extractVoiceprint(pcm) ?: return false to 0f
        val sim = HandsFreePolicy.similarity(stored, probe)
        return (slot == accountSlot(context) && isOwnerLockEnabled(context) && sim >= HandsFreePolicy.MIN_SIMILARITY) to sim
    }

    private fun loadStoredPrint(context: Context): FloatArray? {
        return HandsFreePolicy.decodePrint(getOwnerPrintJson(context))
    }

    private fun wavToPcm16(wav: ByteArray): ShortArray? {
        // Every enrollment and VAD capture is produced by AndroidAudioCoordinator.wrapPcmAsWav.
        val header = 44
        if (wav.size <= header || wav.size % 2 != 0 || wav.size > 3_000_000) return null
        val fmt = java.nio.ByteBuffer.wrap(wav).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        if (fmt.getInt(0) != 0x46464952 || fmt.getInt(8) != 0x45564157 || fmt.getInt(12) != 0x20746d66 ||
            fmt.getShort(20).toInt() != 1 || fmt.getShort(22).toInt() != 1 || fmt.getInt(24) != SAMPLE_RATE ||
            fmt.getShort(34).toInt() != 16 || fmt.getInt(36) != 0x61746164 || fmt.getInt(40) != wav.size - header
        ) return null
        val count = (wav.size - header) / 2
        if (count < 1600) return null
        val out = ShortArray(count)
        for (i in 0 until count) {
            val lo = wav[header + i * 2].toInt() and 0xFF
            val hi = wav[header + i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    fun extractVoiceprint(pcm: ShortArray, minFrames: Int = 5): FloatArray? {
        if (pcm.size < 1600) return null
        val frameSize = 512
        val hop = 512
        val binCount = 15
        val bandEnergy = DoubleArray(binCount)
        val f0Values = mutableListOf<Double>()
        var zcrSum = 0.0
        var centroidSum = 0.0
        var frames = 0

        var start = 0
        while (start + frameSize <= pcm.size && frames < 160) {
            var energy = 0.0
            var zcr = 0
            for (i in 0 until frameSize) {
                val s = pcm[start + i].toDouble() / 32768.0
                energy += s * s
                if (i > 0) {
                    val prev = pcm[start + i - 1]
                    if ((pcm[start + i] >= 0) != (prev >= 0)) zcr++
                }
            }
            val rms = sqrt(energy / frameSize)
            if (rms > 0.015) {
                zcrSum += zcr.toDouble() / frameSize
                // Estimate F0 pitch (75 Hz - 380 Hz -> lag 42..213 at 16kHz)
                var bestLag = 0
                var bestCorr = 0.0
                for (lag in 42..213) {
                    var c = 0.0
                    var i = 0
                    while (i + lag < frameSize) {
                        c += (pcm[start + i].toDouble() * pcm[start + i + lag].toDouble())
                        i += 2
                    }
                    if (c > bestCorr) { bestCorr = c; bestLag = lag }
                }
                if (bestLag > 0) f0Values.add(SAMPLE_RATE.toDouble() / bestLag)

                // Coarse 15-band DFT energy across 120Hz..4200Hz
                var num = 0.0
                var den = 1e-9
                for (b in 0 until binCount) {
                    val freq = 140.0 + b * 270.0
                    val omega = 2.0 * PI * freq / SAMPLE_RATE
                    var re = 0.0
                    var im = 0.0
                    var n = 0
                    while (n < frameSize) {
                        val s = pcm[start + n].toDouble() / 32768.0
                        val w = 0.5 - 0.5 * cos(2.0 * PI * n / frameSize)
                        re += s * w * cos(omega * n)
                        im -= s * w * sin(omega * n)
                        n += 2
                    }
                    val mag = sqrt(re * re + im * im)
                    bandEnergy[b] += ln(1.0 + mag)
                    num += freq * mag
                    den += mag
                }
                centroidSum += num / den
                frames++
            }
            start += hop
        }

        if (frames < minFrames || f0Values.size < minFrames) return null
        val f0Mean = if (f0Values.isNotEmpty()) f0Values.average() else 140.0
        val f0Std = if (f0Values.size > 1) sqrt(f0Values.sumOf { (it - f0Mean) * (it - f0Mean) } / f0Values.size) else 0.0
        val lowE = (0..4).sumOf { bandEnergy[it] } + 1e-6
        val highE = (10..14).sumOf { bandEnergy[it] } + 1e-6

        val vec = FloatArray(20)
        vec[0] = (f0Mean / 300.0).toFloat()
        vec[1] = (f0Std / 120.0).toFloat()
        vec[2] = ((zcrSum / frames) * 4.0).toFloat()
        vec[3] = ((centroidSum / frames) / 4000.0).toFloat()
        vec[4] = (highE / lowE).coerceIn(0.0, 4.0).toFloat()
        val meanBand = (0 until binCount).sumOf { bandEnergy[it] / frames } / binCount
        var bandNorm = 1e-6
        for (b in 0 until binCount) {
            val c = (bandEnergy[b] / frames) - meanBand
            bandNorm += c * c
        }
        val bn = sqrt(bandNorm)
        for (b in 0 until binCount) {
            vec[5 + b] = (((bandEnergy[b] / frames) - meanBand) / bn).toFloat()
        }
        return vec.takeIf(HandsFreePolicy::valid)
    }
}
