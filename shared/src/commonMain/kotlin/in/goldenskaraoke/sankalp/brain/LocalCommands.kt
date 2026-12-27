package `in`.goldenskaraoke.sankalp.brain

import kotlinx.coroutines.flow.MutableStateFlow
import `in`.goldenskaraoke.sankalp.network.GoalCompanionApi

/** Plan the entire utterance before performing even the first action. */
object LocalCommands {
    const val BLOCKED = "Paused for safety. Please handle payments and private codes yourself."
    const val UNSUPPORTED = "Nothing changed. Try these commands one at a time."
    const val NAV = "__NAV__:"
    val pendingNavigation = MutableStateFlow<String?>(null)
    private val separator = Regex("""\s+and(?:\s+then)?\s+|(?<!\d),\s*|,(?!\d)\s*""", RegexOption.IGNORE_CASE)
    private val explicitChain = Regex("""\band\s+then\b""", RegexOption.IGNORE_CASE)
    private val literal = Regex(
        """^(?:type|write|dictate|enter text|add text|likho|(?:send (?:a )?)?whatsapp|message|sms|text|take a note|make a note|save note|note|add task)\b""",
        RegexOption.IGNORE_CASE
    )
    private val compound = Regex(
        """(?:open youtube and (?:search|find|play|watch) .+|open camera what is this medicine and how to use it|(?:open )?date and time(?: settings)?|(?:(?:pick|give me)(?: a)? )?random number between -?\d+ and -?\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val password = Regex("""\b(?:password|passphrase)\b""", RegexOption.IGNORE_CASE)
    private val requestsPassword = Regex("""(?:generate|make|create)(?: a)?(?: strong)?(?: random)? (?:password|passphrase)""", RegexOption.IGNORE_CASE)
    private val politePrefix = Regex("""^(?:(?:can|could|would|will) you )?(?:please |kindly |just )?""", RegexOption.IGNORE_CASE)
    private val politeEnd = Regex(""" (?:for me|please|for me please)$""", RegexOption.IGNORE_CASE)

    sealed class Step(val message: String) {
        class Done(message: String) : Step(message)
        class Halt(message: String) : Step(message)
    }

    /** Legacy callback for pure handlers. Native bridges also supply capability and failure information. */
    fun handle(
        raw: String,
        life: (String) -> String? = LifeCommands::execute,
        perform: (BasicVoiceIntent) -> String?
    ): String? = handleChecked(raw, life) { intent -> performed(perform(intent)) }

    private fun performed(result: String?): Step =
        if (result == null || result == BLOCKED || result == UNSUPPORTED)
            Step.Halt(result ?: "Stopped. This device can't do the next step.")
        else Step.Done(result)

    /** Validate the entire macro before running any action. Null delegates a single command to the device. */
    fun handleChecked(
        raw: String,
        life: (String) -> String? = LifeCommands::execute,
        unavailable: (BasicVoiceIntent) -> String? = { null },
        cursorActive: Boolean = false,
        perform: (BasicVoiceIntent) -> Step
    ): String? {
        if (raw.length > 2048) return UNSUPPORTED
        val text = WakeWordMatcher.commandPayload(raw).replaceFirst(politePrefix, "")
        if (BasicActions90kEngine.isEmergencyStop(text) || BasicActions90kEngine.isEmergencyStop(raw)) return "__STOP__"
        if (text.isBlank()) return ""
        val standalone = text.replace(politeEnd, "")
        if (requestsPassword.matches(standalone)) return "${NAV}sheet:password|Keep your password private."
        if (password.containsMatchIn(text) || CommandSafety.blocksCommand(text)) return BLOCKED
        PriceQuestion.answer(standalone)?.let { return it }
        // A pointer request is a single platform operation, never a macro or a Life mutation.
        when (CursorControls.parse(raw, cursorActive)) {
            CursorCommand.Blocked -> return BLOCKED
            null -> Unit
            else -> return null
        }
        if (standalone.equals("open coach", true) || standalone.equals("open goal coach", true))
            return "${NAV}sheet:coach|Choose an activity."
        if (standalone.lowercase() in setOf("open my week", "show my week", "my weekly plan", "my goal plan",
                "mera plan dikhao", "मेरा प्लान दिखाओ", "আমার প্ল্যান দেখাও")) return "${NAV}sheet:week|Your week."
        when (standalone.lowercase()) {
            "show my study plan" -> return "${NAV}sheet:study_week|Your study plan."
            "app shortcuts", "open app shortcuts", "show my apps", "show app tools" -> return "${NAV}sheet:apps|App shortcuts."
            "important notifications", "read important notifications", "check notifications", "check my notifications",
            "read my important updates", "my important updates", "read important updates", "important updates",
            "read my important notifications", "read my important alerts", "read important alerts", "important alerts",
            "important updates batao", "mere important updates batao", "important alerts sunao", "koi zaroori update hai",
            "ज़रूरी अपडेट सुनाओ", "जरूरी अपडेट सुनाओ", "मेरे जरूरी अपडेट बताओ", "मेरे ज़रूरी अपडेट बताओ",
            "জরুরি আপডেট বলো", "গুরুত্বপূর্ণ আপডেট পড়ে শোনাও", "முக்கிய தகவல்களைப் படி", "ముఖ్యమైన అప్‌డేట్లు చెప్పు",
            "महत्त्वाच्या सूचना वाच", "મહત્વની સૂચનાઓ વાંચો", "ಮುಖ್ಯ ಸೂಚನೆಗಳನ್ನು ಓದು",
            "പ്രധാന അറിയിപ്പുകൾ വായിക്കൂ", "ਜ਼ਰੂਰੀ ਸੂਚਨਾਵਾਂ ਪੜ੍ਹੋ", "ଗୁରୁତ୍ୱପୂର୍ଣ୍ଣ ସୂଚନା ପଢ଼",
            "what's important", "what’s important", "what is important", "what did i miss", "anything important",
            "important notifications batao", "जरूरी सूचनाएं दिखाओ", "ज़रूरी नोटिफिकेशन बताओ",
            "গুরুত্বপূর্ণ নোটিফিকেশন দেখাও", "முக்கிய அறிவிப்புகள்", "ముఖ్యమైన నోటిఫికేషన్లు" ->
                return "${NAV}sheet:brief_say|"
            "my streaks", "show my streaks", "open streaks", "snapchat streaks", "open snapchat streaks" ->
                return "${NAV}sheet:streaks|Your streaks."
        }
        DiscoveryRoutes.route(standalone)?.let { return "${NAV}$it|Review before opening." }
        ActivityWeek.request(standalone)?.let { return "${NAV}${it.route}|Review the week before saving." }
        GoalCompanionApi.draftRoute(standalone)?.let { return "${NAV}$it|Choose what goes in your draft." }
        PracticeRequests.companionRoute(standalone)?.let { return "${NAV}$it|Review before you start." }
        PracticeRequests.recognize(standalone)?.let { return "${NAV}${it.route}|${it.tool.label}. ${it.routine.title}." }
        GoalCoach.parse(standalone)?.let { return "${NAV}coach:${it.id}|${it.routine.title}. ${it.tool.help}" }
        if (BasicActions90kEngine.isContextQuestion(text)) return null
        when (standalone.lowercase()) {
            "open goals", "my goals", "show goals", "open life", "लक्ष्य दिखाओ" -> return "${NAV}goals|"
            "open routines", "show routines", "open reminders" -> return "${NAV}sheet:routines|"
            "open voice setup", "set up my voice", "clone my voice" -> return "${NAV}voice:setup|"
            "open permissions", "setup permissions" -> return "${NAV}voice:access|"
            "open my posts", "post more online" -> return "${NAV}post|"
            "call family more", "my family" -> return "${NAV}family|"
            "read more books" -> return "${NAV}life:books|"
            "hit the gym" -> return "${NAV}life:gym|"
            "save more money" -> return "${NAV}life:money|"
            "learn a new skill" -> return "${NAV}life:skills|"
            "stop procrastinating" -> return "${NAV}life:focus|"
        }
        if (standalone.equals("open emergency card", true) || standalone.equals("open phrasebook", true)) {
            val sheet = if (standalone.endsWith("phrasebook", true)) "phrases" else "travel"
            return "${NAV}sheet:$sheet|Opened offline tools."
        }
        if (standalone.equals("gst", true) || standalone == "जीएसटी") {
            return "Add GST or find the tax already included? Try “add 18% GST to 1000” or “extract GST from 1180 at 18%”."
        }
        OfflinePlans.evaluate(standalone)?.let { return it }
        val isLiteral = literal.containsMatchIn(text) && !OfflinePlans.isReserved(text)
        if (isLiteral) return life(text)
        val parts = separator.split(text, limit = 6)
        if (parts.size == 1) {
            EverydayScenarios.execute(standalone)?.let { return it }
            if (OfflinePlans.isReserved(text)) return "Use positive whole numbers for this estimate."
            return life(text) ?: if (standalone.lowercase() in dnd)
                perform(BasicVoiceIntent.OpenSettingsPanel("dnd_on")).message else null
        }
        if (parts.any { BasicActions90kEngine.isEmergencyStop(it.trim()) }) return "__STOP__"
        if (parts.any { CommandSafety.blocksCommand(it) || CommandSafety.isSensitiveLabel(it) }) return BLOCKED
        if (compound.matches(standalone)) return null
        if (parts.size > 5 || parts.any { it.isBlank() }) return UNSUPPORTED

        val actions = mutableListOf<() -> Step>()
        for (part in parts) {
            val q = part.trim().replaceFirst(politePrefix, "")
            val plan = OfflinePlans.parse(q.replace(politeEnd, ""))
            when {
                plan != null -> actions += { Step.Done(plan.run()) }
                OfflinePlans.isReserved(q) -> return UNSUPPORTED
                LifeCommands.matches(q) -> actions += { performed(life(q)) }
                else -> {
                    val intent = if (q.replace(politeEnd, "").lowercase() in dnd)
                        BasicVoiceIntent.OpenSettingsPanel("dnd_on")
                    else BasicActions90kEngine.parseBasicIntent(q) ?: run {
                        // A conjunction or pause in a question is not a voice macro.
                        // Never delegate a partial command sequence or bypass the guards above.
                        if (actions.isEmpty() && !explicitChain.containsMatchIn(standalone) &&
                            EverydaySpeech.isQuestion(standalone)) return null
                        return UNSUPPORTED
                    }
                    val allowed = when (intent) {
                        is BasicVoiceIntent.InstantMathOrConvert, is BasicVoiceIntent.InAppControl -> true
                        is BasicVoiceIntent.AudioMediaControl -> intent.op in setOf("vibrate_mode", "ring_mode", "media_pause", "media_play")
                        is BasicVoiceIntent.SetAlarmOrTimer -> intent.isTimer && intent.durationSeconds in 1..86400
                        is BasicVoiceIntent.OpenSettingsPanel -> intent.panel == "dnd" || intent.panel == "dnd_on"
                        is BasicVoiceIntent.EmergencyStop -> return "__STOP__"
                        else -> false
                    }
                    if (!allowed) return UNSUPPORTED
                    unavailable(intent)?.let { return it }
                    actions += { perform(intent) }
                }
            }
        }
        val routes = mutableListOf<String>()
        val messages = mutableListOf<String>()
        for (action in actions) {
            val outcome = action()
            val result = outcome.message
            if (outcome is Step.Halt) {
                messages += result
                break
            }
            if (result.startsWith(NAV)) routes += result.removePrefix(NAV).substringBefore('|')
            messages += if (result.startsWith(NAV)) result.substringAfter('|') else result
        }
        return (if (routes.isEmpty()) "" else NAV + routes.joinToString(",") + "|") + messages.joinToString(" ")
    }

    private val dnd = setOf("turn on do not disturb", "enable do not disturb", "turn on dnd", "enable dnd")
}

/** Never infer a telephone number from arbitrary text, extensions or partial matches. */
object DialTargets {
    private val plain = Regex("""\+?[0-9]{6,15}""")

    fun number(raw: String): String? {
        if (raw.length !in 1..48) return null
        val clean = buildString {
            for (ch in raw) when (ch) {
                '+', '0', '1', '2', '3', '4', '5', '6', '7', '8', '9' -> append(ch)
                ' ', '(', ')', '-', '.' -> continue
                else -> append(ch.digitToIntOrNull() ?: return null)
            }
        }
        if (clean.count { it == '+' } > 1 || ('+' in clean && !clean.startsWith('+'))) return null
        return clean.takeIf { plain.matches(it) || CommandSafety.isEmergencyNumber(it) }
    }

    fun unique(numbers: Iterable<String>): String? {
        var match: String? = null
        for (raw in numbers) {
            val value = number(raw) ?: return null
            if (match != null && match != value) return null
            match = value
        }
        return match
    }
}
