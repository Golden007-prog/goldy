package `in`.goldenskaraoke.sankalp.brain

enum class CursorStyle { Arrow, Dot, Large, Ring }
enum class CursorSpeed(val durationMs: Long) { Slow(440), Balanced(240), Fast(130) }
enum class CursorFeedbackMode { Text, Spoken, Both }

/** Display preferences never contain a consent grant. */
data class CursorAppearance(
    val style: CursorStyle = CursorStyle.Arrow,
    val speed: CursorSpeed = CursorSpeed.Balanced,
    val feedback: CursorFeedbackMode = CursorFeedbackMode.Both,
    val contrast: Boolean = true,
    val whiteCaption: Boolean = false,
    val vibrate: Boolean = false,
    val reducedMotion: Boolean = false,
    val pointFirst: Boolean = false,
    val bengali: Boolean = false
) {
    fun encode() = listOf(style.name, speed.name, feedback.name, contrast, whiteCaption, vibrate,
        reducedMotion, pointFirst, bengali).joinToString(",")
    companion object {
        fun key(owner: String) = "cursor_display_v1:$owner"

        fun allowSpeech(owner: String, get: (String) -> String) =
            owner.isNotBlank() && decode(get(key(owner))).feedback != CursorFeedbackMode.Text
        fun decode(value: String) = runCatching {
            require(value.length in 1..140)
            val parts = value.split(',')
            require(parts.size == 9)
            CursorAppearance(CursorStyle.valueOf(parts[0]), CursorSpeed.valueOf(parts[1]),
                CursorFeedbackMode.valueOf(parts[2]), parts[3].toBooleanStrict(), parts[4].toBooleanStrict(),
                parts[5].toBooleanStrict(), parts[6].toBooleanStrict(), parts[7].toBooleanStrict(),
                parts[8].toBooleanStrict())
        }.getOrDefault(CursorAppearance())
    }
}
