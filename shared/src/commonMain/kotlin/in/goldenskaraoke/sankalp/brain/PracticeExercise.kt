package `in`.goldenskaraoke.sankalp.brain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Stable IDs for optional guided practice. Responses are data, never commands. */
internal enum class PracticeTool(val id: String, val label: String, val help: String) {
    Sequence("sequence", "Put in order", "Choose the steps in a workable order."),
    Match("match", "Find the pairs", "Connect each term to the example that fits."),
    Repair("repair", "Fix a mistake", "Spot the mistake, then choose a better action."),
    Sort("sort", "Fact or guess?", "Separate observations from assumptions and unknowns."),
    Complete("complete", "Fill the gaps", "Pick the missing words. Use each choice once."),
    Dialogue("dialogue", "Rehearse a conversation", "Choose your words and hear how the other person responds."),
    Repeat("repeat", "Say it aloud", "Practise the phrase, then check which words you heard or said."),
    Privacy("privacy", "Keep it private", "Mark the details to leave out of this fictional example."),
    Investigate("investigate", "Find the cause", "Ask two questions, then decide what happened."),
    Compare("compare", "Spot the changes", "Compare the versions and mark each changed detail.")
}

@Serializable
internal data class PracticeRow(
    val text: String,
    val options: List<String> = emptyList(),
    val detail: String = "",
    internal val answer: Int = -1,
    internal val reason: String = ""
)

@Serializable
private data class PracticePacket(
    val ok: Boolean, val routineId: Int, val locale: String, val tool: String,
    val prompt: String, val rows: List<PracticeRow>
)

internal data class PracticeFeedback(val matched: Boolean, val message: String, val notes: List<String>)

