package `in`.goldenskaraoke.sankalp.engine

/**
 * Pure-Kotlin 64-bit 8x8 luminance perceptual frame-delta gate (Chapter 24).
 * Suppresses <12.5% visual UI noise (<8 Hamming bits) to save ~88% of Sarvam credits.
 */
object FrameDeltaGate {

    fun compute64BitHash(luma64: IntArray): ULong {
        require(luma64.size == 64) { "Expected exactly 64 luminance samples (8x8 grid)" }
        val mean = luma64.sum() / 64
        var hash = 0uL
        for (i in 0 until 64) {
            if (luma64[i] >= mean) {
                hash = hash or (1uL shl i)
            }
        }
        return hash
    }

    fun hammingBits(prevHash: ULong, nextHash: ULong): Int =
        (prevHash xor nextHash).countOneBits()

    fun shouldTransmitFrame(prevHash: ULong, nextHash: ULong, minBitDelta: Int = 8): Boolean =
        hammingBits(prevHash, nextHash) >= minBitDelta

    fun hashFromText(text: String): ULong {
        val buckets = IntArray(64)
        text.forEachIndexed { idx, ch ->
            buckets[idx % 64] = (buckets[idx % 64] + ch.code) % 256
        }
        return compute64BitHash(buckets)
    }

    fun toHex(hash: ULong): String = hash.toString(16).padStart(16, '0')
}
