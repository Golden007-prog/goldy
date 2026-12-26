package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.ceil

/**
 * Indexed presets for local planning. Every index round-trips through its spoken
 * command. No identifier, language, politeness or punctuation affects the result.
 * Quantities outside the indexed presets also work, within the bounds below.
 */
internal object OfflinePlans {
    data class Tool(
        val title: String,
        val verb: String,
        val units: String,
        val rateUnit: String,
        val step: Int,
        val start: Int = step,
        val answer: (Double, Double) -> String
    ) {
        fun rate(slot: Int) = start + step * slot
        fun command(quantity: Int, rate: Int) = "$verb $quantity $units $rate $rateUnit"
    }

    private fun time(seconds: Double): String {
        val total = ceil(seconds).toLong()
        val hours = total / 3600
        val minutes = total / 60 % 60
        return buildString {
            if (hours > 0) append("${hours}h ")
            if (minutes > 0) append("${minutes}m ")
            if (total % 60 > 0L || isEmpty()) append("${total % 60}s")
        }.trim()
    }

    private fun batches(n: Double, size: Double, unit: String): String =
        "${ceil(n / size).toInt()} $unit · ${fmt(n % size)} left after full groups"

    // Order matches the 32 domain IDs. SI rates are decimal unless explicitly marked.
    val tools = listOf(
        Tool("App download time", "download", "mb at", "mbps", 5) { mb, mbps ->
            "Download time ≈ ${time(mb * 8 / mbps)} at a steady speed"
        },
        Tool("Dictation time", "dictate", "words at", "wpm", 10, 60) { words, wpm ->
            "Dictation time ≈ ${time(words * 60 / wpm)}"
        },
        Tool("Tax included in a price", "extract tax from", "rupees at", "percent", 2, 1) { gross, pct ->
            val net = gross / (1 + pct / 100)
            "Before tax ₹${fmt(net)} · included tax ₹${fmt(gross - net)}"
        },
        Tool("Pixel width to print size", "print", "pixels at", "dpi", 30, 60) { px, dpi ->
            "Print width ${fmt(px / dpi * 2.54)} cm"
        },
        Tool("Home screen layout", "arrange", "apps in", "columns", 1, 2) { count, cols ->
            batches(count, cols, "rows")
        },
        Tool("Audio storage", "store audio", "minutes at", "kbps", 16, 32) { minutes, rate ->
            "Audio ≈ ${fmt(minutes * 60 * rate / 8000)} MB"
        },
        Tool("Interval timer length", "repeat", "seconds for", "rounds", 1, 2) { seconds, rounds ->
            "Timer total ${time(seconds * rounds)} without breaks"
        },
        Tool("Call budget", "budget calls", "minutes at", "paise per minute", 10) { minutes, rate ->
            "Call cost ₹${fmt(minutes * rate / 100)} before taxes"
        },
        Tool("Text message segments", "segment", "characters at", "per message", 10, 20) { count, size ->
            batches(count, size, "messages")
        },
        Tool("Data allowance", "spread", "gb over", "days", 2, 2) { gb, days ->
            "Daily allowance ${fmt(gb * 1000 / days)} MB"
        },
        Tool("Notes per notebook", "file", "notes at", "per notebook", 5) { notes, size ->
            batches(notes, size, "notebooks")
        },
        Tool("Screen density", "scale", "dp at", "percent", 10, 50) { dp, pct ->
            "Scaled size ${fmt(dp * pct / 100)} dp"
        },
        Tool("Voice sample size", "record mono", "seconds at", "khz", 4, 8) { sec, khz ->
            "16-bit mono audio ${fmt(sec * khz * 2)} kB before headers"
        },
        Tool("Security check schedule", "review access every", "days for", "weeks", 4) { interval, weeks ->
            val days = weeks * 7
            val checks = (days / interval).toInt()
            if (checks == 0) "No check within ${fmt(days)} days · first check in ${fmt(interval)} days"
            else "$checks checks after today · ${fmt(days % interval)} days from the last check to the end"
        },
        Tool("Reading schedule", "finish", "pages at", "pages per day", 5) { pages, daily ->
            val days = ceil(pages / daily).toInt()
            val last = pages - (days - 1) * daily
            val unit = if (days == 1) "day" else "days"
            "$days $unit · ${fmt(last)} pages on the final day"
        },
        Tool("Photo storage", "store", "photos at", "mb each", 1) { photos, mb ->
            "Photos ${fmt(photos * mb)} MB"
        },
        Tool("Enlarge label text", "magnify", "mm by", "percent", 25) { mm, pct ->
            "Enlarged label ${fmt(mm * (1 + pct / 100))} mm"
        },
        Tool("Unit price comparison", "compare", "rupees for", "grams", 50) { cost, grams ->
            "₹${fmt(cost * 100 / grams)} per 100 g"
        },
        Tool("Workout rest time", "rest", "seconds between", "sets", 1, 2) { seconds, sets ->
            "Total rest ${time(seconds * (sets - 1))}"
        },
        Tool("Water bottle refills", "fill", "ml with", "ml bottles", 100) { total, size ->
            "${(total / size).toInt()} full bottles + ${fmt(total % size)} ml"
        },
        Tool("Focus blocks", "focus", "minutes in", "minute blocks", 5) { minutes, block ->
            "${(minutes / block).toInt()} full blocks + ${fmt(minutes % block)} min"
        },
        Tool("Exam pacing", "pace", "questions in", "minutes", 15) { count, minutes ->
            "${fmt(minutes * 60 / count)} seconds per question"
        },
        Tool("Lesson playback time", "watch", "minutes at", "percent speed", 10, 50) { minutes, speed ->
            "Playback ${time(minutes * 6000 / speed)}"
        },
        Tool("Family event budget", "host", "guests at", "rupees each", 100) { people, amount ->
            "Event budget ₹${fmt(people * amount)}"
        },
        Tool("Publishing schedule", "schedule", "posts at", "per week", 1) { posts, perWeek ->
            "${(posts / perWeek).toInt()} full weeks + ${fmt(posts % perWeek)} posts"
        },
        Tool("Commute pass break-even", "compare pass", "rupees against", "rupees per ride", 5) { price, fare ->
            val first = (price / fare).toInt() + 1
            val rides = if (first == 1) "ride" else "rides"
            "Pass first costs less at $first $rides · saves ₹${fmt(first * fare - price)} then"
        },
        Tool("Fuel needed", "drive", "km at", "km per litre", 2, 6) { km, efficiency ->
            "Fuel estimate ${fmt(km / efficiency)} litres"
        },
        Tool("Read-aloud speed", "narrate", "words in", "minutes", 1) { words, minutes ->
            "Reading speed ${fmt(words / minutes)} words per minute"
        },
        Tool("Switch scanning time", "scan", "targets at", "ms each", 100, 300) { targets, ms ->
            "One scan cycle ${fmt(targets * ms / 1000)} seconds"
        },
        Tool("Recipe portions", "portion", "grams for", "people", 1, 2) { grams, people ->
            "${fmt(grams / people)} g per person"
        },
        Tool("Break planning", "pause every", "minutes over", "hours", 1) { interval, hours ->
            "${ceil(hours * 60 / interval).toInt() - 1} breaks before the end"
        },
        Tool("Backup power estimate", "power", "wh at", "watts", 5) { wh, watts ->
            "Ideal runtime ${time(wh * 3600 / watts)} before losses"
        }
    )

