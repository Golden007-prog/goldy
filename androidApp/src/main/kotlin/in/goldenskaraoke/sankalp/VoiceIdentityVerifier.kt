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

    fun isReadyForHandsFree(context: Context): Boolean {
        if (!isOwnerLockEnabled(context) || !isEnrolled(context)) return false
        val owner = ReminderReceiver.currentOwner(context) ?: return false
        val preferences = context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
        if (preferences.getString("wake_first_$owner", "") != "yes") return true
        return listOf("wake_template_v1_", "stop_template_v1_").all {
            WakeTemplate.isPaired(preferences.getString(it + owner, null).orEmpty())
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
        val pcm = wavToPcm16(wavBytes) ?: return null
        val vec: FloatArray
        val speaker: FloatArray
        try {
            if (pcm.size < SAMPLE_RATE * 8) return null
            vec = extractVoiceprint(pcm, minFrames = 32) ?: return null
            if (expectedPrint != null) {
                val original = HandsFreePolicy.decodePrint(expectedPrint) ?: return null
                if (owner != expectedOwner || vec.indices.any { kotlin.math.abs(original[it] - vec[it]) > .000006f }) return null
            }
            speaker = SpeakerGate.enrol(pcm) { SpeakerEncoder.encode(context, it) } ?: return null
        } finally { pcm.fill(0) }
        val bytes = java.nio.ByteBuffer.allocate(speaker.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        speaker.forEach { bytes.putFloat(it) }
        val serialized = vec.joinToString(",") { "%.5f".format(Locale.ROOT, it) }
        if (Thread.currentThread().isInterrupted || accountSlot(context) != slot ||
            ReminderReceiver.currentOwner(context) != owner || epoch != AndroidAudioCoordinator.interruptionEpoch) return null
        if (expectedPrint != null && (getOwnerPrintJson(context) != expectedPrint || !canRefresh(context))) return null
        // A legacy 20-value print alone cannot authorize uploads or commands. Replace the two
        // representations atomically after the whole enrollment passed consistency checks.
        AndroidAudioCoordinator.invalidateCapturedAudio()
        val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_PRINT + slot, "[$serialized]")
            .putString(KEY_SPEAKER + slot, Base64.encodeToString(bytes.array(), Base64.NO_WRAP))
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
        verify(context, wavBytes, acknowledgementOnly = true).first

    // Preserve the existing pause path so the extra speaker veto never blocks an emergency stop.
    fun verifyStopOnly(context: Context, wavBytes: ByteArray): Boolean =
        verify(context, wavBytes, acknowledgementOnly = true, stopOnly = true).first

    fun verifyIsOwner(context: Context, wavBytes: ByteArray, onOverlap: () -> Unit = {}): Pair<Boolean, Float> =
        verify(context, wavBytes, acknowledgementOnly = false, onOverlap = onOverlap)

    internal fun verifyActiveCommand(
        context: Context, wavBytes: ByteArray, stillCurrent: () -> Boolean, onOverlap: () -> Unit
    ): Pair<Boolean, Float> =
        verify(context, wavBytes, acknowledgementOnly = false, stillCurrent = stillCurrent, onOverlap = onOverlap)

    private fun verify(
        context: Context, wavBytes: ByteArray, acknowledgementOnly: Boolean, stopOnly: Boolean = false,
        stillCurrent: () -> Boolean = { true }, onOverlap: () -> Unit = {}
    ): Pair<Boolean, Float> {
        val owner = ReminderReceiver.currentOwner(context) ?: return false to 0f
        val slot = accountSlot(context) ?: return false to 0f
        if (!isOwnerLockEnabled(context)) return false to 0f
        val reference = getOwnerPrintJson(context)
        val stored = HandsFreePolicy.decodePrint(reference) ?: return false to 0f
        val speaker = readSpeaker(context, slot) ?: return false to 0f
        val pcm = wavToPcm16(wavBytes) ?: return false to 0f
        try {
            // An isolated wake sample can be quiet. Bounded gain never applies to transcription,
            // calls or actions. Both enrolled speaker profiles are checked for a wake.
            if (acknowledgementOnly) WakeGain.normalize(pcm)
            val probe = extractVoiceprint(pcm) ?: return false to 0f
            val sim = HandsFreePolicy.similarity(stored, probe)
            val accepted = when {
                stopOnly -> sim >= HandsFreePolicy.MIN_SIMILARITY ||
                    WakeSpeaker.accepts(speaker, pcm, sim) { SpeakerEncoder.encode(context, it) }
                acknowledgementOnly -> WakeSpeaker.accepts(speaker, pcm, sim) { SpeakerEncoder.encode(context, it) }
                sim < HandsFreePolicy.MIN_SIMILARITY -> false
                else -> SpeakerGate.accepts(speaker, pcm) { samples ->
                    if (!stillCurrent()) null else SpeakerEncoder.encode(context, samples)?.takeIf { stillCurrent() }
                }
            }
            if (!accepted || !stillCurrent()) return false to sim
            if (!acknowledgementOnly &&
                context.getSharedPreferences("goldy_v3_prefs", Context.MODE_PRIVATE)
                    .getString("voice_overlap_$owner", "") != "off" && ConcurrentSpeech.suspected(pcm)) {
                onOverlap()
                return false to sim
            }
            return (owner == ReminderReceiver.currentOwner(context) && slot == accountSlot(context) && isOwnerLockEnabled(context) &&
                reference == getOwnerPrintJson(context) && speaker.contentEquals(readSpeaker(context, slot))) to sim
        } finally { pcm.fill(0) }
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
