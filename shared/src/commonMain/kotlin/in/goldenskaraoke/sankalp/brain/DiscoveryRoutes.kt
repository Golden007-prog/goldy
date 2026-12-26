package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.platform.encodeUrlParam

internal enum class DiscoverySection(val label: String) {
    Learn("Learn"), Practise("Practise"), Explore("Explore"), Prepare("Make a draft")
}

private enum class Fit {
    Any, Academic, Practical, Visual, Problems, Research, Place, News, Coding, Stories, Crafts, Tech;

    fun includes(t: DiscoveryTopic): Boolean {
        val academic = t.group in school
        return when (this) {
            Any -> true
            Academic -> academic
            Practical -> !academic
            Visual -> t.group == DiscoveryGroup.Science || t.group == DiscoveryGroup.Arts ||
                t.subject in visuals
            Problems -> t.group == DiscoveryGroup.Maths || t.subject in quantitative
            Research -> t.group in research || t.subject in researchSubjects
            Place -> t.subject in geography && t.name !in abstractPlaces
            News -> t.subject in news
            Coding -> t.subject in coding
            Stories -> t.subject in humanities
            Crafts -> t.subject in handsOn
            Tech -> t.group == DiscoveryGroup.Tech
        }
    }

    companion object {
        private val school = setOf(DiscoveryGroup.Maths, DiscoveryGroup.Science, DiscoveryGroup.Society, DiscoveryGroup.Words)
        private val research = setOf(DiscoveryGroup.Science, DiscoveryGroup.Society)
        private val researchSubjects = setOf("Literature", "Computer science", "Data and AI", "Data and chance", "Learning habits")
        private val quantitative = setOf("Motion and forces", "Light and energy", "Python", "Computer science")
        private val visuals = setOf("Geometry", "Indian geography", "World geography", "Indian history", "World history", "Gardening", "Kitchen skills")
        private val geography = setOf("Indian geography", "World geography")
        private val abstractPlaces = setOf("Coastal plains of India", "Black soil in India", "Indian agriculture",
            "Tea cultivation in India", "Indian forests", "Indian national parks", "Indian climate", "Himalayan glaciers",
            "Mediterranean climate", "Latitude and longitude", "Time zones", "Map projections", "Topographic maps",
            "Population density", "Deltas and estuaries", "Tropical grasslands", "Tundra", "Rain shadows", "Urban geography")
        private val news = setOf("Earth and climate", "Space", "Civics", "Economics and society", "Data and AI")
        private val coding = setOf("Python", "Web design", "Computer science", "Data and AI")
        private val humanities = setOf("Indian history", "World history", "Civics", "Economics and society", "Literature", "Music fundamentals")
        private val handsOn = setOf("Crafts", "Drawing and painting", "Gardening", "Kitchen skills")
    }
}

/** Each destination has a single allowlisted endpoint. No user-provided URL, package or intent string. */
private enum class Resource(val label: String, val endpoint: String) {
    Web("Google Search", "https://www.google.com/search?q="),
    YouTube("YouTube", "https://www.youtube.com/results?search_query="),
    Wikipedia("Wikipedia", "https://en.wikipedia.org/wiki/Special:Search?search="),
    Wikibooks("Wikibooks", "https://en.wikibooks.org/wiki/Special:Search?search="),
    Books("Google Books", "https://books.google.com/books?q="),
    Library("Open Library", "https://openlibrary.org/search?q="),
    Scholar("Google Scholar", "https://scholar.google.com/scholar?q="),
    Commons("Wikimedia Commons", "https://commons.wikimedia.org/wiki/Special:MediaSearch?type=image&search="),
    News("Google News", "https://news.google.com/search?q="),
    Maps("Google Maps", "https://www.google.com/maps/search/?api=1&query="),
    Podcasts("Spotify", "https://open.spotify.com/search/"),
    Repos("GitHub", "https://github.com/search?type=repositories&q="),
    Questions("Stack Overflow", "https://stackoverflow.com/search?q=")
}

