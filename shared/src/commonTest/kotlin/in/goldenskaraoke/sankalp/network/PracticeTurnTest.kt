package `in`.goldenskaraoke.sankalp.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PracticeTurnTest {
    private fun wave(size: Int = 32_000) = ByteArray(44 + size).apply {
        fun put(i: Int, value: Int, count: Int = 4) {
            repeat(count) { this[i + it] = (value ushr (it * 8)).toByte() }
        }
        "RIFF".encodeToByteArray().copyInto(this)
        put(4, size + 36)
        "WAVEfmt ".encodeToByteArray().copyInto(this, 8)
        put(16, 16)
        put(20, 1, 2)
        put(22, 1, 2)
        put(24, 16_000)
        put(28, 32_000)
        put(32, 2, 2)
        put(34, 16, 2)
        "data".encodeToByteArray().copyInto(this, 36)
        put(40, size)
    }

    @Test fun practiceRequiresOwnerVerificationBeforeConvertingToPcm() {
        val clip = wave()
        assertNull(PracticeTurn.verifiedPcm(clip) { false })
        val pcm = PracticeTurn.verifiedPcm(clip) { it === clip }
        assertEquals(32_000, pcm?.size)
    }

    @Test fun damagedAndOversizeClipsNeverReachVerifier() {
        val invalid = listOf(wave(3), wave(16_001), wave(288_002), wave().apply { this[22] = 2 },
            wave().apply { this[24] = 3 }, wave().apply { this[40] = 0x11 })
        invalid.forEach { assertNull(PracticeTurn.verifiedPcm(it) { error("Invalid WAV reached verifier") }) }
    }

    @Test fun protectedOrSpokenStopRepliesNeverPlay() {
        listOf("", "Goldy stop", "Tap pay", "Use OTP १२३४", "1/2/3/4 is my code",
            "Visit https://invalid.example/", "__NAV__:life", "x".repeat(801)).forEach {
            assertFalse(PracticeTurn.safeCaption(it), it)
        }
    }

    @Test fun normalRepliesAllowIndicAndEnglishText() {
        listOf("Where are you travelling today?", "आप कहाँ जा रहे हैं?", "আজ কেমন আছো?").forEach {
            assertTrue(PracticeTurn.safeCaption(it), it)
        }
    }
}
