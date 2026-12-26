package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/** Everything here is a local calculation. No balances, transactions or health records are accessed. */
internal object AdvancedTools {
    private const val AMOUNT = """([0-9]{1,14}(?:\.[0-9]{1,2})?)"""
    private val investment = Regex(
        """(emi|sip|compound interest)(?: for| on| of)? (?:inr )?$AMOUNT(?: rupees?| inr)?( per month| monthly)? at ([0-9]{1,3}(?:\.[0-9]{1,6})?) *(?:%|percent)(?: per year| pa| annual)? for ([0-9]{1,3}) (years?|months?|yrs?|mos?)"""
    )
    private val split = Regex(
        """(?:split|divide) (?:inr )?$AMOUNT(?: rupees?| inr)? (?:among|between|by|into|/) ([0-9]{1,6})(?: people| friends| ways| persons)?(?: with (?:a )?([0-9]{1,3}(?:\.[0-9]{1,2})?) *(?:%|percent) tip)?"""
    )

    private const val SIZE = """([0-9]{1,3}(?:\.[0-9]{1,2})?)"""
    private const val MEASUREMENTS = """height $SIZE *(cm|m)? weight $SIZE(?: *kg)?"""
    private val bmi = Regex("bmi $MEASUREMENTS")
    private val bmr = Regex("""bmr (?:(male|female|man|woman) )?$MEASUREMENTS age ([0-9]{1,3})(?: (male|female|man|woman))?""")
    private val water = Regex("""(?:daily )?water (?:intake(?: target)?|target|goal)(?: for)?(?: (male|female|man|woman))?(?: (?:weight )?$SIZE(?: *kg)?)?""")
    private val pace = Regex("""pace(?: for)? $SIZE *(km|kilomet(?:er|re)s?|mi|miles?) in ([0-9]{1,4}(?:\.[0-9]{1,2})?) *(minutes?|mins?|hours?|hrs?|seconds?|secs?)""")

    fun evaluate(q: String): String? {
        when {
            q.startsWith("emi ") || q.startsWith("sip ") || q.startsWith("compound interest ") ->
                investment.matchEntire(q)?.let { return project(it) }
            q.startsWith("split ") || q.startsWith("divide ") -> split.matchEntire(q)?.let { m ->
                val (amount, count, tip) = m.destructured
                if (count.toInt() == 0) return "Cannot divide by zero."
                val base = amount.toDouble()
                val rate = tip.toDoubleOrNull() ?: 0.0
                val total = base * (1 + rate / 100)
                val prefix = if (tip.isEmpty()) "" else "Including ${fmt(rate)}% tip, "
                val ways = count.toInt()
                return "${prefix}₹${fmt(total)} split $ways ways is ₹${fmt(total / ways)} each"
            }
            q.startsWith("bmi ") -> bmi.matchEntire(q)?.let { m ->
                val (height, unit, weight) = m.destructured
                val cm = centimetres(height, unit)
                val kg = weight.toDouble()
                if (cm !in 30.0..300.0 || kg <= 0) return "Check height in cm and weight in kg."
                return "BMI ${fmt(kg * 10000 / (cm * cm))} kg/m²"
            }
            q.startsWith("bmr ") -> bmr.matchEntire(q)?.let { m ->
                val (first, height, unit, weight, age, last) = m.destructured
                val cm = centimetres(height, unit)
                val kg = weight.toDouble()
                if (first.isEmpty() == last.isEmpty() || age.toInt() !in 19..78 || cm !in 80.0..260.0 || kg <= 0)
                    return "Use one sex, height in cm, weight in kg and an age from 19 to 78."
                // Mifflin–St Jeor simplified equation for resting energy expenditure, PMID 2305711.
                val offset = if ((first + last) in listOf("male", "man")) 5 else -161
                val energy = 10 * kg + 6.25 * cm - 5 * age.toInt() + offset
                if (energy <= 0) return "Check height, weight and age."
                return "Estimated resting energy ≈ ${energy.roundToInt()} kcal/day"
            }
            "water" in q -> water.matchEntire(q)?.let { m ->
                // EFSA's population reference includes food moisture. Never translate this into a drink quota.
                val range = when (m.groupValues[1]) {
                    "male", "man" -> "2.5 L"
                    "female", "woman" -> "2 L"
                    else -> "2 L for women, 2.5 L for men"
                }
                return "Adult reference at moderate activity and temperature · $range daily including food and drinks. Individual needs vary."
            }
            q.startsWith("pace ") -> pace.matchEntire(q)?.let { m ->
                val (distance, unit, duration, period) = m.destructured
                if (distance.toDouble() <= 0 || duration.toDouble() <= 0) return "Use a positive time and distance."
                val scale = when (period.first()) { 'h' -> 3600; 'm' -> 60; else -> 1 }
                val seconds = (duration.toDouble() * scale / distance.toDouble()).roundToInt()
                if (seconds == 0) return "Pace is below one second per unit."
                val per = if (unit.startsWith("mi")) "mile" else "km"
                return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} min/$per"
            }
        }
        return OfflineClock.evaluate(q) ?: EverydayTools.evaluate(q)
    }

    private fun centimetres(height: String, unit: String) =
        height.toDouble() * if (unit == "m") 100 else 1

    private fun project(m: MatchResult): String? {
        val (kind, amount, frequency, percent, period, unit) = m.destructured
        if (frequency.isNotEmpty() && kind != "sip") return null
        val principal = amount.toDouble()
        val annual = percent.toDouble() / 100.0
        val months = period.toInt() * if (unit.first() == 'y') 12 else 1
        if (principal <= 0.0 || annual > 1 || months !in 1..600)
            return "Use a positive amount, 0–100% a year and 1–600 months."
        val r = annual / 12.0
        val large = "The result is too large to show accurately."
        return when (kind) {
            "emi" -> {
                val payment = if (r == 0.0) principal / months else principal * r / -expm1(-months * ln1p(r))
                val total = payment * months
                if (total > 1e13) return large
                "Estimated monthly EMI ₹${fmt(payment)} · Interest ₹${fmt(total - principal)} · Total ₹${fmt(total)} before fees"
            }
            "sip" -> {
                val invested = principal * months
                // Monthly contributions paid at the beginning of each period, annual nominal rate / 12.
                val value = if (r == 0.0) invested else principal * (1 + r) * expm1(months * ln1p(r)) / r
                if (value > 1e13) return large
                "Estimated SIP ₹${fmt(value)} · Invested ₹${fmt(invested)} · Gain ₹${fmt(value - invested)} · Start of month, returns vary"
            }
            else -> {
                val value = principal * (1 + annual).pow(months / 12.0)
                if (value > 1e13) return large
                "Annual compounding · Interest ₹${fmt(value - principal)} · Total ₹${fmt(value)}"
            }
        }
    }
}

