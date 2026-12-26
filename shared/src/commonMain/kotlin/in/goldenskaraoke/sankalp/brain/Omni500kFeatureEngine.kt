package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Local planning presets and searchable phone shortcuts. A preset changes both a
 * concrete quantity and rate. Legacy shortcuts are never counted as presets.
 */
data class OmniDomainMeta(
    val id: Int,
    val title: String,
    val category: String,
    val executionTier: String, // "local_instant" | "cloud_voice" | "cloud_vision" | "guard_safe"
    val baseRoute: String
)

data class OmniClusterMeta(
    val clusterId: Int,
    val domainId: Int,
    val name: String,
    val primaryVerb: String,
    val targetSample: String,
    val defaultAction: String
)

data class OmniFeatureSpec(
    val id: String, // OMNI-000001 .. OMNI-524288
    val domainId: Int,
    val domainTitle: String,
    val category: String,
    val clusterName: String,
    val title: String,
    val sampleTrigger: String,
    val instantCommand: String,
    val executionTier: String,
    val targetRoute: String
)

object Omni500kFeatureEngine {

    const val TOTAL_DOMAINS = 32
    const val CLUSTERS_PER_DOMAIN = 16
    const val TOTAL_CLUSTERS = TOTAL_DOMAINS * CLUSTERS_PER_DOMAIN // 512
    const val PERMUTATIONS_PER_CLUSTER = 1024
    const val TOTAL_OMNI_FEATURES = TOTAL_CLUSTERS * PERMUTATIONS_PER_CLUSTER // 524,288

    val DOMAIN_CATEGORIES = listOf(
        "All",
        "Instant OS",
        "Math & Convert",
        "Life & Health",
        "Calls & Voice",
        "Vision & Read",
        "Accessibility"
    )