internal enum class DiscoveryPurpose(
    val id: String, val label: String, val spoken: String, val section: DiscoverySection,
    private val resource: Resource? = null, private val fit: Fit = Fit.Any,
    val form: AppShortcut? = null, private val suffix: String = ""
) {
    Video("video", "Watch a short introduction", "find a video", DiscoverySection.Learn, Resource.YouTube, suffix = "beginner introduction"),
    Guide("guide", "Read a beginner’s guide", "find a guide", DiscoverySection.Learn, Resource.Web, suffix = "beginner guide"),
    Article("article", "Read an overview", "find an article", DiscoverySection.Learn, Resource.Wikipedia, Fit.Academic),
    Chapter("chapter", "Look for a textbook chapter", "find a textbook", DiscoverySection.Learn, Resource.Wikibooks, Fit.Academic),
    Glossary("glossary", "Understand key terms", "find a glossary", DiscoverySection.Learn, Resource.Web, Fit.Academic, suffix = "glossary definitions"),
    Lecture("lecture", "Watch a full lesson", "find a lecture", DiscoverySection.Learn, Resource.YouTube, Fit.Academic, suffix = "full classroom lecture"),
    Examples("examples", "See everyday examples", "find examples", DiscoverySection.Learn, Resource.Web, Fit.Academic, suffix = "real life examples"),
    Summary("summary", "Find printable revision notes", "find revision notes", DiscoverySection.Learn, Resource.Web, Fit.Academic, suffix = "revision notes filetype:pdf"),
    Demonstration("demo", "Follow a demonstration", "find a demonstration", DiscoverySection.Learn, Resource.YouTube, Fit.Practical, suffix = "step by step demonstration"),
    Mistakes("mistakes", "Recognise common mistakes", "find common mistakes", DiscoverySection.Learn, Resource.YouTube, Fit.Practical, suffix = "common mistakes and fixes"),
    Tips("tips", "Find a quick reference", "find a quick reference", DiscoverySection.Learn, Resource.Web, Fit.Practical, suffix = "quick reference tips filetype:pdf"),
    Course("course", "Look for a free course", "find a free course", DiscoverySection.Learn, Resource.Web, Fit.Practical, suffix = "free online course"),
    Troubleshoot("tipshelp", "Troubleshoot a problem", "find troubleshooting tips", DiscoverySection.Learn, Resource.Web, Fit.Tech, suffix = "troubleshooting common errors"),
    Material("supplies", "Find materials and tools", "find supplies", DiscoverySection.Learn, Resource.Web, Fit.Crafts, suffix = "essential materials tools for beginners"),

    Questions("questions", "Try practice questions", "find practice questions", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "practice questions with answers"),
    Worksheet("worksheet", "Look for a printable worksheet", "find a worksheet", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "worksheet filetype:pdf"),
    Flashcards("flashcards", "Review with flashcards", "find flashcards", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "study flashcards"),
    Quiz("quiz", "Take an interactive quiz", "find a quiz", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "interactive quiz online"),
    Classroom("class", "Plan a classroom activity", "find a lesson plan", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "classroom lesson plan activity"),
    Slides("slides", "Find teaching slides", "find slides", DiscoverySection.Practise, Resource.Web, Fit.Academic, suffix = "presentation filetype:pptx"),
    Worked("worked", "Follow a worked problem", "find solved problems", DiscoverySection.Practise, Resource.YouTube, Fit.Problems, suffix = "solved problems step by step"),
    Project("project", "Start a small project", "find a project", DiscoverySection.Practise, Resource.Web, Fit.Practical, suffix = "easy project ideas"),
    Exercise("exercise", "Practise with a tutor", "find exercises", DiscoverySection.Practise, Resource.YouTube, Fit.Practical, suffix = "guided practice for beginners"),
    Template("template", "Look for a planning template", "find a template", DiscoverySection.Practise, Resource.Web, Fit.Practical, suffix = "planning template"),
    SmallScale("ideas", "Try it on a small budget", "find budget ideas", DiscoverySection.Practise, Resource.YouTube, Fit.Crafts, suffix = "low cost ideas at home"),

    Book("book", "Preview a book", "find a book", DiscoverySection.Explore, Resource.Books),
    Catalogue("library", "Find library editions", "find library books", DiscoverySection.Explore, Resource.Library, Fit.Academic),
    Research("research", "Look for research papers", "find research", DiscoverySection.Explore, Resource.Scholar, Fit.Research),
    Pictures("images", "Explore reference images", "find images", DiscoverySection.Explore, Resource.Commons, Fit.Visual),
    Place("map", "Locate it on a map", "find a map", DiscoverySection.Explore, Resource.Maps, Fit.Place),
    Headlines("news", "Follow recent news", "find news", DiscoverySection.Explore, Resource.News, Fit.News),
    Podcasts("podcast", "Listen to a podcast", "find a podcast", DiscoverySection.Explore, Resource.Podcasts, Fit.Stories, suffix = "podcast"),
    Documentary("film", "Look for a documentary", "find a documentary", DiscoverySection.Explore, Resource.YouTube, Fit.Stories, suffix = "documentary"),
    Source("source", "Explore primary sources", "find primary sources", DiscoverySection.Explore, Resource.Web, Fit.Stories, suffix = "primary sources archives"),
    Code("code", "Look for sample projects", "find code examples", DiscoverySection.Explore, Resource.Repos, Fit.Coding, suffix = "examples"),
    Answers("help", "Read developer discussions", "find programming answers", DiscoverySection.Explore, Resource.Questions, Fit.Coding),
    Interviews("interviews", "Hear from a practitioner", "find an interview", DiscoverySection.Explore, Resource.YouTube, Fit.Practical, suffix = "expert interview"),
    Faq("faq", "Find common questions", "find frequently asked questions", DiscoverySection.Explore, Resource.Web, Fit.Practical, suffix = "frequently asked questions"),

    StudyNote("note", "Start a study note", "make a study note", DiscoverySection.Prepare, form = AppShortcut.Keep),
    SelfTest("test", "Make a self-test card", "make a self test", DiscoverySection.Prepare, form = AppShortcut.SamsungNotes),
    Tutor("example", "Ask for an example", "draft an example request", DiscoverySection.Prepare, form = AppShortcut.Gmail),
    Feedback("feedback", "Request feedback", "draft a feedback request", DiscoverySection.Prepare, form = AppShortcut.Outlook),
    Invite("invite", "Invite a study partner", "draft a study invite", DiscoverySection.Prepare, form = AppShortcut.WhatsApp),
    Group("challenge", "Set a group challenge", "prepare a group challenge", DiscoverySection.Prepare, form = AppShortcut.Telegram),
    Advice("advice", "Ask for a recommendation", "ask for a recommendation", DiscoverySection.Prepare, form = AppShortcut.Signal),
    Calendar("event", "Reserve time to learn", "plan a study session", DiscoverySection.Prepare, form = AppShortcut.Event);

    val app: String get() = form?.app ?: requireNotNull(resource).label
    fun supports(topic: DiscoveryTopic) = fit.includes(topic)

    fun query(t: DiscoveryTopic): String {
        val name = t.name
        return when (this) {
            StudyNote -> name + "\n\nWhat I know so far\n\n" + t.question + "\n\nOne useful example\n\nWhat I want to check next"
            SelfTest -> name + "\n\nCover your notes and answer from memory.\n" + t.question +
                "\n\nMy answer\n\nWhat I changed after checking"
            Tutor -> "Hello, could you share a clear example to help me understand " + name + "?\n\n" + t.question + "\n\nThank you."
            Feedback -> "Could you review my explanation of " + name + " once I write it? I’d like to know what is unclear and which point needs more evidence."
            Invite -> "Would you like to study " + name + " together? We could each bring one example and take turns explaining it."
            Group -> "Group challenge for " + name + "\n" + t.question + " Let’s compare our approaches."
            Advice -> "Can you recommend a beginner-friendly book or video about " + name + "? What did you find helpful about it?"
            Calendar -> "Learn · " + name
            else -> if (suffix.isEmpty()) name else name + " " + suffix
        }
    }

    fun subject(topic: DiscoveryTopic) = when (this) {
        Tutor -> "A question about " + topic.name
        Feedback -> "Feedback on " + topic.name
        else -> ""
    }

    fun link(topic: DiscoveryTopic): DiscoveryLink? {
        val provider = resource ?: return null
        if (!supports(topic)) return null
        val input = query(topic)
        if (!AppShortcuts.safe(input, 145)) return null
        val url = provider.endpoint + encodeUrlParam(input)
        return if (url.length <= 2048) DiscoveryLink(url) else null
    }
}

