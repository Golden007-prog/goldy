package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.sqrt

/** An acoustic filter for hands-free commands, not proof of identity for sensitive actions. */
object HandsFreePolicy {
    const val COOLDOWN_MS = 420L
    const val MIN_SIMILARITY = 0.86f

    fun decodePrint(value: String): FloatArray? {
        if (value.length !in 41..600 || !value.startsWith('[') || !value.endsWith(']')) return null
        val parts = value.substring(1, value.lastIndex).split(',')
        if (parts.size != 20) return null
        val vector = FloatArray(20)
        for (i in vector.indices) vector[i] = parts[i].trim().toFloatOrNull() ?: return null
        return vector.takeIf(::valid)
    }

    fun valid(vector: FloatArray): Boolean =
        vector.size == 20 && vector.all { it.isFinite() } && vector[0] in 0.24f..1.28f &&
            vector[1] in 0f..1.4f && vector[2] in 0.01f..3.99f && vector[3] in 0.03f..1.01f &&
            vector[4] in 0f..4f && (5..19).sumOf { vector[it].toDouble() * vector[it] } in 0.95..1.05

    fun similarity(reference: FloatArray, probe: FloatArray): Float {
        if (!valid(reference) || !valid(probe)) return 0f
        if (probe[0] / reference[0] !in 0.70f..1.43f) return 0f
        var dot = 0.0
        var a = 0.0
        var b = 0.0
        var spectrum = 0.0
        for (i in reference.indices) {
            val x = reference[i].toDouble()
            val y = probe[i].toDouble()
            dot += x * y
            a += x * x
            b += y * y
            if (i >= 5) spectrum += x * y
        }
        // The first five scalar features must not overwhelm a contradictory spectral envelope.
        if (spectrum < 0.65) return 0f
        return (dot / sqrt(a * b)).coerceIn(0.0, 1.0).toFloat()
    }

    enum class CallCommand { TALK, GIVE_MINUTE, BUSY }

    fun callCommand(text: String): CallCommand? = when (WakeWordMatcher.extractAfterWake(text).second) {
        "start talking", "unmute my mic", "i will talk", "i'll talk", "let me talk",
        "मैं बात करूंगा", "मैं बात करूँगी", "আমি কথা বলব" -> CallCommand.TALK
        "give me a minute", "give me one minute", "just give me a minute", "एक मिनट दो",
        "এক মিনিট দাও" -> CallCommand.GIVE_MINUTE
        "i am busy", "i'm busy", "busy assistant", "मैं व्यस्त हूँ", "আমি ব্যস্ত" -> CallCommand.BUSY
        else -> null
    }

    enum class Route { IGNORE, STOP, WAKE, DICTATE, COMMAND, CALL }

    fun route(
        text: String, verified: Boolean, stopOnly: Boolean, dictating: Boolean,
        followUp: Boolean, callActive: Boolean
    ): Route {
        if (!verified || text.isBlank()) return Route.IGNORE
        if (BasicActions90kEngine.isEmergencyStop(text)) return Route.STOP
        if (stopOnly) return Route.IGNORE
        if (callActive) return if (callCommand(text) != null) Route.CALL else Route.IGNORE
        if (dictating) return Route.DICTATE
        val (woke, payload) = WakeWordMatcher.extractAfterWake(text)
        return when {
            woke && payload.isBlank() -> Route.WAKE
            woke || followUp -> Route.COMMAND
            else -> Route.IGNORE
        }
    }
}
