package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.util.Base64
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import java.io.File
import java.util.Locale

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
        val owner = ReminderReceiver.currentOwner(context) ?: return null
        context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE).edit()
            .remove("wake_template_v1_" + owner).apply()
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
        val reference = getOwnerPrintJson(context)
        val stored = HandsFreePolicy.decodePrint(reference) ?: return false to 0f
        val pcm = wavToPcm16(wavBytes) ?: return false to 0f
        val probe = extractVoiceprint(pcm) ?: return false to 0f
        val sim = HandsFreePolicy.similarity(stored, probe)
        return (slot == accountSlot(context) && isOwnerLockEnabled(context) &&
            reference == getOwnerPrintJson(context) && sim >= HandsFreePolicy.MIN_SIMILARITY) to sim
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
        fmt.position(header)
        return ShortArray(count).also { fmt.asShortBuffer().get(it) }
    }

    fun extractVoiceprint(pcm: ShortArray, minFrames: Int = 5): FloatArray? =
        HandsFreePolicy.extractVoiceprint(pcm, minFrames)
}
