package `in`.goldenskaraoke.sankalp.brain

/**
 * Offline examples only. No account store, clipboard, device interface, network or general
 * command router. Inputs select fixed operations, never a recipient, website or arbitrary text.
 */
object PracticeWorkshop {
    enum class Topic(val title: String, val steps: List<String>) {
        Message("Message", listOf("Find the attachment button", "Write a sample reply", "Make it warmer", "Leave it as a draft")),
        Shopping("Compare prices", listOf("Show delivery fees", "Compare delivered prices", "Draft a reminder")),
        Travel("Travel", listOf("Show another route", "Compare routes", "Draft a trip note")),
        Work("Work", listOf("Sort by attendance", "Make a bar chart", "Keep the title and shorten the rest")),
        Reading("Reading", listOf("Select the sentence", "Explain the sentence", "Draft a study note")),
        Gestures("Gestures", listOf("Show where to swipe", "Preview a drag", "Show how to zoom")),
        LargeText("Larger letters", listOf("Find Font size", "Make the sample larger", "Compare the sizes"))
    }

    enum class Language { English, Hindi, Bengali }

    data class Preferences(
        val language: Language = Language.English,
        val preferQuick: Boolean = false,
        val largeType: Boolean = false
    )

    data class Offer(val name: String, val price: Int, val delivery: Int, val minutes: Int) {
        init { require(price in 0..99_999 && delivery in 0..99_999 && minutes in 1..1_440) }
        val total get() = price + delivery
    }

    /** If both cost and time are tied, leave the choice with the learner. */
    fun compare(a: Offer, b: Offer, quick: Boolean): String {
        val cost = kotlin.math.abs(a.total - b.total)
        val time = kotlin.math.abs(a.minutes - b.minutes)
        if (cost == 0 && time == 0) return "Same cost and time. Choose either."
        val chooseTime = time > 0 && (quick || cost == 0)
        val first = if (chooseTime) a.minutes < b.minutes else a.total < b.total
        val winner = if (first) a else b
        val other = if (first) b else a
        val trade = when {
            cost == 0 -> "at the same cost"
            time == 0 -> "in the same time"
            chooseTime -> if (winner.total > other.total) "but costs ₹$cost more" else "and saves ₹$cost"
            else -> if (winner.minutes > other.minutes) "but takes $time minutes longer" else "and saves $time minutes"
        }
        return if (chooseTime) "${winner.name} saves $time minutes $trade."
            else "${winner.name} saves ₹$cost $trade."
    }

    data class Draft(
        val value: String = "",
        val preview: String? = null,
        val previous: String? = null,
        val redo: String? = null
    ) {
        fun proposed(next: String) = copy(preview = next)
        fun applyPreview() = preview?.let { Draft(it, previous = value) } ?: this
        fun undo() = if (preview != null || previous == null) this else Draft(previous, redo = value)
        fun redo() = if (preview != null || redo == null) this else Draft(redo, previous = value)
    }

