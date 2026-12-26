package `in`.goldenskaraoke.sankalp.brain

import kotlinx.datetime.LocalDate

internal enum class SnapDesign(val label: String) {
    Orbit("Orbit"), Dots("Dots"), Poster("Poster")
}

/** Only these display fields can reach the renderer. No account, contacts, history or reminder data. */
internal class SnapCard private constructor(
    val days: Int, val name: String?, val caption: String, val style: SnapDesign, val light: Boolean
) {
    val unit get() = if (days == 1) "DAY" else "DAYS"
    val description get() = listOfNotNull("$days $unit", name, caption.takeIf { it.isNotBlank() }).joinToString(". ")

    companion object {
        const val MAX_LENGTH = 72
        private val contact = Regex("""\p{Cf}|://|www\.|@|[\p{L}0-9-]+\.[a-z]{2,}\b|(?:\p{Nd}[\s-]*){4}""", RegexOption.IGNORE_CASE)
        private val spaces = Regex("""\s+""")

        private fun suitable(value: String): Boolean =
            value.none { it.isISOControl() } && !contact.containsMatchIn(value) &&
                !CommandSafety.isSensitiveLabel(value) && !CommandSafety.redactOtp(value).second

        fun create(
            person: SnapStreak, today: LocalDate, caption: String, style: SnapDesign,
            light: Boolean, includeName: Boolean = false
        ): SnapCard? {
            val count = person.count(today)
            if (count !in 1..1_000_000 || caption.length > MAX_LENGTH || !suitable(caption)) return null
            if (includeName && (SnapList.cleanName(person.nickname) != person.nickname ||
                    !suitable(person.nickname))) return null
            return SnapCard(count, person.nickname.takeIf { includeName },
                caption.trim().replace(spaces, " "), style, light)
        }
    }
}

/** One random URI per user-initiated share. Expiry uses elapsed time, independent of local clock edits. */
internal class SnapCardGrant(private val owner: String, val token: String, private val createdAt: Long) {
    companion object { const val LIFETIME_MS = 5 * 60_000L }

    fun valid(account: String?, presented: String, unlocked: Boolean, now: Long): Boolean =
        unlocked && owner.isNotBlank() && owner == account && token.isNotBlank() && presented == token &&
            createdAt >= 0 && now >= createdAt && now - createdAt in 0L until LIFETIME_MS
}