private object EverydayTools {
    private val randomRange = Regex("""(?:(?:pick|give me)(?: a)? )?random number(?: (?:between |from )?(-?[0-9]{1,9}) (?:and|to) (-?[0-9]{1,9}))?""")
    private val alphabet = (
        "Alfa Bravo Charlie Delta Echo Foxtrot Golf Hotel India Juliett Kilo Lima Mike November Oscar " +
            "Papa Quebec Romeo Sierra Tango Uniform Victor Whiskey X-ray Yankee Zulu"
        ).split(' ')
    private val morse = ".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. --.- .-. ... - ..- ...- .-- -..- -.-- --..".split(' ')
    private val spell = Regex("""spell ([a-z ]{1,48}) (phonetically|in morse(?: code)?)""")
    private val encode = Regex("""(phonetic|morse(?: code)?)(?: for)? ([a-z ]{1,48})""")

    fun evaluate(q: String): String? {
        when (q) {
            "flip a coin", "flip coin", "toss a coin", "coin flip", "coin toss" ->
                return if (Random.nextBoolean()) "Heads" else "Tails"
            "roll a die", "roll a dice", "roll dice", "dice roll", "roll die" ->
                return "Rolled ${Random.nextInt(1, 7)}"
        }
        randomRange.matchEntire(q)?.let { m ->
            val from = m.groupValues[1].toIntOrNull() ?: 1
            val to = m.groupValues[2].toIntOrNull() ?: 100
            if (from > to) return "Put the smaller number first."
            return "Random number · ${Random.nextInt(from, to + 1)}"
        }
        val (value, mode) = spell.matchEntire(q)?.let { it.groupValues[1] to it.groupValues[2] }
            ?: encode.matchEntire(q)?.let { it.groupValues[2] to it.groupValues[1] } ?: return null
        val symbols = if ("morse" in mode) morse else alphabet
        return value.toList().joinToString(" ") { ch -> if (ch == ' ') "/" else symbols[ch - 'a'] }
    }
}