internal class PracticeExercise private constructor(
    val routineId: Int,
    val tool: PracticeTool,
    val locale: String,
    val prompt: String,
    val rows: List<PracticeRow>
) {
    fun visibleRows(answers: List<Int>): List<PracticeRow> {
        if (tool != PracticeTool.Dialogue && tool != PracticeTool.Repair) return rows
        val first = answers.firstOrNull() ?: return rows.take(1)
        if (first !in rows[0].options.indices) return rows.take(1)
        return listOf(rows[0], rows[if (tool == PracticeTool.Dialogue) first + 1 else 1])
    }

    /** Null means the user has more input to give, or the input is invalid. */
    fun check(answers: List<Int>, transcript: String = ""): PracticeFeedback? {
        if (answers.size > rows.size) return null
        fun selected() = answers.toSet().size == answers.size && answers.all { it in rows.indices }
        return when (tool) {
            PracticeTool.Sequence -> {
                if (answers.size != rows.size || !selected()) return null
                val misplaced = rows.indices.filter { i ->
                    rows[i].answer >= 0 && answers.indexOf(rows[i].answer) > answers.indexOf(i)
                }
                val notes = if (misplaced.isEmpty()) answers.map { rows[it].reason }
                    else misplaced.map { rows[it].reason }
                PracticeFeedback(misplaced.isEmpty(), if (misplaced.isEmpty()) "That order works." else "Check what needs to happen first.", notes)
            }
            PracticeTool.Privacy, PracticeTool.Compare -> {
                if (answers.isEmpty() || !selected()) return null
                val different = rows.indices.filter { (it in answers) != (rows[it].answer == 1) }
                val privacy = tool == PracticeTool.Privacy
                val notes = buildList {
                    if (privacy) add(rows.joinToString(" ") { if (it.answer == 1) "•••" else it.text })
                    for (i in rows.indices) if (i in different || (different.isEmpty() && rows[i].answer == 1)) add(rows[i].reason)
                }
                PracticeFeedback(different.isEmpty(), when {
                    privacy -> "Here’s a version with the private details hidden."
                    different.isEmpty() -> "You spotted the changes."
                    else -> "Take another look at these details."
                }, notes)
            }
            PracticeTool.Investigate -> {
                if (answers.size != 3 || answers[0] !in 0..2 || answers[1] !in 0..2 || answers[0] == answers[1] ||
                    answers[2] !in rows.last().options.indices) return null
                val extra = (0..2).first { it != answers[0] && it != answers[1] }
                val matched = answers[2] == rows.last().answer
                PracticeFeedback(matched, if (matched) "The clues support that." else "One more clue may help.",
                    listOf(rows[extra].detail, rows.last().reason))
            }
            PracticeTool.Repeat -> {
                if (answers.isNotEmpty() || !safeAttempt(transcript)) return null
                val target = words(rows.first().text)
                val heard = words(transcript)
                if (heard.isEmpty()) return null
                // Keep duplicate words and order. Feedback never repeats private microphone input.
                var cursor = 0
                val skipped = target.filter { word ->
                    val found = (cursor until heard.size).firstOrNull { heard[it] == word }
                    if (found != null) cursor = found + 1
                    found == null
                }
                val same = target == heard
                PracticeFeedback(same, when {
                    same -> "The words match."
                    skipped.isEmpty() -> "Try just the phrase as written."
                    else -> "Listen again for these words."
                }, listOfNotNull(skipped.joinToString(" · ").ifBlank { null }, rows.first().reason))
            }
            else -> {
                val shown = visibleRows(answers)
                if (answers.size != shown.size || answers.indices.any { answers[it] !in shown[it].options.indices }) return null
                if ((tool == PracticeTool.Match || tool == PracticeTool.Complete) && answers.distinct().size != answers.size) return null
                val other = shown.indices.filter { answers[it] != shown[it].answer }
                val notes = (if (other.isEmpty()) shown.indices.toList() else other).map {
                    val row = shown[it]
                    row.options[row.answer] + " — " + row.reason
                }
                PracticeFeedback(other.isEmpty(), if (other.isEmpty()) "That fits the situation." else "Consider this alternative.", notes)
            }
        }
    }

    companion object {
        val count: Int get() = EverydayScenarios.routines.size * PracticeTool.entries.size
        private val separator = Regex("""[^\p{L}\p{M}\p{Nd}]+""")
        private val unsafe = Regex("""(?:\b(?:dose|insulin|medicine|medication|treatment|diagnosis|private key|my email|prescription|credit card|hey goldy)\b|\p{Cf}|://|www\.|@|__nav__|[{}<>])""", RegexOption.IGNORE_CASE)
        private val codes = setOf("en","hi","bn","ta","te","gu","kn","ml","mr","pa","od","as","ur","ne","kok","ks","sd","sa","sat","mni","brx","mai","doi")
        private fun language(locale: String): String? {
            if (locale.length !in 2..24 || locale.any { !it.isLetterOrDigit() && it !in "-_" }) return null
            val code = locale.substringBefore('-').substringBefore('_').lowercase().let { if (it == "or") "od" else it }
            return if (code in codes) code + "-IN" else null
        }
        private fun words(s: String) = s.lowercase().split(separator).filter { it.isNotBlank() }
        private fun safe(text: String, max: Int) = text == text.trim() && text.count(Char::isDigit) < 4 &&
            !unsafe.containsMatchIn(text) && WeeklyGoals.safe(text, max)

        fun safeAttempt(text: String): Boolean = safe(text.trim(), 180)

        fun request(routineId: Int, tool: PracticeTool, locale: String): String? {
            if (routineId !in EverydayScenarios.routines.indices) return null
            val lang = language(locale) ?: return null
            return buildJsonObject {
                put("routineId", routineId)
                put("tool", tool.id)
                put("locale", lang)
            }.toString()
        }

        fun parse(raw: String, routineId: Int, tool: PracticeTool, locale: String): PracticeExercise? {
            if (raw.length !in 16..16000 || routineId !in EverydayScenarios.routines.indices) return null
            val p = runCatching { Json.decodeFromString<PracticePacket>(raw) }.getOrNull() ?: return null
            if (!p.ok || p.routineId != routineId || p.tool != tool.id || p.locale != language(locale) ||
                !safe(p.prompt, 220) || !validRows(p.rows, tool)) return null
            return PracticeExercise(routineId, tool, p.locale, p.prompt, p.rows)
        }

        private fun validRows(rows: List<PracticeRow>, tool: PracticeTool): Boolean {
            if (rows.size !in 1..4 || rows.distinctBy { it.text.lowercase() }.size != rows.size) return false
            for ((i, row) in rows.withIndex()) {
                val clue = tool == PracticeTool.Investigate && i < 3
                if (!safe(row.text, 160) || row.options.size > 3 || row.options.any { !safe(it, 105) } ||
                    row.options.distinctBy { it.lowercase() }.size != row.options.size) return false
                if (clue || tool == PracticeTool.Compare) {
                    if (!safe(row.detail, 160)) return false
                } else if (row.detail.isNotEmpty()) return false
                if (!clue || row.reason.isNotEmpty()) if (!safe(row.reason, 170)) return false
            }
            fun choices(n: Int, k: Int) = rows.size == n && rows.all { it.options.size == k && it.answer in 0 until k }
            fun shared(n: Int) = choices(n, 3) && rows.all { it.options == rows.first().options } &&
                rows.distinctBy { it.answer }.size == n
            return when (tool) {
                PracticeTool.Sequence -> {
                    if (rows.size != 3 || rows.all { it.answer == -1 } ||
                        rows.any { it.options.isNotEmpty() || it.answer !in -1..2 }) return false
                    rows.indices.all { start ->
                        var at = start
                        repeat(rows.size) { if (at != -1) at = rows[at].answer }
                        at == -1
                    }
                }
                PracticeTool.Match -> shared(3)
                PracticeTool.Repair -> choices(2, 3)
                PracticeTool.Sort -> shared(3)
                PracticeTool.Complete -> shared(2) && rows.all { it.text.split("___").size == 2 }
                PracticeTool.Dialogue -> choices(3, 2)
                PracticeTool.Repeat -> rows.size == 1 && rows[0].answer == -1 && rows[0].options.isEmpty() && words(rows[0].text).size >= 2
                PracticeTool.Privacy, PracticeTool.Compare -> rows.size == 4 &&
                    rows.all { it.options.isEmpty() && it.answer in 0..1 } &&
                    rows.any { it.answer == 1 } && rows.any { it.answer == 0 } &&
                    (tool != PracticeTool.Compare || rows.all { (it.answer == 1) == (words(it.text) != words(it.detail)) })
                PracticeTool.Investigate -> rows.size == 4 && rows.take(3).all { it.answer == -1 && it.options.isEmpty() } &&
                    rows.last().options.size == 3 && rows.last().answer in 0..2
            }
        }
    }
}