    private val byVerb = tools.associateBy { it.verb }
    // Do not turn invalid estimates into text-field writes or calendar entries.
    private val reserved = Regex("""^(?:dictate \S+ words at |schedule \S+ posts at )""", RegexOption.IGNORE_CASE)
    fun isReserved(command: String) = reserved.containsMatchIn(command)
    private val pattern = Regex("""([a-z ]+) ([1-9][0-9]{0,5}) ([a-z ]+) ([1-9][0-9]{0,4}) ([a-z ]+)""")
    data class Request(val tool: Tool, val quantity: Int, val rate: Int) {
        fun run() = tool.answer(quantity.toDouble(), rate.toDouble())
        fun index(): Int? {
            val delta = rate - tool.start
            if (quantity !in 1..1024 || delta < 0 || delta % tool.step != 0 || delta / tool.step >= 16) return null
            return (tools.indexOf(tool) * 16 + delta / tool.step) * 1024 + quantity - 1
        }
    }

    private val includedTax = Regex("""extract (?:gst|tax|जीएसटी) from ₹?([1-9][0-9]{0,5})(?: rupees)? at ([1-9][0-9]{0,2}) *(?:percent|%)""")
    private val includedRate = Regex("""extract ([1-9][0-9]{0,2}) *(?:percent|%) gst included in ₹?([1-9][0-9]{0,5})(?: rupees)?""")
    private val includedHindi = Regex("""([1-9][0-9]{0,5}) रुपये में शामिल ([1-9][0-9]{0,2}) प्रतिशत जीएसटी निकालो""")

    fun parse(command: String): Request? {
        if (command.length !in 8..160 || command.none { it.isDigit() }) return null
        val cleaned = command.trim().lowercase().trimEnd('.', '!', '?', '।', '॥')
        val digits = if (cleaned.any { it.isDigit() && it !in '0'..'9' }) buildString {
            for (c in cleaned) append(c.digitToIntOrNull()?.digitToChar() ?: c)
        } else cleaned
        val numeric = IndianNumbers.ungroup(digits) ?: return null
        if ("gst" in numeric || "जीएसटी" in numeric || "%" in numeric) {
            val tax = byVerb.getValue("extract tax from")
            (includedTax.matchEntire(numeric) ?: includedHindi.matchEntire(numeric))?.let {
                return Request(tax, it.groupValues[1].toInt(), it.groupValues[2].toInt())
            }
            includedRate.matchEntire(numeric)?.let {
                return Request(tax, it.groupValues[2].toInt(), it.groupValues[1].toInt())
            }
        }
        val (verb, quantity, units, rate, rateUnit) = pattern.matchEntire(numeric)?.destructured ?: return null
        val tool = byVerb[verb] ?: return null
        if (units != tool.units || rateUnit != tool.rateUnit) return null
        return Request(tool, quantity.toInt(), rate.toInt())
    }

    fun evaluate(command: String): String? = parse(command)?.run()
}
