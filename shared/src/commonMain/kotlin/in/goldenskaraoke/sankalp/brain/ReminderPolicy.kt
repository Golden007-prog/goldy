package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** A reminder is bound to the signed-in owner both at creation and delivery. */
object ReminderPolicy {
    val goalRoutes = setOf("life:books", "life:gym", "life:money", "life:skills", "life:focus", "family", "post")
    fun destination(route: String?): String? = route?.takeIf { it in goalRoutes || it == "sheet:streaks" }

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

    fun isCurrent(owner: String?, current: String?, storedToken: String?, receivedToken: String?): Boolean =
        canDeliver(owner, current) && !storedToken.isNullOrBlank() && storedToken == receivedToken

    internal fun cloudSafe(vararg values: String): Boolean {
        val text = values.filter { it.isNotBlank() }.joinToString(" ")
        return safeText(text) && values.none { CommandSafety.redactOtp(it).second }
    }

    private val clock = Regex("""([0-9]{1,2})(?::([0-9]{2}))? *(am|pm)?""")
    private val weekdays = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val daySuffix = Regex(""" (?:on )?(today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday)$""")
    private val timeWords = Regex(
        """\b(?:today|tonight|tomorrow|yesterday|next|every|daily|weekly|morning|evening|afternoon|""" +
            """mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\b|""" +
            """\b(?:at|on) +\p{Nd}|\p{Nd}(?:\s*[ap]m\b|:\p{Nd})|\bin \p{Nd}+ (?:minutes?|hours?|days?)\b"""
    )
    internal fun specifiesTime(text: String) = timeWords.containsMatchIn(text) || " at " in text

    /** Whole free-form requests with a trailing clock, kept separate from catalog routines. */
    internal fun clockRequest(
        text: String, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()
    ): Pair<String, Int>? = clockAppointment(text, now, zone)?.let { it.first to it.second.delayMinutes }

    internal fun clockAppointment(
        text: String, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()
    ): Pair<String, LifeReminder>? {
        if (text.length !in 5..512 || " at " !in text) return null
        val time = clock.matchEntire(text.substringAfterLast(" at ")) ?: return null
        val (hour, min, meridiem) = time.destructured
        val h = hour.toInt()
        val m = min.toIntOrNull() ?: 0
        if (h > 23 || m > 59 || (meridiem.isNotEmpty() && h !in 1..12)) return null
        val hour24 = if (meridiem.isBlank()) h else h % 12 + if (meridiem == "pm") 12 else 0
        val prefix = text.substringBeforeLast(" at ")
        val match = daySuffix.find(prefix)
        val title = prefix.take(match?.range?.first ?: prefix.length).trim()
        if (title.isEmpty() || title == "to" || specifiesTime(title) || title.startsWith("at ")) return null
        val today = now.toLocalDateTime(zone).date
        val day = match?.groupValues?.get(1)
        val date = when (day) {
            null -> null
            "today" -> today
            "tomorrow" -> today.afterDays(1)
            else -> today.afterDays((weekdays.indexOf(day) - today.dayOfWeek.ordinal + 7) % 7)
        }
        val local = LocalTime(hour24, m)
        val due = lifeReminder(local, date, now, zone)
            ?: if (day in weekdays && date == today) lifeReminder(local, today.afterDays(7), now, zone) else null
        if (due == null || due.time != local) return null
        return title to due
    }
}
