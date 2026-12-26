package `in`.goldenskaraoke.sankalp.brain

import kotlin.concurrent.Volatile
import kotlin.math.sqrt

/** Published by whichever recorder owns the microphone. Never retain PCM for the UI. */
object VoiceLevel {
    // Discrete states cross the platform boundary. Amplitudes never cause recomposition.
    data class Capsule(val title: String, val detail: String, val listening: Boolean)
    val capsule = kotlinx.coroutines.flow.MutableStateFlow<Capsule?>(null)

    // No replay. A newly opened screen must not react to a stop from a previous session.
    val stops = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    @Volatile var amplitude = 0f
        private set

    fun sample(rms: Double) {
        val target = ((rms.toFloat() - 100f) / 3000f).coerceIn(0f, 1f)
        val previous = amplitude
        amplitude = previous + (target - previous) * if (target > previous) 0.56f else 0.18f
    }

    fun pcm16(bytes: ByteArray, count: Int) {
        val n = count.coerceAtMost(bytes.size) / 2
        if (n <= 0) return
        var squares = 0.0
        for (i in 0 until n) {
            val value = (bytes[2 * i].toInt() and 255) or (bytes[2 * i + 1].toInt() shl 8)
            squares += (value * value).toDouble()
        }
        sample(sqrt(squares / n))
    }

    fun reset() { amplitude = 0f }
}
