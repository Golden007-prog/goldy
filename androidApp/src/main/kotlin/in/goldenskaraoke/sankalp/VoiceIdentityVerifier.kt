package `in`.goldenskaraoke.sankalp

import android.content.Context
import `in`.goldenskaraoke.sankalp.platform.AndroidAudioCoordinator
import android.util.Base64
import `in`.goldenskaraoke.sankalp.brain.HandsFreePolicy
import `in`.goldenskaraoke.sankalp.brain.WakeTemplate
import java.io.File
import java.util.Locale

/**
 * On-device acoustic filter for background speech. Matching runs before network transcription.
 * Computes fundamental pitch estimate (F0 autocorrelation), pitch variance, zero-crossing rate,
 * spectral centroid, low/high band ratio, and a 15-bin log-magnitude spectral envelope from 16kHz PCM.
 */
object VoiceIdentityVerifier {

    private const val PREF_NAME = "goldy_v4_voice_bio"
    private const val KEY_SPEAKER = "owner_redimnet2_b2_pair_v1"
    private const val KEY_PRINT = "owner_voiceprint_20d"
    private const val KEY_LOCK = "owner_only_lock_v42"
    private const val KEY_REF_B64 = "owner_ref_wav_b64"
    private const val REF_FILE_NAME = "owner_ref_voice.b64"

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
        val slot = accountSlot(context) ?: return false
        return loadStoredPrint(context) != null && readSpeaker(context, slot) != null && accountSlot(context) == slot
    }

    fun isOwnerLockEnabled(context: Context): Boolean {
        val slot = accountSlot(context) ?: return false
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_LOCK + slot, false)
    }

    fun setOwnerLockEnabled(context: Context, enabled: Boolean) {
        val slot = accountSlot(context) ?: return
        if (isOwnerLockEnabled(context) != enabled) AndroidAudioCoordinator.invalidateCapturedAudio()
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_LOCK + slot, enabled).apply()
    }

    // A listener rechecks readiness for each upload block. Keep only a weak
    // reference to the exact preference value, never a decoded recording.
    private val checkedPairs = java.util.WeakHashMap<String, Boolean>()

    private fun usablePair(value: String): Boolean = synchronized(checkedPairs) {
        checkedPairs.getOrPut(value) { WakeTemplate.isUsablePair(value) }
    }

    fun isReadyForHandsFree(context: Context): Boolean {
        if (!isOwnerLockEnabled(context) || !isEnrolled(context)) return false
        val owner = ReminderReceiver.currentOwner(context) ?: return false
        val preferences = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        if (preferences.getString("wake_first_$owner", "") != "yes") return true
        return listOf("wake_template_v1_", "stop_template_v1_").all {
            usablePair(preferences.getString(it + owner, null).orEmpty())
        }
    }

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

    private fun readSpeaker(context: Context, slot: String): FloatArray? {
        val value = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SPEAKER + slot, null) ?: return null
        if (value.length != 2048) return null
        return runCatching {
            val raw = Base64.decode(value, Base64.NO_WRAP)
            if (raw.size != SpeakerGate.PROFILE_SIZE * 4) return null
            val floats = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            FloatArray(SpeakerGate.PROFILE_SIZE).also { floats.get(it) }.takeIf(SpeakerGate::validProfile)
        }.getOrNull()
    }

    // Upgrading a 5.2 registration is explicit and only available for the *same* saved
    // enrollment passage. Never adopt a different or unbound local file as the owner.
    fun canRefresh(context: Context): Boolean {
        val slot = accountSlot(context) ?: return false
        if (!isOwnerLockEnabled(context) || loadStoredPrint(context) == null || readSpeaker(context, slot) != null) return false
        return File(context.filesDir, REF_FILE_NAME + slot).length() in 341_392..3_000_000 ||
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getString(KEY_REF_B64 + slot, null)?.length in 341_392..3_000_000
    }

    fun refresh(context: Context): Boolean {
        if (!canRefresh(context)) return false
        val owner = ReminderReceiver.currentOwner(context) ?: return false
        val before = getOwnerPrintJson(context)
        val wav = runCatching { Base64.decode(getReferenceWavBase64(context), Base64.NO_WRAP) }.getOrNull() ?: return false
        return try {
            enrol(context, wav, false, owner, before) != null
        } finally { wav.fill(0) }
    }

    fun enrollFromWavBytes(context: Context, wavBytes: ByteArray, keepReference: Boolean): FloatArray? =
        enrol(context, wavBytes, keepReference, null, null)

    private fun enrol(context: Context, wavBytes: ByteArray, keepReference: Boolean,
                      expectedOwner: String?, expectedPrint: String?): FloatArray? {
        val owner = ReminderReceiver.currentOwner(context) ?: return null
        val slot = accountSlot(context) ?: return null
        val epoch = AndroidAudioCoordinator.interruptionEpoch
        fun live() = !Thread.currentThread().isInterrupted && accountSlot(context) == slot &&
            ReminderReceiver.currentOwner(context) == owner && epoch == AndroidAudioCoordinator.interruptionEpoch
        val profile = runCatching {
            GoldyRust.enrollVoice(wavBytes) { samples ->
                try {
                    if (!live()) null else SpeakerEncoder.encode(context, samples)?.takeIf { live() }
                } finally { samples.fill(0f) }
            }
        }.getOrNull() ?: return null
        val vec: FloatArray
        val bytes = java.nio.ByteBuffer.allocate(SpeakerGate.PROFILE_SIZE * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        try {
            if (!live() || profile.size != 20 + SpeakerGate.PROFILE_SIZE) return null
            vec = profile.copyOfRange(0, 20)
            if (!HandsFreePolicy.valid(vec)) return null
            if (expectedPrint != null) {
                val original = HandsFreePolicy.decodePrint(expectedPrint) ?: return null
                if (owner != expectedOwner || vec.indices.any { kotlin.math.abs(original[it] - vec[it]) > .000006f }) return null
            }
            val speaker = profile.copyOfRange(20, profile.size)
            try {
                if (!SpeakerGate.validProfile(speaker)) return null
                speaker.forEach { bytes.putFloat(it) }
            } finally { speaker.fill(0f) }
        } finally { profile.fill(0f) }
        val serialized = vec.joinToString(",") { "%.5f".format(Locale.ROOT, it) }
        if (!live()) return null
        if (expectedPrint != null && (getOwnerPrintJson(context) != expectedPrint || !canRefresh(context))) return null
        // A legacy 20-value print alone cannot authorize uploads or commands. Replace the two
        // representations atomically after the whole enrollment passed consistency checks.
        AndroidAudioCoordinator.invalidateCapturedAudio()
        val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRINT + slot, "[$serialized]")
            .putString(KEY_SPEAKER + slot, Base64.encodeToString(bytes.array(), Base64.NO_WRAP).also { bytes.array().fill(0) })
            .putBoolean(KEY_LOCK + slot, true)
            .putBoolean("always_listen_v43", false)
            .commit()
        if (!saved || accountSlot(context) != slot) return null
        context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE).edit()
            .remove("wake_template_v1_" + owner)
            .remove("stop_template_v1_" + owner)
            .apply()
        if (keepReference) saveReferenceWavBase64(context, slot, Base64.encodeToString(wavBytes, Base64.NO_WRAP))
        return vec.takeIf { accountSlot(context) == slot }
    }

    // Only the two isolated setup samples and the local acknowledgment may use this path.
    // It must never authorize a command, call, text entry, or cloud transcription.
    fun verifyWakeOnly(context: Context, wavBytes: ByteArray): Boolean =
        verify(context, wavBytes, mode = 2)

    fun verifyStopOnly(context: Context, wavBytes: ByteArray): Boolean =
        verify(context, wavBytes, mode = 3)

    fun verifyIsOwner(context: Context, wavBytes: ByteArray, onOverlap: () -> Unit = {}): Boolean =
        verify(context, wavBytes, mode = 1, onOverlap = onOverlap)

    internal fun verifyActiveCommand(
        context: Context, wavBytes: ByteArray, stillCurrent: () -> Boolean, onOverlap: () -> Unit
    ): Boolean = verify(context, wavBytes, mode = 1, stillCurrent = stillCurrent, onOverlap = onOverlap)

    private fun verify(
        context: Context, wavBytes: ByteArray, mode: Int,
        stillCurrent: () -> Boolean = { true }, onOverlap: () -> Unit = {}
    ): Boolean {
        val owner = ReminderReceiver.currentOwner(context) ?: return false
        val slot = accountSlot(context) ?: return false
        val reference = getOwnerPrintJson(context)
        val settings = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val pair = settings.getString(KEY_SPEAKER + slot, null) ?: return false
        val user = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        val overlap = user.getString("voice_overlap_$owner", "") != "off"
        fun live() = stillCurrent() && owner == ReminderReceiver.currentOwner(context) &&
            slot == accountSlot(context) && isOwnerLockEnabled(context) &&
            pair == settings.getString(KEY_SPEAKER + slot, null) && reference == getOwnerPrintJson(context) &&
            overlap == (user.getString("voice_overlap_$owner", "") != "off")
        if (!live()) return false
        val verdict = runCatching {
            GoldyRust.checkVoice(wavBytes, reference, pair, mode, overlap) { samples ->
                try {
                    if (!live()) null else SpeakerEncoder.encode(context, samples)?.takeIf { live() }
                } finally { samples.fill(0f) }
            }
        }.getOrDefault(0)
        if (!live()) return false
        if (mode == 1 && verdict == 4) onOverlap()
        return verdict == mode
    }

    private fun loadStoredPrint(context: Context): FloatArray? {
        return HandsFreePolicy.decodePrint(getOwnerPrintJson(context))
    }

    fun extractVoiceprint(pcm: ShortArray, minFrames: Int = 5): FloatArray? =
        HandsFreePolicy.extractVoiceprint(pcm, minFrames)
}
