package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours

internal object OfflineClock {
    private val cities = mapOf(
        "london" to "Europe/London", "new york" to "America/New_York", "nyc" to "America/New_York",
        "dubai" to "Asia/Dubai", "tokyo" to "Asia/Tokyo", "singapore" to "Asia/Singapore",
        "india" to "Asia/Kolkata", "ist" to "Asia/Kolkata", "delhi" to "Asia/Kolkata",
        "kolkata" to "Asia/Kolkata", "mumbai" to "Asia/Kolkata", "utc" to "UTC"
    )
    private val city = cities.keys.joinToString("|")
    private val countdown = Regex("""(?:how many )?days (?:until|till|to) ([0-9]{4}-[0-9]{2}-[0-9]{2})""")
    private val clock = Regex("""(?:what |the )?(?:current )?time(?: is it)? (?:in |at )?($city)""")
    private val conversion = Regex(
        """(?:convert )?([0-9]{1,2})(?::([0-9]{2}))? *(am|pm)? ($city)(?: time)? (?:in|to) ($city)(?: time)?(?: on ([0-9]{4}-[0-9]{2}-[0-9]{2}))?"""
    )

    fun evaluate(q: String, at: Instant? = null, local: TimeZone? = null): String? {
        countdown.matchEntire(q)?.let { m ->
            val today = (at ?: Clock.System.now()).toLocalDateTime(local ?: TimeZone.currentSystemDefault()).date
            val target = parseDate(m.groupValues[1]) ?: return "Check the calendar date."
            val difference = today.daysUntil(target)
            val unit = if (difference == 1 || difference == -1) "day" else "days"
            return when {
                difference > 0 -> "$difference $unit until $target"
                difference < 0 -> "$target was ${-difference} $unit ago"
                else -> "$target is today"
            }
        }
        clock.matchEntire(q)?.let { m ->
            val name = m.groupValues[1]
            return display(name, (at ?: Clock.System.now()).toLocalDateTime(zone(name)))
        }
        val m = conversion.matchEntire(q) ?: return null
        val (hour, minute, meridiem, from, to, date) = m.destructured
        val h = hour.toInt()
        val min = minute.toIntOrNull() ?: 0
        if (min > 59 || h > 23 || (meridiem.isNotEmpty() && h !in 1..12)) return "Check the clock time."
        val hour24 = when (meridiem) {
            "am" -> h % 12
            "pm" -> h % 12 + 12
            else -> h
        }
        val source = zone(from)
        val day = if (date.isEmpty()) (at ?: Clock.System.now()).toLocalDateTime(source).date
            else parseDate(date) ?: return "Check the calendar date."
        val start = LocalDateTime(day, LocalTime(hour24, min))
        val instant = start.toInstant(source)
        // The supported cities with DST (London and New York) change clocks by one hour.
        if (instant.toLocalDateTime(source) != start) return "The clocks skip that time. Choose another time."
        if ((instant + 1.hours).toLocalDateTime(source) == start ||
            (instant - 1.hours).toLocalDateTime(source) == start
        ) return "That hour occurs twice. Give the time in UTC."
        return "${display(from, start)} → ${display(to, instant.toLocalDateTime(zone(to)))}"
    }

    private fun parseDate(raw: String) = try {
        LocalDate.parse(raw)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun zone(name: String) = TimeZone.of(cities.getValue(name))
    private fun display(name: String, stamp: LocalDateTime): String {
        val label = when (name) {
            "ist", "utc", "nyc" -> name.uppercase()
            "new york" -> "New York"
            else -> name.replaceFirstChar { it.uppercase() }
        }
        return "$label ${stamp.hour.toString().padStart(2, '0')}:${stamp.minute.toString().padStart(2, '0')} · ${stamp.date}"
    }
}
