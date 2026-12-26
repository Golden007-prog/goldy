package `in`.goldenskaraoke.sankalp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.brain.DialTargets
import `in`.goldenskaraoke.sankalp.brain.lifeReminder
import `in`.goldenskaraoke.sankalp.model.FamilyContact
import `in`.goldenskaraoke.sankalp.model.SocialBufferItem
import `in`.goldenskaraoke.sankalp.platform.PlatformBridge
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Save on each edit, even if the user leaves the tab before the next frame. */
internal class AccountList<T>(
    name: String,
    private val owner: String,
    serializer: KSerializer<T>,
    get: (String, String) -> String,
    private val put: (String, String) -> Unit
) : AbstractMutableList<T>() {
    private val key = "life_${name}_v1_$owner"
    private val codec = ListSerializer(serializer)
    private val json = Json { ignoreUnknownKeys = true }
    private val saved = if (owner.isBlank()) "" else get(key, "")
    private val loaded = runCatching { if (saved.isEmpty()) emptyList() else json.decodeFromString(codec, saved) }
    private val items = loaded.getOrDefault(emptyList()).toMutableStateList()
    override val size: Int get() = items.size
    override fun get(index: Int): T = items[index]
    override fun add(index: Int, element: T) {
        items.add(index, element)
        save()
    }
    override fun removeAt(index: Int) = items.removeAt(index).also { save() }
    override fun set(index: Int, element: T) = items.set(index, element).also { save() }
    private fun save() {
        if (owner.isBlank()) return
        if (loaded.isFailure) put("${key}_backup", saved)
        put(key, json.encodeToString(codec, items))
    }
}

@Composable
internal fun <T> rememberAccountList(
    bridge: PlatformBridge, name: String, serializer: KSerializer<T>, signedIn: Boolean = true
): MutableList<T> {
    val owner = if (signedIn) bridge.getLocalPref("auth_user_id") else ""
    return remember(bridge, name, owner) {
        AccountList(name, owner, serializer, bridge::getLocalPref, bridge::setLocalPref)
    }
}

@Composable
internal fun rememberFamilyList(bridge: PlatformBridge, isSignedIn: Boolean) =
    rememberAccountList(bridge, "family", FamilyContact.serializer(), isSignedIn)

internal data class PlannedReminder(val label: String, val delayMinutes: Int, val dueAtMillis: Long)

@Serializable
internal data class FamilyCallPlan(val phone: String, val due: String, val reminderId: Int? = null)

/** The lower ID range belongs to fixed Life controls and indexed weekly routines. */
internal fun nextAppointmentId(previous: String): Int? {
    val current = if (previous.isEmpty()) 10_000_000 else previous.toIntOrNull() ?: return null
    return if (current in 10_000_000 until Int.MAX_VALUE) current + 1 else null
}

/** Only invoked from a user action on the UI thread. A failed write must never reuse an alert. */
internal fun PlatformBridge.allocateAppointment(): Int? {
    val owner = getLocalPref("auth_user_id")
    if (owner.isBlank()) return null
    val key = "next_appointment_$owner"
    val id = nextAppointmentId(getLocalPref(key)) ?: return null
    setLocalPref(key, id.toString())
    return id.takeIf { getLocalPref(key) == id.toString() && getLocalPref("auth_user_id") == owner }
}

internal fun appointmentId(entry: String): Int? =
    entry.takeIf { it.startsWith("alert-") }?.removePrefix("alert-")?.toIntOrNull()?.takeIf { it > 10_000_000 }

internal fun familyPhone(raw: String): String? = DialTargets.number(raw)
    ?.takeIf { it.removePrefix("+").length in 10..15 && !CommandSafety.isEmergencyNumber(it) }

internal fun shareableDraft(value: String): Boolean =
    value.isNotBlank() && !CommandSafety.redactOtp(value).second

internal fun queueDraft(
    id: String, channels: List<String>, text: String, due: PlannedReminder?
): SocialBufferItem? {
    if (!shareableDraft(text) || channels.isEmpty() || text.length > 4000) return null
    return SocialBufferItem(id, channels.distinct().joinToString(", "), text.trim(), due?.label.orEmpty(),
        if (due == null) "idea" else "scheduled")
}

internal fun customReminder(
    day: String, at: String, now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()
): PlannedReminder? {
    if (day.length != 10 || at.length != 5) return null
    val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return null
    val time = runCatching { LocalTime.parse(at) }.getOrNull() ?: return null
    val due = lifeReminder(time, date, now, zone) ?: return null
    // Require an actual clock time on that date, including daylight-saving gaps.
    if (date != due.date || time != due.time) return null
    return PlannedReminder("$date · $time", due.delayMinutes, due.dueAtMillis)
}

internal enum class ReminderSlot(val label: String, val hour: Int, val minute: Int) {
    Reading("Next 9:30 pm", 21, 30),
    TomorrowReview("Tomorrow 9:00 am", 9, 0),
    EveningGreeting("Next 8:30 pm", 20, 30),
    TomorrowGreeting("Tomorrow 7:30 am", 7, 30),
    SundayGreeting("Sun 9:00 am", 9, 0),
    EveningPost("Next 6:30 pm", 18, 30),
    TomorrowPost("Tomorrow 9:00 am", 9, 0),
    ThursdayPost("Thu 12:30 pm", 12, 30);

    fun plan(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): PlannedReminder {
        val date = now.toLocalDateTime(zone).date
        val offset = when (this) {
            TomorrowGreeting, TomorrowPost, TomorrowReview -> 1
            SundayGreeting -> 6 - date.dayOfWeek.ordinal
            ThursdayPost -> (3 - date.dayOfWeek.ordinal + 7) % 7
            else -> 0
        }
        fun at(daysAhead: Int) = LocalDateTime(
            LocalDate.fromEpochDays(date.toEpochDays() + daysAhead), LocalTime(hour, minute)
        )
        var due = at(offset)
        if (due.toInstant(zone) <= now) {
            due = at(if (this == SundayGreeting || this == ThursdayPost) 7 else 1)
        }
        val seconds = due.toInstant(zone).epochSeconds - now.epochSeconds
        return PlannedReminder("${due.date} · ${due.time}", ((seconds + 59) / 60).toInt().coerceAtLeast(1), due.toInstant(zone).toEpochMilliseconds())
    }
}
