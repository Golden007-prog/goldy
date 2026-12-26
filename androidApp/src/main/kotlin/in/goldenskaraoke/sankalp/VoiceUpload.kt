package `in`.goldenskaraoke.sankalp

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Drop only contiguous low-energy tail frames from recorder-generated WAVs, never inter-word pauses. */
internal object VoiceUpload {
    private const val FRAME_BYTES = 3200 // 100 ms of mono 16-bit PCM at 16 kHz
    fun prepare(wav: ByteArray, silentFrames: Int): ByteArray {
        if (silentFrames !in 4..11 || wav.size < 44 + (silentFrames + 2) * FRAME_BYTES ||
            (wav.size - 44) % FRAME_BYTES != 0) return wav
        val bytes = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.getInt(0) != 0x46464952 || bytes.getInt(4) != wav.size - 8 ||
            bytes.getInt(8) != 0x45564157 || bytes.getInt(12) != 0x20746d66 ||
            bytes.getInt(16) != 16 || bytes.getShort(20).toInt() != 1 || bytes.getShort(22).toInt() != 1 ||
            bytes.getInt(24) != 16000 || bytes.getShort(34).toInt() != 16 ||
            bytes.getInt(36) != 0x61746164 || bytes.getInt(40) != wav.size - 44) return wav
        var quiet = 0
        for (i in 1..silentFrames) {
            val start = wav.size - i * FRAME_BYTES
            var energy = 0L
            for (j in start until start + FRAME_BYTES step 2) {
                val v = bytes.getShort(j).toLong()
                energy += v * v
            }
            if (energy > 160L * 160 * (FRAME_BYTES / 2)) break
            quiet++
        }
        if (quiet <= 3) return wav
        val out = wav.copyOf(wav.size - (quiet - 3) * FRAME_BYTES)
        ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(4, out.size - 8)
            putInt(40, out.size - 44)
        }
        return out
    }
}
