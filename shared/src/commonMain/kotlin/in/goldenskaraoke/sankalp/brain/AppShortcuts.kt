package `in`.goldenskaraoke.sankalp.brain

import `in`.goldenskaraoke.sankalp.platform.encodeUrlParam
import kotlinx.datetime.Clock
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal enum class ShortcutGroup(val label: String) {
    Write("Write"), Travel("Travel"), Study("Study"), Media("Media"), Phone("Phone")
}

internal enum class ShortcutForm { Message, Note, Mail, Event, Agenda, Search, Directions, Section, Settings }

internal enum class ShortcutTravel(val label: String, val mode: String) {
    Transit("Bus & train", "transit"), Walking("Walk", "walking"), Driving("Car", "driving"),
    Motorcycle("Motorbike", "two-wheeler"), Bicycle("Cycle", "bicycling")
}

/** Each entry maps to a real destination. A filter result is never sufficient to launch it. */
internal enum class AppShortcut(
    val group: ShortcutGroup, val title: String, val app: String, val form: ShortcutForm,
    val terms: String, val hint: String = "", val packageName: String? = null
) {
    WhatsApp(ShortcutGroup.Write, "Draft a message", "WhatsApp", ShortcutForm.Message,
        "chat family text", "Would you like to catch up later?", "com.whatsapp"),
    Gmail(ShortcutGroup.Write, "Compose an email", "Gmail", ShortcutForm.Mail,
        "message letter email", "I have a question about the next class.", "com.google.android.gm"),
    Event(ShortcutGroup.Write, "Plan an event", "Calendar", ShortcutForm.Event,
        "appointment class meeting schedule", "Study group"),
    Keep(ShortcutGroup.Write, "Make a note", "Google Keep", ShortcutForm.Note,
        "memo list shopping", "Things to pack", "com.google.android.keep"),
    SamsungNotes(ShortcutGroup.Write, "Make a note", "Samsung Notes", ShortcutForm.Note,
        "memo list ideas", "Ideas for this week", "com.samsung.android.app.notes"),
    Sms(ShortcutGroup.Write, "Write a text message", "Messages", ShortcutForm.Message,
        "sms family text", "I’ll be there soon."),
    Telegram(ShortcutGroup.Write, "Draft a message", "Telegram", ShortcutForm.Message,
        "chat group text", "When should we meet?", "org.telegram.messenger"),
    Signal(ShortcutGroup.Write, "Draft a message", "Signal", ShortcutForm.Message,
        "chat text", "Are you free this evening?", "org.thoughtcrime.securesms"),
    Business(ShortcutGroup.Write, "Draft a work message", "WhatsApp Business", ShortcutForm.Message,
        "chat business", "Thanks for the update.", "com.whatsapp.w4b"),
    Outlook(ShortcutGroup.Write, "Compose an email", "Outlook", ShortcutForm.Mail,
        "email work letter", "Could we move our meeting?", "com.microsoft.office.outlook"),
    Agenda(ShortcutGroup.Write, "Check a date", "Calendar", ShortcutForm.Agenda,
        "events schedule week agenda"),

    Directions(ShortcutGroup.Travel, "Preview directions", "Google Maps", ShortcutForm.Directions,
        "route bus metro train transit walk car drive motorbike bike cycle navigate", "Howrah Station"),
    Places(ShortcutGroup.Travel, "Find a place", "Google Maps", ShortcutForm.Search,
        "landmark area nearby station cafe library", "Libraries in Pune"),
    Forecast(ShortcutGroup.Travel, "Check the weather", "Google Search", ShortcutForm.Search,
        "weather rain temperature forecast city", "Kolkata"),

    Library(ShortcutGroup.Study, "Find a book", "Open Library", ShortcutForm.Search,
        "novel author borrow reading", "The Time Machine"),
    Scholar(ShortcutGroup.Study, "Look for papers", "Google Scholar", ShortcutForm.Search,
        "college student academic study articles research", "Solar energy"),
    Wikipedia(ShortcutGroup.Study, "Explore a topic", "Wikipedia", ShortcutForm.Search,
        "encyclopedia article history learn", "Sundarbans"),
    Dictionary(ShortcutGroup.Study, "Look up a word", "Wiktionary", ShortcutForm.Search,
        "dictionary definition language meaning", "Resilience"),
    Commons(ShortcutGroup.Study, "Find reference images", "Wikimedia Commons", ShortcutForm.Search,
        "photo picture project diagram", "Water cycle"),
    Books(ShortcutGroup.Study, "Find book previews", "Google Books", ShortcutForm.Search,
        "textbook author reading", "Indian history"),
    News(ShortcutGroup.Study, "Find news on a topic", "Google News", ShortcutForm.Search,
        "current affairs headlines", "Science in India"),

    YouTube(ShortcutGroup.Media, "Find videos", "YouTube", ShortcutForm.Search,
        "watch tutorial videos", "Editing for beginners"),
    Music(ShortcutGroup.Media, "Find songs", "YouTube Music", ShortcutForm.Search,
        "song singer album playlist", "Instrumental piano"),
    Spotify(ShortcutGroup.Media, "Find music or podcasts", "Spotify", ShortcutForm.Search,
        "playlist songs artists podcasts", "Science podcasts"),
    SoundCloud(ShortcutGroup.Media, "Find tracks", "SoundCloud", ShortcutForm.Search,
        "music artist songs", "Acoustic guitar"),
    Later(ShortcutGroup.Media, "Watch Later", "YouTube", ShortcutForm.Section,
        "saved videos playlist"),

    Captions(ShortcutGroup.Phone, "Caption preferences", "Accessibility", ShortcutForm.Settings,
        "settings subtitles hearing text size"),
    Alerts(ShortcutGroup.Phone, "Goldy notifications", "Settings", ShortcutForm.Settings,
        "alerts reminders notification sounds"),
    Accessibility(ShortcutGroup.Phone, "Accessibility options", "Settings", ShortcutForm.Settings,
        "screen reader vision larger text zoom talkback"),
    Night(ShortcutGroup.Phone, "Night light", "Display settings", ShortcutForm.Settings,
        "comfort eye shield reading"),
    Keyboard(ShortcutGroup.Phone, "Keyboards and typing", "Settings", ShortcutForm.Settings,
        "language input voice typing"),
    Language(ShortcutGroup.Phone, "Phone language", "Settings", ShortcutForm.Settings,
        "locale region languages"),
    DefaultApps(ShortcutGroup.Phone, "Default apps", "Settings", ShortcutForm.Settings,
        "browser calls messages default"),
    Storage(ShortcutGroup.Phone, "Storage space", "Settings", ShortcutForm.Settings,
        "free storage memory files"),
    Privacy(ShortcutGroup.Phone, "Privacy options", "Settings", ShortcutForm.Settings,
        "phone permissions privacy"),
    Play(ShortcutGroup.Phone, "Find an app", "Google Play", ShortcutForm.Search,
        "store games android", "Dictionary");

    val publicLink = form == ShortcutForm.Search || form == ShortcutForm.Section || form == ShortcutForm.Directions
    val searchable = (app + " " + title + " " + group.label + " " + terms).lowercase()
    val textLimit get() = when (form) {
        ShortcutForm.Mail, ShortcutForm.Note, ShortcutForm.Message -> 480
        ShortcutForm.Event -> 90
        else -> 100
    }
}

