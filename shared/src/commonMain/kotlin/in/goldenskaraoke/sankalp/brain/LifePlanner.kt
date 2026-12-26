package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.model.BookItem
import `in`.goldenskaraoke.sankalp.model.ConsumerHelpers
import `in`.goldenskaraoke.sankalp.model.SkillLesson
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs

internal fun LocalDate.afterDays(days: Int) = LocalDate.fromEpochDays(toEpochDays() + days)
internal fun LocalDate.brief(): String {
    val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    return "$dayOfMonth ${months[monthNumber - 1]}"
}

internal data class ReadingPlan(val book: BookItem?, val pagesLeftToday: Int, val finish: LocalDate?)

internal fun LifeState.todayReading(): ReadingPlan {
    val book = books.firstOrNull { it.totalPages == 0 || it.currentPage < it.totalPages }
    val left = (readingGoal - pagesToday).coerceAtLeast(0)
    if (book == null || book.totalPages == 0) return ReadingPlan(book, left, null)
    val remaining = book.totalPages - book.currentPage
    val afterToday = (remaining - left).coerceAtLeast(0)
    val days = (afterToday + readingGoal - 1) / readingGoal
    return ReadingPlan(book, minOf(remaining, left), date.afterDays(days))
}

internal data class WorkoutPlan(val days: List<LocalDate>, val savedForNextWeek: Boolean) {
    val next: LocalDate? get() = days.firstOrNull()
}

/** Recompute a flexible plan, preserving the split. Never double-book to make up a missed day. */
internal fun LifeState.nextWorkout(target: Int): WorkoutPlan {
    val excluded = events.mapNotNull { runCatching { LocalDate.parse(it.eventDate) }.getOrNull() }.toSet()
    val first = if (gymDoneToday || gymMissedToday) 1 else 0
    val available = (first..(6 - date.dayOfWeek.ordinal)).map { date.afterDays(it) }.filterNot { it in excluded }
    val remaining = (target.coerceIn(0, 7) - completedThisWeek).coerceAtLeast(0)
    val count = minOf(available.size, remaining)
    if (count == 0) {
        val nextWeek = date.afterDays(7 - date.dayOfWeek.ordinal)
        val open = (0..6).map { nextWeek.afterDays(it) }.firstOrNull { it !in excluded }
        return WorkoutPlan(listOfNotNull(open), true)
    }
    // Distribute sessions over the open days, e.g. Mon / Wed / Fri / Sun.
    return WorkoutPlan(List(count) { i -> available[i * (available.size - 1) / (count - 1).coerceAtLeast(1)] }, false)
}

internal fun LifeState.nextTask() = tasks.firstOrNull { !it.isDone }

/** Keep persisted completion IDs while replacing search pages with publisher lessons. */
internal val studyLibrary: List<SkillLesson> = ConsumerHelpers.CURATED_SKILL_LESSONS.map { lesson ->
    when (lesson.id) {
        "ve-2" -> lesson.copy(title = "First cuts in Kdenlive", provider = "Kdenlive", duration = "Quick start",
            url = "https://docs.kdenlive.org/en/getting_started/quickstart.html")
        "ve-3" -> lesson.copy(title = "Edit your first sequence", provider = "Adobe Premiere", duration = "Tutorials",
            url = "https://www.adobe.com/learn/premiere-pro")
        "ve-4" -> lesson.copy(title = "Edit a movie on iPhone", provider = "Apple iMovie", duration = "Guide",
            url = "https://support.apple.com/guide/imovie-iphone/welcome/ios")
        "ai-3" -> lesson.copy(url = "https://huggingface.co/learn/llm-course/chapter1/1")
        "cd-1" -> lesson.copy(title = "A tour of Kotlin")
        "fn-3" -> lesson.copy(title = "Personal finance")
        "lw-1" -> lesson.copy(title = "Look up an Indian Act")
        "lw-2" -> lesson.copy(title = "How to reason inductively", provider = "Duke University", duration = "Coursera",
            url = "https://www.coursera.org/learn/inductive-reasoning")
        "lw-3" -> lesson.copy(title = "Public speaking techniques", provider = "Toastmasters", duration = "Guide",
            url = "https://www.toastmasters.org/resources/public-speaking-tips")
        else -> lesson
    }
}