    val DOMAINS: List<OmniDomainMeta> = listOf(
        OmniDomainMeta(1, "App Launching & Deep Links (240+ Apps)", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(2, "Voice Typing, Dictation & Field Editing", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(3, "Instant Math, GST, Discounts & Bill Splits", "Math & Convert", "local_instant", "goldy"),
        OmniDomainMeta(4, "Unit, Currency, Timezone & Size Conversions", "Math & Convert", "local_instant", "goldy"),
        OmniDomainMeta(5, "System Navigation, Multi-Window & Gestures", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(6, "Audio, Media, OTT, Podcasts & Ringer Modes", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(7, "Alarms, Timers, Stopwatches & World Clock", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(8, "Contacts, Speakerphone Dialing & Quick Call", "Calls & Voice", "local_instant", "family"),
        OmniDomainMeta(9, "WhatsApp, SMS & Multilingual Quick Replies", "Calls & Voice", "local_instant", "family"),
        OmniDomainMeta(10, "Quick Settings, Connectivity & Device Diagnostics", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(11, "Clipboard, Quick Notes & Voice Scratchpad", "Instant OS", "local_instant", "voice"),
        OmniDomainMeta(12, "In-App Voice Control, Theme & Tab Switching", "Instant OS", "local_instant", "goldy"),
        OmniDomainMeta(13, "Cloned-Voice SIM & WhatsApp Call Autopilot", "Calls & Voice", "cloud_voice", "voice"),
        OmniDomainMeta(14, "OTP, UPI, Checkout & Scam Firewall", "Accessibility", "guard_safe", "overlay"),
        OmniDomainMeta(15, "Kindle, PDF, Textbook & Web Sentence Explainer", "Vision & Read", "cloud_voice", "life:books"),
        OmniDomainMeta(16, "Auto-Snap CameraX Product, Label & How-To Vision", "Vision & Read", "cloud_vision", "camera"),
        OmniDomainMeta(17, "Medicine Strip, Prescription & Health Label Reader", "Vision & Read", "cloud_vision", "camera"),
        OmniDomainMeta(18, "Smart Shopping, Fake-Discount & Offline Market Check", "Life & Health", "cloud_voice", "life:money"),
        OmniDomainMeta(19, "Forgiving Adaptive Gym & Event Schedule Shifter", "Life & Health", "cloud_voice", "life:gym"),
        OmniDomainMeta(20, "Hydration, Breathing, Sleep & Recovery Micro-Coach", "Life & Health", "local_instant", "life:focus"),
        OmniDomainMeta(21, "Deep Focus Blocks, Screen-Time Shield & Task Triage", "Life & Health", "local_instant", "life:focus"),
        OmniDomainMeta(22, "Role-Model Next-Step Career & Exam Coaching", "Life & Health", "cloud_voice", "life:focus"),
        OmniDomainMeta(23, "Free Skill Courses, Study Reminders & Flashcards", "Life & Health", "local_instant", "life:skills"),
        OmniDomainMeta(24, "Family Circle Check-Ins & Vernacular Audio Postcards", "Calls & Voice", "cloud_voice", "family"),
        OmniDomainMeta(25, "Social Creator Buffer Queue (LinkedIn, X, IG, Shorts)", "Life & Health", "cloud_voice", "post"),
        OmniDomainMeta(26, "Indian Rail, Metro, Bus, Cab & Commute Helper", "Life & Health", "local_instant", "voice"),
        OmniDomainMeta(27, "Travel, Weather, Local Places & Turn-by-Turn Maps", "Life & Health", "local_instant", "voice"),
        OmniDomainMeta(28, "Blind & Low-Vision Zero-Touch Screen/Object Reader", "Accessibility", "cloud_vision", "camera"),
        OmniDomainMeta(29, "Motor, Tremor & One-Handed Effortless Control", "Accessibility", "local_instant", "voice"),
        OmniDomainMeta(30, "Hands-Busy Kitchen, Wet-Hands, Gym & Driving Mode", "Accessibility", "local_instant", "overlay"),
        OmniDomainMeta(31, "Elder Care, Calm Pacing & Simple Vernacular Guide", "Accessibility", "cloud_voice", "family"),
        OmniDomainMeta(32, "Emergency SOS 112 Safety Prep & Family Check-In", "Accessibility", "guard_safe", "family")
    )

    private val DOMAIN_SEEDS: Map<Int, List<Pair<String, String>>> = mapOf(
        1 to listOf("Open YouTube" to "open YouTube for me", "Open WhatsApp" to "open WhatsApp", "Open Spotify" to "open Spotify", "Open Maps" to "open Google Maps"),
        2 to listOf("Type Hello" to "type for me Hello from Goldy!", "Start Dictation" to "type for me", "Press Enter" to "press enter", "Paste Clipboard" to "paste"),
        3 to listOf("Add 18% GST" to "add 18% gst to 2500", "Included GST" to "extract GST from 1180 at 18%",
            "Monthly EMI" to "emi for 500000 at 9% for 5 years", "SIP estimate" to "sip 5000 per month at 12% for 10 years", "25% Discount" to "25% off on 3999", "Bill Split" to "split 2400 among 4", "Quick Percent" to "what is 18% of 4500"),
        4 to listOf("Miles to KM" to "convert 10 miles to km", "KG to Pounds" to "convert 72 kg to lbs", "Temp C to F" to "convert 37 c to f", "USD to INR" to "convert 25 usd to inr"),
        5 to listOf("Go Home" to "go home", "Go Back" to "go back", "Scroll Down" to "scroll down", "Notifications" to "open notifications"),
        6 to listOf("Volume 70%" to "set volume to 70 percent", "Vibrate Mode" to "vibrate mode", "Ring Mode" to "ring mode", "Pause Music" to "pause music"),
        7 to listOf("London time" to "what time in London", "Alarm 6:30 AM" to "set alarm for 6:30 am", "Timer 5 Min" to "set timer for 5 minutes", "Show Alarms" to "show alarms", "Timer 20 Min" to "set timer for 20 minutes"),
        8 to listOf("Call Maa" to "call Maa on speaker", "Call Papa" to "call Papa", "Open Dialer" to "open Phone", "Open Contacts" to "open Contacts"),
        9 to listOf("WhatsApp Note" to "whatsapp Rahul saying reaching in 10 mins", "Open WhatsApp" to "open WhatsApp", "Open SMS" to "open Messages", "Send Safe Msg" to "whatsapp Maa saying reached safely"),
        10 to listOf("Battery %" to "what is my battery percentage", "Free Storage" to "how much storage is left", "RAM Status" to "memory status", "Wi-Fi Panel" to "open wifi settings"),
        11 to listOf("Read Clipboard" to "read clipboard", "Clear Clipboard" to "clear clipboard", "Quick Note" to "take a note drink water", "Current Time" to "what time is it"),
        12 to listOf("White Mode" to "switch to white mode", "Black Mode" to "switch to black mode", "Open Voice Hub" to "open voice studio", "Open Language" to "change language"),
        13 to listOf("Open Voice Clone" to "open voice studio", "Give Me 1 Min" to "open voice studio", "Busy Assistant" to "open voice studio", "Call Settings" to "open voice studio"),
        14 to listOf("Guard Pay Tap" to "tap pay now", "Block OTP Read" to "read clipboard", "Open Safety" to "open overlay settings", "Emergency Stop" to "goldy stop"),
        15 to listOf("Explain Sentence" to "I can't understand this sentence", "Open Books" to "open books", "Read Screen" to "read screen", "Open Kindle" to "open Kindle"),
        16 to listOf("Scan Product" to "open camera what is this product", "Scan QR / Lens" to "open qr scanner", "Flashlight On" to "flashlight on", "Flashlight Off" to "flashlight off"),
        17 to listOf("Scan Medicine" to "open camera what is this medicine and how to use it", "Expiry Check" to "open camera check expiry date", "Label Reader" to "open camera read instructions", "Health Apps" to "open Tata 1mg"),
        18 to listOf("Save Money Hub" to "open money saver", "Amazon Search" to "search earbuds on amazon", "Flipkart Search" to "search shoes on flipkart", "Check Discount" to "20% off on 2999"),
        19 to listOf("Water today" to "how much water today", "Workout pace" to "pace for 5 km in 28 minutes", "Adaptive Gym" to "open gym", "20m Workout" to "open gym", "Shift Missed Day" to "open gym", "Event Timer" to "open gym"),
        20 to listOf("Box Breathing" to "open focus", "Hydration Check" to "open gym", "Sleep Alarm" to "set alarm for 11:00 pm", "Wake Alarm" to "set alarm for 7:00 am"),
        21 to listOf("My tasks" to "list my tasks", "Focus Timer" to "open focus", "25m Sprint" to "set timer for 25 minutes", "Task List" to "open focus", "Do Not Disturb" to "open dnd settings"),
        22 to listOf("Career Next Step" to "open focus", "AI Study Link" to "open skills", "Goal Check" to "open focus", "Remind Practice" to "remind me to practice in 30 minutes"),
        23 to listOf("Skill Lessons" to "open skills", "Open Coursera" to "open Coursera", "Open Udemy" to "open Udemy", "Open Duolingo" to "open Duolingo"),
        24 to listOf("Family Circle" to "open family", "Call Family" to "open family", "Morning Wish" to "open family", "Festival Card" to "open family"),
        25 to listOf("Post Queue" to "open post queue", "Open LinkedIn" to "open LinkedIn", "Open X" to "open X", "Open YouTube" to "open YouTube"),
        26 to listOf("Train Status" to "open Where is My Train", "IRCTC Rail" to "open IRCTC", "Book Cab Uber" to "open Uber", "Namma Yatri" to "open Namma Yatri"),
        27 to listOf("Nearest Metro" to "navigate to nearest metro station", "Open Maps" to "open Google Maps", "Weather Check" to "open Weather", "Nearby Pharmacy" to "find pharmacy near me"),
        28 to listOf("Read Page Aloud" to "read screen", "Identify Object" to "open camera what is this", "Battery Readout" to "battery percentage", "Date Readout" to "what is the date"),
        29 to listOf("Large White UI" to "switch to white mode", "Go Home Easy" to "go home", "Scroll Gently" to "scroll down", "Open Recents" to "recents"),
        30 to listOf("Kitchen Timer" to "set timer for 10 minutes", "Torch Light" to "turn on flashlight", "Speaker Call" to "call Maa on speaker", "Pause Audio" to "pause music"),
        31 to listOf("Simple Time" to "what time is it", "Language Sheet" to "change language", "Family Shortcut" to "open family", "Calm Breathing" to "open focus"),
        32 to listOf("Emergency card" to "open emergency card", "Travel phrasebook" to "open phrasebook", "Dial 112 Prep" to "call 112", "Ambulance 108" to "call 108", "Police 100" to "call 100", "Safe Message" to "whatsapp Maa saying please call me back")
    )

    val ALL_CLUSTERS: List<OmniClusterMeta> = List(TOTAL_CLUSTERS) { i ->
        val tool = OfflinePlans.tools[i / CLUSTERS_PER_DOMAIN]
        val rate = tool.rate(i % CLUSTERS_PER_DOMAIN)
        val sample = tool.command(1, rate)
        OmniClusterMeta(i + 1, i / CLUSTERS_PER_DOMAIN + 1, "${tool.title} · $rate ${tool.rateUnit}",
            tool.verb, sample, sample)
    }

    fun totalFeatureCount(): Int = TOTAL_OMNI_FEATURES

    fun verifyZeroOverlaps(): Boolean {
        if (DOMAINS.map { it.id } != (1..TOTAL_DOMAINS).toList()) return false
        if (OfflinePlans.tools.map { it.verb }.distinct().size != TOTAL_DOMAINS) return false
        if (ALL_CLUSTERS.map { it.name }.distinct().size != TOTAL_CLUSTERS) return false
        // In each cluster the only varying token is the canonical decimal quantity.
        return ALL_CLUSTERS.withIndex().all { (i, c) ->
            OfflinePlans.parse(c.defaultAction)?.index() == i * PERMUTATIONS_PER_CLUSTER
        }
    }

    fun featureAt(zeroBasedIndex: Int): OmniFeatureSpec {
        val index = zeroBasedIndex.mod(TOTAL_OMNI_FEATURES)
        val cluster = ALL_CLUSTERS[index / PERMUTATIONS_PER_CLUSTER]
        val domain = DOMAINS[cluster.domainId - 1]
        val tool = OfflinePlans.tools[domain.id - 1]
        val command = tool.command(index % PERMUTATIONS_PER_CLUSTER + 1, tool.rate((cluster.clusterId - 1) % CLUSTERS_PER_DOMAIN))
        return OmniFeatureSpec("OMNI-" + (index + 1).toString().padStart(6, '0'), domain.id,
            domain.title, domain.category, cluster.name, tool.title, command, command, "local_instant", "goldy")
    }

    // Keep everyday shortcuts visible without counting repeated aliases as distinct work.
    private val shortcuts = DOMAINS.flatMap { d ->
        DOMAIN_SEEDS.getValue(d.id).mapIndexed { i, (title, command) ->
            OmniFeatureSpec("SHORTCUT-${d.id}-$i", d.id, d.title, d.category, title, title, command, command,
                d.executionTier, d.baseRoute)
        }
    }.filterNot { shortcut ->
        val command = shortcut.instantCommand.lowercase()
        command.startsWith("whatsapp ") || command.startsWith("call ") ||
            command.startsWith("type for me") || command == "clear clipboard" ||
            command in setOf("paste", "press enter", "tap pay now")
    }.distinctBy { it.instantCommand.lowercase() }

    private class Entry(val spec: OmniFeatureSpec) {
        val title = spec.title.lowercase()
        val command = spec.instantCommand.lowercase()
        val domain = spec.domainTitle.lowercase()
    }
    private val searchIndex by lazy {
        (shortcuts + OfflinePlans.tools.indices.map {
            featureAt(it * CLUSTERS_PER_DOMAIN * PERMUTATIONS_PER_CLUSTER + 99)
        }).map(::Entry)
    }

    fun searchFeatures(query: String, domainCategory: String = "All", limit: Int = 24): List<OmniFeatureSpec> {
        if (limit <= 0 || query.length > 256) return emptyList()
        val q = query.trim().lowercase()
        val all = domainCategory.isBlank() || domainCategory.equals("all", true)
        fun accepts(f: OmniFeatureSpec) = all || f.category.equals(domainCategory, true)
        if (q.startsWith("omni-")) {
            val id = q.drop(5).toIntOrNull()?.takeIf { it in 1..TOTAL_OMNI_FEATURES } ?: return emptyList()
            return listOfNotNull(featureAt(id - 1).takeIf(::accepts))
        }
        OfflinePlans.parse(q)?.let { request ->
            val indexed = request.index()
            if (indexed != null) return listOfNotNull(featureAt(indexed).takeIf(::accepts))
            val tool = request.tool
            val domain = DOMAINS[OfflinePlans.tools.indexOf(tool)]
            val command = tool.command(request.quantity, request.rate)
            val custom = OmniFeatureSpec("CUSTOM-${domain.id}-${request.quantity}-${request.rate}", domain.id,
                domain.title, domain.category, tool.title, tool.title, command, command, "local_instant", "goldy")
            return listOfNotNull(custom.takeIf(::accepts))
        }
        if (q.isEmpty()) return searchIndex.filter { accepts(it.spec) }.distinctBy { it.spec.domainId }.take(limit).map { it.spec }
        val matches = mutableListOf<Pair<Int, OmniFeatureSpec>>()
        for (e in searchIndex) {
            if (!accepts(e.spec)) continue
            val score = when {
                q.startsWith("in ") && e.command == "change language" -> 5
                e.command == q -> 5
                e.title.startsWith(q) -> 4
                q in e.command || q in e.title -> 3
                q in e.domain -> 1
                else -> continue
            }
            matches.add(score to e.spec)
        }
        val ranked = if (matches.any { it.first > 1 }) matches.filter { it.first > 1 } else matches
        return ranked.sortedByDescending { it.first }.take(limit).map { it.second }
    }
}

/**
 * Pure-Kotlin (<1ms) instant math, GST, discount, bill split, unit, temperature & reference currency evaluator.
 */
object InstantMathConverter {

    private val whitespace = Regex("""\s+""")
    private val rupees = Regex("""(?:₹|\brs\.?\b\.?)\s*""")
    private val prefix = Regex("""^(?:what is |calculate |compute )""")
    private const val DECIMAL = """[0-9]{1,14}(?:\.[0-9]{1,9})?"""
    private val amountOnly = Regex("""($DECIMAL)(?: rupees?| inr)?""")
    private val gst = Regex("""(?:add )?($DECIMAL) *(?:%|percent) *gst (?:to|on|for) ($DECIMAL)(?: rupees?| inr)?""")
    private val discount = Regex("""($DECIMAL) *(?:%|percent) off(?: on| of| from)? ($DECIMAL)(?: rupees?| inr)?""")
    private val percentage = Regex("""($DECIMAL) *(?:%|percent) of ($DECIMAL)(?: rupees?| inr)?""")
    private val arithmetic = Regex("""(-?$DECIMAL) *(\+|plus|-|minus|\*|x|times|multiplied by|/|divided by) *(-?$DECIMAL)""")

    fun evaluate(rawQuery: String): String? {
        if (rawQuery.length > 256 || rawQuery.isBlank()) return null
        val simple = rawQuery.lowercase().trim().trimEnd('?', '!', '.')
            .replace(whitespace, " ").replace(prefix, "").replace(rupees, "")
        val digits = if (simple.any { it.isDigit() && it !in '0'..'9' }) buildString {
            for (ch in simple) append(ch.digitToIntOrNull()?.digitToChar() ?: ch)
        } else simple
        val ungrouped = IndianNumbers.ungroup(digits) ?: return null
        val q = IndianNumbers.expand(ungrouped)
        if (q != ungrouped) amountOnly.matchEntire(q)?.let { return "$ungrouped = ${it.groupValues[1]}" }
        AdvancedTools.evaluate(q)?.let { return it }
        if (q.none { it in '0'..'9' }) return null

        // Parse complete requests so a trailing clause or a malformed tip is never silently dropped.
        gst.matchEntire(q)?.let { m ->
            val rate = m.groupValues[1].toDouble()
            val base = m.groupValues[2].toDouble()
            val tax = base * rate / 100.0
            return "${fmt(base)} + ${fmt(rate)}% GST (${fmt(tax)}) = ₹${fmt(base + tax)}"
        }
        discount.matchEntire(q)?.let { m ->
            val pct = m.groupValues[1].toDouble()
            if (pct > 100) return "Use a discount from 0 to 100%."
            val base = m.groupValues[2].toDouble()
            val save = base * pct / 100.0
            return "${fmt(pct)}% off ${fmt(base)} saves ₹${fmt(save)} → Final: ₹${fmt(base - save)}"
        }
        percentage.matchEntire(q)?.let { m ->
            val pct = m.groupValues[1].toDouble()
            val base = m.groupValues[2].toDouble()
            return "${fmt(pct)}% of ${fmt(base)} is ${fmt(base * pct / 100.0)}"
        }
        UnitConversions.evaluate(q)?.let { return it }
        val (left, op, right) = arithmetic.matchEntire(q)?.destructured ?: return null
        val a = left.toDouble()
        val b = right.toDouble()
        val (res, sym) = when (op) {
            "+", "plus" -> (a + b) to "+"
            "-", "minus" -> (a - b) to "-"
            "*", "x", "times", "multiplied by" -> (a * b) to "×"
            "/", "divided by" -> {
                if (b == 0.0) return "Cannot divide by zero."
                (a / b) to "÷"
            }
            else -> return null
        }
        return "${fmt(a)} $sym ${fmt(b)} = ${fmt(res)}"
    }
}

/** Keep useful precision for tiny conversions and avoid saturating Long for large products. */
internal fun fmt(v: Double): String {
    if (abs(v) >= 1e14) return v.toString()
    val places = if (abs(v) < 0.01) 6 else 2
    val scale = if (places == 6) 1_000_000L else 100L
    val n = (abs(v) * scale).roundToLong()
    if (n == 0L) return if (v == 0.0) "0" else v.toString()
    val sign = if (v < 0.0) "-" else ""
    val fraction = (n % scale).toString().padStart(places, '0').trimEnd('0')
    return "$sign${n / scale}" + if (fraction.isEmpty()) "" else ".$fraction"
}