/** Only plans that explicitly went through a review screen can reach the platform launcher. */
internal sealed interface ShortcutLaunch {
    val url: String?
}

/** Deliberately not a data class. Rendered logs must not contain drafts or search terms. */
internal class ShortcutPlan internal constructor(
    val action: AppShortcut, val input: String, val subject: String, override val url: String?,
    val beginMillis: Long = 0, val endMillis: Long = 0
) : ShortcutLaunch

internal object AppShortcuts {
    val durations = listOf(15, 30, 45, 60, 90, 120)
    private val personal = Regex(
        """(?:[\p{Cc}\p{Cf}<>{}@\\]|://|www\.|__\w+__|\b(?:tel|file|content|mailto|intent|data|javascript):|""" +
            """\b(?:my name is|i live at|my email|home address|contact number|private key|personal id|pan card|aadhar|""" +
            """card number|verification code|passcode|goldy stop|hey goldy|मेरा नाम|আমার নাম)\b)""",
        RegexOption.IGNORE_CASE
    )
    private val digits = Regex("""(?:\p{Nd}[ .()\-–—]*){4}""")
    private val spaces = Regex("""\s+""")
    private val pinned = listOf(AppShortcut.WhatsApp, AppShortcut.Directions, AppShortcut.Event,
        AppShortcut.Library, AppShortcut.YouTube, AppShortcut.Captions)
    private val ordered = pinned + AppShortcut.entries.filterNot { it in pinned }

