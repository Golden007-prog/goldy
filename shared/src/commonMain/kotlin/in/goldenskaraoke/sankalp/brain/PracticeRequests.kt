package `in`.goldenskaraoke.sankalp.brain

/** Spoken practice requests refer only to built-in activities. Literal dictation never enters this route. */
internal object PracticeRequests {
    private val phrases = mapOf(
        PracticeTool.Sequence to "practise the steps",
        PracticeTool.Match to "match examples",
        PracticeTool.Repair to "spot a mistake",
        PracticeTool.Sort to "separate facts from guesses",
        PracticeTool.Complete to "fill the gaps",
        PracticeTool.Dialogue to "rehearse a conversation",
        PracticeTool.Repeat to "practise speaking",
        PracticeTool.Privacy to "check for private details",
        PracticeTool.Investigate to "find the cause",
        PracticeTool.Compare to "spot the changes"
    )
    private val tools = phrases.entries.associate { it.value to it.key }
    private val activities by lazy { EverydayScenarios.routines.associateBy { simplify(it.trigger) } }
    private fun simplify(s: String) = s.lowercase().replace("’", "").replace("'", "")
    data class Selection(val routine: EverydayScenarios.Routine, val tool: PracticeTool) {
        val command get() = "${phrases.getValue(tool)} to ${routine.trigger}"
        val route get() = "practice:${routine.ordinal}:${tool.id}"
    }

    fun companionRoute(raw: String): String? {
        if (raw.length !in 16..240) return null
        val query = simplify(raw)
        val mode = when {
            query.startsWith("prepare a draft to ") -> "draft"
            query.startsWith("talk me through how to ") -> "talk"
            else -> return null
        }
        val routine = activities[query.substringAfter(" to ")] ?: return null
        return "companion:${routine.ordinal}:$mode"
    }

    fun recognize(raw: String): Selection? {
        val split = raw.indexOf(" to ", ignoreCase = true)
        if (split !in 10..35) return null
        val tool = tools[raw.take(split).lowercase().replace("practice", "practise")] ?: return null
        val routine = activities[simplify(raw.substring(split + 4))] ?: return null
        return Selection(routine, tool)
    }

    fun fromRoute(route: String): Selection? {
        val parts = route.split(':', limit = 4)
        if (parts.size != 3 || parts[0] != "practice") return null
        val item = EverydayScenarios.routines.getOrNull(parts[1].toIntOrNull() ?: return null) ?: return null
        val tool = PracticeTool.entries.firstOrNull { it.id == parts[2] } ?: return null
        return Selection(item, tool)
    }
}
