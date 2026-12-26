package `in`.goldenskaraoke.sankalp.brain

/** A reminder is bound to the signed-in owner both at creation and delivery. */
object ReminderPolicy {
    fun triggerAt(elapsedMillis: Long, delayMinutes: Int): Long? {
        if (elapsedMillis < 0 || delayMinutes <= 0) return null
        val duration = delayMinutes * 60_000L
        if (elapsedMillis > Long.MAX_VALUE - duration) return null
        return elapsedMillis + duration
    }

    fun canDeliver(owner: String?, current: String?): Boolean =
        !owner.isNullOrBlank() && owner == current

    fun safeText(text: String): Boolean =
        text.isNotBlank() && !CommandSafety.isSensitiveField(text) && !CommandSafety.redactOtp(text).second
}