    fun search(query: String, android: Boolean, group: ShortcutGroup? = null): List<AppShortcut> {
        val words = query.take(90).lowercase().trim().split(spaces).filter(String::isNotBlank)
        return ordered.filter { row ->
            (android || row.publicLink) && (group == null || row.group == group) &&
                words.all { it in row.searchable }
        }
    }

    fun safe(input: String, limit: Int): Boolean {
        if (input.length > limit || input.isBlank()) return false
        val plain = input.replace('\n', ' ')
        return !personal.containsMatchIn(plain) && !digits.containsMatchIn(plain) && WeeklyGoals.safe(plain, limit)
    }

    fun plan(
        action: AppShortcut, input: String = "", secondary: String = "",
        travel: ShortcutTravel = ShortcutTravel.Transit,
        day: LocalDate? = null, start: String = "", duration: Int = 30,
        now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()
    ): ShortcutPlan? {
        val text = input.trim()
        val extra = secondary.trim()
        if (action.form in setOf(ShortcutForm.Section, ShortcutForm.Settings, ShortcutForm.Agenda)) {
            if (input.isNotEmpty()) return null
        } else if (!safe(input, action.textLimit)) return null
        if (action.publicLink && ('\n' in input || '\n' in secondary)) return null
        if (extra.isNotEmpty() && (action.form !in setOf(ShortcutForm.Mail, ShortcutForm.Directions) ||
            !safe(secondary, 90) || '\n' in secondary)) return null
        if (action == AppShortcut.Directions && text.equals(extra, ignoreCase = true)) return null

        if (action.form == ShortcutForm.Event || action.form == ShortcutForm.Agenda) {
            val today = now.toLocalDateTime(zone).date
            if (day == null || day < today || day > today.plus(6, DateTimeUnit.DAY)) return null
            val time = if (action.form == ShortcutForm.Event) {
                if (!Regex("""(?:[01]\d|2[0-3]):[0-5]\d""").matches(start) || duration !in durations) return null
                LocalTime.parse(start)
            } else LocalTime(12, 0)
            val local = LocalDateTime(day, time)
            val instant = local.toInstant(zone)
            if (instant.toLocalDateTime(zone) != local || (action == AppShortcut.Event && instant <= now)) return null
            val millis = instant.toEpochMilliseconds()
            return ShortcutPlan(action, text, extra, null, millis, millis + duration * 60000L)
        }
        // Maps URLs show a preview. No navigation trigger, location lookup or coordinate is sent by Goldy.
        // https://developers.google.com/maps/documentation/urls/get-started
        val q = encodeUrlParam(text)
        val url = when (action) {
            AppShortcut.Directions -> "https://www.google.com/maps/dir/?api=1&destination=" + q +
                "&travelmode=" + travel.mode + if (extra.isBlank()) "" else "&origin=" + encodeUrlParam(extra)
            AppShortcut.Places -> "https://www.google.com/maps/search/?api=1&query=" + q
            AppShortcut.Forecast -> "https://www.google.com/search?q=weather%20" + q
            AppShortcut.Library -> "https://openlibrary.org/search?q=" + q
            AppShortcut.Scholar -> "https://scholar.google.com/scholar?q=" + q
            AppShortcut.Wikipedia -> "https://en.wikipedia.org/wiki/Special:Search?search=" + q
            AppShortcut.Dictionary -> "https://en.wiktionary.org/wiki/Special:Search?search=" + q
            AppShortcut.Commons -> "https://commons.wikimedia.org/wiki/Special:MediaSearch?type=image&search=" + q
            AppShortcut.Books -> "https://books.google.com/books?q=" + q
            AppShortcut.News -> "https://news.google.com/search?q=" + q + "&hl=en-IN&gl=IN&ceid=IN%3Aen"
            AppShortcut.YouTube -> "https://www.youtube.com/results?search_query=" + q
            AppShortcut.Music -> "https://music.youtube.com/search?q=" + q
            AppShortcut.Spotify -> "https://open.spotify.com/search/" + q
            AppShortcut.SoundCloud -> "https://soundcloud.com/search/sounds?q=" + q
            AppShortcut.Later -> "https://www.youtube.com/playlist?list=WL"
            AppShortcut.Play -> "https://play.google.com/store/search?q=" + q + "&c=apps"
            else -> null
        }
        if (action.publicLink && (url == null || url.length > 2048)) return null
        return ShortcutPlan(action, text, extra, url)
    }
}