internal class DiscoveryLink(override val url: String) : ShortcutLaunch {
    init {
        require(Resource.entries.any { url.startsWith(it.endpoint) && url.length > it.endpoint.length })
    }
}

/** Resolve fixed names only. No speech fragment becomes a URL, a recipient or prefilled text. */
internal object DiscoveryRoutes {
    const val LIBRARY = "sheet:discover"
    val topics by lazy { discoveryTopics() }
    private val spaces = Regex("""\s+""")
    private fun normalized(input: String) = input.trim().trimEnd('.', '!', '?', '।').lowercase()
        .replace('’', '\'').replace("'", "").replace(spaces, " ")
    private val byName by lazy { topics.associateBy { normalized(it.name) } }
    private class Entry(val topic: DiscoveryTopic, val name: String, val searchable: String)
    private val index by lazy {
        topics.map { topic ->
            val name = normalized(topic.name)
            Entry(topic, name, name + " " + normalized(topic.subject + " " + topic.group.label))
        }
    }
    private val purposes by lazy { DiscoveryPurpose.entries.associateBy { it.spoken } }
    val count by lazy { topics.sumOf { t -> DiscoveryPurpose.entries.count { it.supports(t) } } }

    data class Selection(val topic: DiscoveryTopic, val purpose: DiscoveryPurpose?) {
        val command get() = if (purpose == null) "study " + topic.name else purpose.spoken + " on " + topic.name
        val route get() = "discover:" + topic.id + (purpose?.let { ":" + it.id } ?: "")
    }

