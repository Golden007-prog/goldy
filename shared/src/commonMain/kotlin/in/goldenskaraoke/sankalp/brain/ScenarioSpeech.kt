package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios.Routine
import `in`.goldenskaraoke.sankalp.brain.EverydayScenarios.Scenario

/** Alternate ways to say an existing reminder never count as additional scenarios. */
internal object ScenarioSpeech {
    private val days = buildMap<String, Int> {
        val names = listOf(
            "monday mon somvar somvaar सोमवार সোমবার",
            "tuesday tue tues mangalvar mangalvaar मंगलवार মঙ্গলবার",
            "wednesday wed budhvar budhvaar बुधवार বুধবার",
            "thursday thu thurs guruwar guruvar गुरुवार বৃহস্পতিবার",
            "friday fri shukravar shukravaar शुक्रवार শুক্রবার",
            "saturday sat shanivar shanivaar शनिवार শনিবার",
            "sunday sun ravivar ravivaar रविवार রবিবার"
        )
        names.forEachIndexed { day, row -> row.split(' ').forEach { put(it, day) } }
    }

    private val aliases = mapOf(
        "read a chapter" to "read one chapter", "read my book" to "read one chapter",
        "read 10 pages" to "read ten pages", "go to the gym" to "do my gym session",
        "go to gym" to "do my gym session", "work out" to "do my gym session",
        "check offers" to "check an offer", "check the offer" to "check an offer",
        "learn ai" to "watch an ai lesson", "learn machine learning" to "practice machine learning",
        "start focus" to "start a focus block", "plan my tasks" to "plan my workday",
        "call mum" to "call my mother", "call mom" to "call my mother", "call maa" to "call my mother",
        "call dad" to "call my father", "call papa" to "call my father",
        "check my drafts" to "review my post queue", "write a post" to "draft a social post",
        "kitab padhna" to "read one chapter", "kitaab padhna" to "read one chapter",
        "किताब पढ़ना" to "read one chapter", "বই পড়তে" to "read one chapter",
        "gym jana" to "do my gym session", "gym jaana" to "do my gym session",
        "जिम जाना" to "do my gym session", "জিম যেতে" to "do my gym session",
        "offer dekhna" to "check an offer", "ऑफर देखना" to "check an offer", "অফার দেখতে" to "check an offer",
        "ai seekhna" to "watch an ai lesson", "एआई सीखना" to "watch an ai lesson", "এআই শিখতে" to "watch an ai lesson",
        "kaam ki list banana" to "plan my workday", "काम की सूची बनाना" to "plan my workday", "কাজের তালিকা করতে" to "plan my workday",
        "maa ko call karna" to "call my mother", "माँ को फोन करना" to "call my mother", "মাকে ফোন করতে" to "call my mother",
        "post likhna" to "draft a social post", "पोस्ट लिखना" to "draft a social post", "পোস্ট লিখতে" to "draft a social post"
    )

    private val prefix = Regex("""^(?:(?:can|could|would) you )?(?:please )?(?:remind me to |schedule |set a reminder to )""")
    private val regular = Regex("""(.+) (?:on )?(\S+) at (.+)""")
    private val dayFirst = Regex("""remind me (?:on )?(\S+) at (.+?) to (.+)""")
    private val hindi = Regex("""(?:(?:mujhe|मुझे) )?(\S+) (?:ko |को )?((?:(?:subah|shaam|सुबह|शाम) )?[0-9:]+(?: ?[ap]m)?) (?:baje|बजे) (.+) (?:yaad dilana|yaad dilao|याद दिलाना|याद दिलाओ)""")
    private val bengali = Regex("""(?:আমাকে )?(\S+) ((?:(?:সকাল|সন্ধ্যা) )?[0-9:]+) ?টায় (.+) মনে করিয়ে দাও""")
    private val time = Regex("""(?:(subah|shaam|सुबह|शाम|সকাল|সন্ধ্যা) )?([0-9]{1,2})(?::([0-9]{2}))? ?(am|pm)?""")
    private val politeEnd = Regex(""" (?:for me|please)$""")

    fun mightMatch(raw: String) = raw.contains(" at ", true) || raw.contains(" on ", true) || raw.contains("baje", true) ||
        "बजे" in raw || "টায়" in raw

    private fun clean(raw: String): String {
        val plain = WakeWordMatcher.commandPayload(raw).lowercase().replace(politeEnd, "")
        if (plain.none { it.isDigit() && it !in '0'..'9' }) return plain
        return buildString { for (c in plain) append(c.digitToIntOrNull()?.digitToChar() ?: c) }
    }

    private fun minute(raw: String): Int? {
        val (part, hour, min, suffix) = time.matchEntire(raw)?.destructured ?: return null
        if (part.isNotEmpty() && suffix.isNotEmpty()) return null
        val h = hour.toInt()
        val m = min.toIntOrNull() ?: 0
        if (m > 59 || h > 23) return null
        if (part.isEmpty() && suffix.isEmpty()) return h * 60 + m
        if (h !in 1..12) return null
        val pm = suffix == "pm" || part == "shaam" || part == "शाम" || part == "সন্ধ্যা"
        return (h % 12 + if (pm) 12 else 0) * 60 + m
    }

    private fun resolve(activity: String, weekday: String, clock: String, index: Map<String, Routine>): Scenario? {
        val routine = index[aliases[activity] ?: activity] ?: return null
        return Scenario(routine, days[weekday] ?: return null, minute(clock) ?: return null)
    }

    fun parse(raw: String, index: Map<String, Routine>): Scenario? {
        if (raw.length !in 8..220) return null
        val text = clean(raw)
        if (prefix.containsMatchIn(text)) {
            val command = text.replaceFirst(prefix, "")
            val at = command.lastIndexOf(" at ")
            val on = command.lastIndexOf(" on ")
            if (on > 0 && at > on + 4) return resolve(
                command.substring(0, on), command.substring(on + 4, at), command.substring(at + 4), index
            )
            val (activity, day, clock) = regular.matchEntire(command)?.destructured ?: return null
            return resolve(activity, day, clock, index)
        }
        val match = dayFirst.matchEntire(text) ?: hindi.matchEntire(text) ?: bengali.matchEntire(text) ?: return null
        val (day, clock, activity) = match.destructured
        return resolve(activity, day, clock, index)
    }

    /** Keep an invalid clock request from falling through to the generic 15-minute note handler. */
    fun reserved(raw: String, index: Map<String, Routine>): Boolean {
        val text = clean(raw)
        if (dayFirst.matches(text)) return true
        if (!prefix.containsMatchIn(text)) return false
        val action = text.replaceFirst(prefix, "").substringBeforeLast(" at ").substringBeforeLast(" on ")
        return action in index || action in aliases || action.substringBeforeLast(" ") in index
    }
}
