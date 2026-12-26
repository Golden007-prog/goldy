package `in`.goldenskaraoke.sankalp

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class WakeAndUploadTest {
    private fun wav(n: Int, voiced: Set<Int>): ByteArray {
        val size = n * 3200
        val wave = ByteBuffer.allocate(size + 44).order(ByteOrder.LITTLE_ENDIAN)
        wave.putInt(0x46464952).putInt(size + 36).putInt(0x45564157).putInt(0x20746d66)
        wave.putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
        wave.putInt(0x61746164).putInt(size)
        for (i in 0 until n) repeat(1600) { wave.putShort(if (i in voiced) 1800 else 25) }
        return wave.array()
    }

    @Test fun intactCommandAndThreeTrailingFrames() {
        val source = wav(25, setOf(3,5,15))
        val copy = source.copyOf()
        assertArrayEquals(wav(19, setOf(3,5,15)), VoiceUpload.prepare(source,9))
        assertArrayEquals(copy,source)
    }
    @Test fun quietSpeechAtEndStopsTrimming() {
        val source = wav(24, setOf(4,20))
        assertSame(source,VoiceUpload.prepare(source,9))
    }
    @Test fun unexpectedHeadersOrPauseAreUntouched() {
        val source = wav(19,setOf(3,8))
        assertSame(source,VoiceUpload.prepare(source,2))
        assertSame(source,VoiceUpload.prepare(source,50))
        source[4] = 0
        assertSame(source,VoiceUpload.prepare(source,7))
    }
    @Test fun cleanSoftWakeCanBeHeard() {
        val quiet = ShortArray(18000) { if (it in 3000..13000) 650 else 20 }
        assertTrue(WakeGain.normalize(quiet))
        assertEquals(1950,quiet[5000].toInt())
    }
    @Test fun noBoostForHissSilenceOrClipping() {
        assertFalse(WakeGain.normalize(ShortArray(16000)))
        assertFalse(WakeGain.normalize(ShortArray(16000){ 720 }))
        assertFalse(WakeGain.normalize(ShortArray(16000){ if (it>2000) Short.MAX_VALUE else 0 }))
    }
}