    fun route(text: String): String? {
        if (text.length !in 4..130) return null
        val raw = text.trim()
        if (!raw.startsWith("study ", true) && !raw.startsWith("find ", true) && !raw.startsWith("open ", true) &&
            !raw.startsWith("make ", true) && !raw.startsWith("draft ", true) && !raw.startsWith("plan ", true) &&
            !raw.startsWith("prepare ", true) && !raw.startsWith("ask ", true)) return null
        val q = normalized(raw)
        if (q == "open study library" || q == "open learning library") return LIBRARY
        if (q.startsWith("study ")) return byName[q.substring(6)]?.let { Selection(it, null).route }
        val separator = q.indexOf(" on ")
        if (separator < 1) return null
        val purpose = purposes[q.substring(0, separator)] ?: return null
        val topic = byName[q.substring(separator + 4)] ?: return null
        return if (purpose.supports(topic)) Selection(topic, purpose).route else null
    }

    fun fromRoute(raw: String): Selection? {
        if (!raw.startsWith("discover:") || raw.length > 42) return null
        val fields = raw.split(':', limit = 4)
        val id = fields.getOrNull(1)?.toIntOrNull() ?: return null
        val topic = topics.getOrNull(id) ?: return null
        if (fields.size == 2) return Selection(topic, null).takeIf { it.route == raw }
        val purpose = DiscoveryPurpose.entries.firstOrNull { it.id == fields.getOrNull(2) } ?: return null
        return Selection(topic, purpose).takeIf { purpose.supports(topic) && it.route == raw }
    }

    fun search(query: String, group: DiscoveryGroup?): List<DiscoveryTopic> {
        val q = normalized(query.take(90))
        val terms = q.split(' ').filter { it.isNotBlank() }
        if (terms.isEmpty()) return if (group == null) topics else topics.filter { it.group == group }
        val first = mutableListOf<DiscoveryTopic>()
        val rest = mutableListOf<DiscoveryTopic>()
        for (entry in index) {
            if (group != null && entry.topic.group != group) continue
            if (entry.name.startsWith(q)) first.add(entry.topic)
            else if (terms.all { it in entry.searchable }) rest.add(entry.topic)
        }
        return first + rest
    }
}