internal fun careerStep(role: String): String {
    val name = role.lowercase()
    return when {
        "football" in name || "athlete" in name -> "Review one play and write down a drill for your next practice"
        "science" in name || "scientist" in name -> "Choose one question and outline an experiment that could answer it"
        "law" in name -> "Brief one case in three lines covering the facts, issue and ruling"
        "finance" in name -> "Compare revenue and cash flow in one annual report"
        "video" in name || "edit" in name -> "Cut a 30-second sequence and watch it back without sound"
        "ai" in name || "ml" in name -> "Run a baseline model and inspect three predictions it got wrong"
        "code" in name || "coding" in name || "developer" in name -> "Write one small test and make it pass"
        else -> "Write one milestone for your goal and break it into three small steps"
    }
}

/** All monetary inputs are paise. Round the discount once per order before adding shipping. */
internal data class MarketComparison(
    val delivered: Long, val onlineCount: Int, val local: Long, val localCount: Int
) {
    val onlinePerUnit get() = (delivered + onlineCount / 2) / onlineCount
    val localPerUnit get() = (local + localCount / 2) / localCount
    val differencePerUnit get() = abs(onlinePerUnit - localPerUnit)
    val better get() = when {
        onlinePerUnit < localPerUnit -> "Online"
        onlinePerUnit > localPerUnit -> "Local shop"
        else -> "Same unit price"
    }
}

internal fun paise(raw: String): Long? {
    val parts = raw.trim().split('.')
    if (parts.size !in 1..2 || parts[0].length !in 1..8 || parts[0].any { !it.isDigit() }) return null
    val fraction = parts.getOrNull(1).orEmpty()
    if (fraction.length > 2 || fraction.any { !it.isDigit() }) return null
    return (parts[0].toLongOrNull() ?: return null) * 100 + (fraction.padEnd(2, '0').toLongOrNull() ?: return null)
}

internal fun deliveredPrice(online: String, shipping: String, discount: String): Long? {
    val price = paise(online)?.takeIf { it > 0 } ?: return null
    val fee = paise(shipping.ifBlank { "0" }) ?: return null
    val rate = paise(discount.ifBlank { "0" })?.takeIf { it <= 10_000 } ?: return null
    return price - (price * rate + 5_000) / 10_000 + fee
}

internal fun compareMarket(
    online: String, local: String, shipping: String, discount: String, onlineCount: String, localCount: String
): MarketComparison? {
    val delivered = deliveredPrice(online, shipping, discount) ?: return null
    val shop = paise(local)?.takeIf { it > 0 } ?: return null
    val n = onlineCount.toIntOrNull()?.takeIf { it in 1..100_000 } ?: return null
    val m = localCount.toIntOrNull()?.takeIf { it in 1..100_000 } ?: return null
    return MarketComparison(delivered, n, shop, m)
}

internal data class LifeReminder(val date: LocalDate, val time: LocalTime, val delayMinutes: Int, val dueAtMillis: Long) {
    val label get() = "${date.brief()} · $time"
}

internal fun lifeReminder(
    time: LocalTime,
    on: LocalDate? = null,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault()
): LifeReminder? {
    val day = on ?: now.toLocalDateTime(zone).date
    val next = LocalDateTime(day, time).toInstant(zone)
    val due = if (next > now) next else if (on != null) return null else LocalDateTime(day.afterDays(1), time).toInstant(zone)
    val local = due.toLocalDateTime(zone)
    val minutes = (due.epochSeconds - now.epochSeconds + 59) / 60
    if (minutes !in 1L..Int.MAX_VALUE.toLong()) return null
    return LifeReminder(local.date, local.time, minutes.toInt(), due.toEpochMilliseconds())
}

/** Derive remaining time from the start instant. Leaving the tab or process never counts extra minutes. */
internal fun LifeState.elapsedFocus(now: Long, zone: TimeZone = TimeZone.currentSystemDefault()): LifeState {
    val start = focusStartedAt ?: return this
    if (now <= start) return this
    val elapsed = (now - start).coerceAtMost(focusRemaining.toLong()).toInt()
    val remaining = focusRemaining - elapsed
    val afterMidnight = (start + elapsed - date.atStartOfDayIn(zone).epochSeconds).coerceIn(0, elapsed.toLong()).toInt()
    val credited = focusSeconds + afterMidnight
    val result = copy(
        focusStartedAt = if (remaining > 0) now else null,
        focusRemaining = remaining,
        focusMinutes = (focusMinutes + credited / 60).coerceAtMost(1440),
        focusSeconds = credited % 60
    )
    return if (credited >= 60) result.recordActivity() else result
}
