package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** These are the owner's check-ins, not an estimate of an external account's streak. */
@Serializable
internal data class SnapCheck(val day: LocalDate, val count: Int)

@Serializable
internal data class SnapStreak(
    val id: Int, val nickname: String, val last: SnapCheck? = null, val previous: SnapCheck? = null,
    val reminderAt: Long? = null
) {
    fun due(today: LocalDate) = last == null || last.day < today
    fun kept(today: LocalDate) = last?.day == today
    fun count(today: LocalDate): Int {
        val check = last ?: return 0
        return if (today.toEpochDays() - check.day.toEpochDays() in 0..1) check.count else 0
    }

    fun mark(today: LocalDate, zone: TimeZone): SnapStreak {
        if (!due(today)) return this
        val later = reminderAt?.takeIf { Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date > today }
        return copy(previous = last, last = SnapCheck(today, count(today) + 1), reminderAt = later)
    }

    fun undo(today: LocalDate): SnapStreak =
        if (kept(today)) copy(last = previous, previous = null) else this

    fun reminder(now: Instant): Instant? = reminderAt?.let { Instant.fromEpochMilliseconds(it) }?.takeIf { it > now }
}

@Serializable
internal data class SnapList(val next: Int = FIRST, val people: List<SnapStreak> = emptyList()) {
    companion object {
        const val FIRST = 7_100_000
        const val LIMIT = 7_200_000
        const val MAX_PEOPLE = 100
        const val ROUTE = "sheet:streaks"
        const val ALERT_TITLE = "Goldy"
        const val ALERT_BODY = "Time to check your private list."
        private val spaces = Regex("""\s+""")
        private val namePattern = Regex("""[\p{L}\p{M} .’'-]+""")

        fun cleanName(raw: String): String? {
            if (raw.length > 64 || raw.any { it.isISOControl() }) return null
            val label = raw.trim().replace(spaces, " ")
            return label.takeIf {
                it.length in 1..28 && it.any(Char::isLetter) && namePattern.matches(it) &&
                    !CommandSafety.isSensitiveLabel(it) && !it.contains("www.", true)
            }
        }

        fun reminder(raw: String, now: Instant, zone: TimeZone): LifeReminder? {
            if (raw.length != 5 || raw[2] != ':') return null
            val time = runCatching { LocalTime.parse(raw) }.getOrNull() ?: return null
            return lifeReminder(time, now = now, zone = zone)?.takeIf { it.time == time }
        }
    }

    fun valid(): Boolean = next in FIRST..LIMIT && people.size <= MAX_PEOPLE &&
        people.distinctBy { it.id }.size == people.size &&
        people.distinctBy { it.nickname.lowercase() }.size == people.size &&
        people.all {
            it.id in FIRST until next && it.nickname == cleanName(it.nickname) &&
                (it.last == null || it.last.count in 1..1_000_000) &&
                (it.previous == null || (it.last != null && it.previous.day < it.last.day &&
                    it.previous.count in 1..1_000_000)) &&
                (it.reminderAt == null || it.reminderAt in 1..253_402_300_799_999L)
        }

    fun putName(raw: String, id: Int? = null): SnapList? {
        val name = cleanName(raw) ?: return null
        if (people.any { it.id != id && it.nickname.equals(name, true) }) return null
        if (id != null) return update(id) { it.copy(nickname = name) }
        if (next >= LIMIT || people.size >= MAX_PEOPLE) return null
        return copy(next = next + 1, people = people + SnapStreak(next, name))
    }

    fun update(id: Int, transform: (SnapStreak) -> SnapStreak): SnapList? {
        if (people.none { it.id == id }) return null
        return copy(people = people.map { if (it.id == id) transform(it) else it }).takeIf { it.valid() }
    }

    fun remove(id: Int) = copy(people = people.filterNot { it.id == id })
}