    data class State(
        val topic: Topic = Topic.Message,
        val step: Int = 0,
        val prefs: Preferences = Preferences(),
        val draft: Draft = Draft(),
        val seven: Boolean = false
    ) {
        val complete get() = step == topic.steps.size
        val next get() = topic.steps.getOrNull(step)
        val offers get() = if (topic == Topic.Travel)
            Offer("Lake road", 95, 0, 38) to Offer("Express bus", 120, 0, 23)
            else Offer("Market", 230, 55, 25) to Offer("Bookshop", 265, 0, 45)
        val comparison get() = compare(offers.first, offers.second, prefs.preferQuick)
        val sentence get() = "Plants turn light energy into chemical energy."
        val explanation get() = when (prefs.language) {
            Language.English -> "Leaves use sunlight to make sugar from water and carbon dioxide."
            Language.Bengali -> "পাতা সূর্যের আলো ব্যবহার করে জল ও কার্বন ডাইঅক্সাইড থেকে শর্করা তৈরি করে।"
            Language.Hindi -> "पत्तियाँ धूप की मदद से पानी और कार्बन डाइऑक्साइड से शर्करा बनाती हैं।"
        }
        val attendance get() = listOf("Monday" to 14, "Tuesday" to 23, "Wednesday" to 18).let { rows ->
            if (step > 0) rows.sortedByDescending { it.second } else rows
        }

        val hint get() = when (topic) {
            Topic.Message -> when (step) {
                0 -> "In a chat, look beside the message box."
                1 -> "A paperclip opens attachments. Choose files and recipients yourself."
                2 -> "Preview a friendlier version before changing anything."
                else -> "Review the time. The sample has no recipient or Send button."
            }
            Topic.Shopping, Topic.Travel -> when (step) {
                0 -> "Compare the two samples before choosing."
                1 -> "Try a different priority to see what changes."
                else -> comparison
            }
            Topic.Work -> when (step) {
                0 -> "Sort a column to see the highest value first."
                1 -> "The busiest day was ${attendance.first().first}."
                else -> "Longer bars mean more people. The title stays the same."
            }
            Topic.Reading -> when (step) {
                0 -> "Choose a sentence before asking for help."
                1 -> "The underline marks what to explain."
                else -> explanation
            }
            Topic.Gestures -> when (step) {
                0 -> "Watch the path first. Your phone stays under your control."
                1 -> "Swipe up inside the list to see the next rows."
                2 -> "Hold the first item, move to the second position, then release."
                else -> "Place two fingers together and spread them apart to zoom in."
            }
            Topic.LargeText -> when (step) {
                0 -> "Open Settings yourself and look under Display."
                1 -> "Find Font size. The name can vary by phone."
                else -> "Move the slider right to enlarge letters. Only this example changed."
            }
        }

        fun switch(topic: Topic) = State(topic, prefs = prefs)
        fun preferences(value: Preferences): State {
            if (prefs == value) return this
            // Never let an old preview describe a new language or ranking.
            val affected = when (topic) {
                Topic.Reading -> value.language != prefs.language
                Topic.Travel, Topic.Shopping -> value.preferQuick != prefs.preferQuick
                else -> false
            }
            return if (affected && step >= 2) copy(step = 2, prefs = value, draft = Draft())
                else copy(prefs = value)
        }

        fun changeTime(): State {
            if (topic != Topic.Message || step !in 2..3 || draft.preview != null) return this
            val value = if (seven) draft.value.replace("seven", "six") else draft.value.replace("six", "seven")
            return copy(seven = !seven, draft = Draft(value))
        }

        /** A repeated or stale step cannot advance a different lesson or apply a preview. */
        fun request(expected: String): State {
            if (expected != next || draft.preview != null) return this
            val time = if (seven) "seven" else "six"
            val preview = when (topic) {
                Topic.Message -> when (step) {
                    1 -> "I’ll arrive at $time."
                    2 -> "Hi! I’ll be there at $time. Looking forward to seeing you."
                    else -> null
                }
                Topic.Work -> if (step == 2) "Attendance\nTuesday led with 23 people." else null
                Topic.Reading -> if (step == 2) "Photosynthesis\n$explanation" else null
                Topic.Travel -> if (step == 2) "Check the route before leaving. $comparison" else null
                Topic.Shopping -> if (step == 2) "Check the delivered price tomorrow. $comparison" else null
                else -> null
            }
            return if (preview != null) copy(draft = draft.proposed(preview)) else copy(step = step + 1)
        }

        fun apply(): State = if (draft.preview == null || complete) this
            else copy(draft = draft.applyPreview(), step = step + 1)
        fun discard() = copy(draft = draft.copy(preview = null))
        fun undo() = if (draft.previous == null || step == 0 || draft.preview != null ||
                (topic == Topic.Message && complete)) this else copy(step = step - 1, draft = draft.undo())
        fun redo() = if (draft.redo == null || complete || draft.preview != null) this
            else copy(step = step + 1, draft = draft.redo())
    }
}
