package `in`.goldenskaraoke.sankalp

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

// A series of moving resonances, never a recording of a person.
internal fun phrase(
    leading: Int = 8_000, trailing: Int = 5_000, duration: Int = 2_560, gain: Double = 1.0,
    gap: Int = 0, noise: Int = 0, tones: List<Int> = listOf(360, 1190, 560, 1880, 720, 1510)
): ByteArray {
    val count = leading + trailing + duration * tones.size + gap
    val data = ByteArray(44 + count * 2)
    fun write(at: Int, value: Int, width: Int = 4) {
        repeat(width) { data[at + it] = (value ushr (8 * it)).toByte() }
    }
    write(0, 0x46464952)
    write(4, data.size - 8)
    write(8, 0x45564157)
    write(12, 0x20746d66)
    write(16, 16)
    write(20, 1, 2)
    write(22, 1, 2)
    write(24, 16_000)
    write(28, 32_000)
    write(32, 2, 2)
    write(34, 16, 2)
    write(36, 0x61746164)
    write(40, data.size - 44)
    val random = Random(5300)
    val split = duration * (tones.size / 2)
    for (i in 0 until count) {
        var value = random.nextInt(-noise, noise + 1)
        val index = i - leading
        if (index >= 0 && i < count - trailing && index !in split until split + gap) {
            val offset = if (index < split) index else index - gap
            val t = 2.0 * PI * offset / 16_000
            val envelope = 0.14 + 0.86 * sin(PI * (offset % duration) / duration)
            val f = tones[offset / duration]
            val tone = 2000 * sin(173 * t) + 8100 * sin(f * t) + 3400 * sin((f + 118) * t)
            value += (tone * envelope * gain).toInt()
        }
        write(i * 2 + 44, value.coerceIn(-32768, 32767), 2)
    }
    return data
}