/** Never overwrite a different owner's data, a damaged list or changes from a newer screen. */
internal class SnapListStore(
    private val owner: String, private val get: (String, String) -> String,
    private val put: (String, String) -> Unit
) {
    private val key = "snap_checkins_v1_" + owner
    fun current() = owner.isNotBlank() && owner == get("auth_user_id", "")

    fun load(): SnapList? {
        if (!current()) return null
        val raw = get(key, "")
        if (raw.isEmpty()) return SnapList()
        if (raw.length > 64_000) return null
        return runCatching { Json.decodeFromString<SnapList>(raw) }.getOrNull()?.takeIf { it.valid() && current() }
    }

    fun save(before: SnapList, after: SnapList): Boolean {
        if (!after.valid() || before != load() || !current()) return false
        put(key, Json.encodeToString(after))
        return load() == after
    }

    /** No nickname or account data goes in the notification. Roll back a rejected change. */
    fun remind(before: SnapList, id: Int, due: Long, schedule: (Int, Long) -> Boolean): SnapList? {
        val updated = before.update(id) { it.copy(reminderAt = due) } ?: return null
        if (!save(before, updated)) return null
        if (current() && runCatching { schedule(id, due) }.getOrDefault(false)) {
            return updated.takeIf { current() }
        }
        save(updated, before)
        return null
    }
}

/** Whole utterances only. A request involving a recipient never becomes a shutter or Save command. */
enum class SnapRequest {
    Streaks, Launch, Photo, Save, Manual;

    companion object {
        const val STREAKS_ROUTE = SnapList.ROUTE
        private val spokenApp = Regex("""\bsnap chat\b""")
        private val polite = Regex("""^(?:(?:can|could|would|will) you )?(?:please |kindly |zara )?""")
        private val photo = Regex(
            """(?:(?:(?:take|click|capture|snap) (?:a |one )?(?:photo|picture|pic|snap) (?:in|on|with|using) snapchat)|""" +
                """(?:(?:open |launch )?snapchat (?:and |then |and then )?(?:take|click|capture|snap) (?:a |one )?(?:photo|picture|pic|snap))|""" +
                """(?:take|click) (?:a )?snapchat (?:photo|picture|pic)|snapchat (?:pe |par |mein |kholo |khol do |khol ke |open karke )?(?:photo|pic) (?:lo|kheecho|khicho|khincho))"""
        )
        private val reserved = Regex("""(?:^|\s)(?:snapchat|snap chat|a snap|this snap|my snap|snaps)(?:\s|$)""")
        private val sharing = Regex("""(?:^|\s)(?:send|share|publish|story|post|forward|bhejo|भेजो|भेज दो|পাঠাও)(?:\s|$)""")

        fun parse(raw: String): SnapRequest? {
            if (raw.length !in 2..180 || BasicActions90kEngine.isEmergencyStop(raw) ||
                CommandSafety.isSensitiveLabel(raw) || CommandSafety.blocksCommand(raw)) return null
            val payload = WakeWordMatcher.commandPayload(raw).lowercase().replace(spokenApp, "snapchat")
                .replaceFirst(polite, "").removeSuffix(" please").removeSuffix(" for me")
            if (payload in setOf("open streaks", "my streaks", "show my streaks", "open snap streaks", "open snapchat streaks",
                    "show my snapchat streaks", "snapchat streaks", "snap streaks", "streaks kholo",
                    "check my streaks", "snapchat streaks kholo", "मेरी स्ट्रीक दिखाओ", "স্ট্রিক দেখাও")) return Streaks
            if (payload in setOf("open snapchat", "open snapchat camera", "snapchat", "snapchat kholo",
                    "snapchat khol do", "launch snapchat", "स्नैपचैट खोलो", "স্ন্যাপচ্যাট খোলো")) return Launch
            if (photo.matches(payload) || payload in setOf("snapchat kholo, photo lo", "snapchat पर फोटो लो",
                    "स्नैपचैट पर फोटो लो", "स्नैपचैट में फोटो खींचो", "स्नैपचैट खोलकर फोटो लो", "स्नैपचैट खोलो फोटो लो",
                    "স্ন্যাপচ্যাটে ছবি তোলো", "স্ন্যাপচ্যাট খুলে ছবি তোলো", "ஸ்னாப்சாட்டில் படம் எடு",
                    "స్నాప్‌చాట్‌లో ఫోటో తీయి", "स्नॅपचॅटवर फोटो काढ", "સ્નેપચેટમાં ફોટો લો")) return Photo
            if (payload in setOf("save this snap", "save my snap", "save this snapchat photo", "save the snapchat preview",
                    "save this snapchat preview", "snapchat photo save karo", "स्नैप सेव करो", "স্ন্যাপ সেভ করো")) return Save
            if (reserved.containsMatchIn(payload) && sharing.containsMatchIn(payload) &&
                !EverydaySpeech.isQuestion(payload)) return Manual
            return null
        }
    }
}
