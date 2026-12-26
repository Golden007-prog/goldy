package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.WakeWordMatcher
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeVoiceCommandTest {
    private val catalog = BasicActions90kEngine.KNOWN_APPS
    private fun parse(s: String) = BasicActions90kEngine.parseBasicIntent(s)
    private fun app(s: String): String? = assertIs<BasicVoiceIntent.OpenApp>(parse(s), s).packageHint
    private fun equivalent(native: String, english: String) {
        assertEquals(assertNotNull(parse(english)), parse(native), native)
    }

    @Test fun oneEntryPerPackage() {
        assertTrue(catalog.size >= 240)
        assertEquals(catalog.size, catalog.map { it.packageName }.toSet().size)
    }

    @Test fun explicitAliasesAreUniqueAfterNormalization() {
        val aliases = catalog.flatMap { it.aliases }.map { it.trim().lowercase() }
        assertEquals(aliases.size, aliases.toSet().size)
        assertFalse(aliases.any { it.isBlank() })
    }

    @Test fun allAliasesRoundTripToExpectedPackage() {
        for (entry in catalog) {
            for (alias in entry.aliases + entry.canonicalName) {
                assertEquals(entry.packageName, BasicActions90kEngine.lookupKnownApp(alias)?.packageName, alias)
            }
        }
    }

    @Test fun noAliasMatchesInsideUnrelatedWords() {
        for (alias in catalog.flatMap { it.aliases }) {
            for (name in listOf("pre$alias", alias + "xyz", "before $alias after")) {
                assertNull(BasicActions90kEngine.lookupKnownApp(name), name)
            }
        }
    }

    @Test fun oneAndTwoLetterAliasesRequireExactName() {
        assertEquals("com.twitter.android", app("open X"))
        assertEquals("com.mventus.selfcare.activity", app("launch Vi"))
        assertEquals("xyz.penpencil.physicswala", app("open PW"))
        for (word in listOf("xylophone", "visit", "pwning", "expiry", "preview", "viewfinder", "upward")) {
            assertNull(app("open $word"), word)
        }
    }

    @Test fun commonWordsDoNotLaunchShortAliases() {
        for (word in listOf("example", "visit", "twilight", "upward", "excited", "waffle", "playwright")) {
            assertFalse(parse(word) is BasicVoiceIntent.OpenApp, word)
        }
    }

    @Test fun fullNamesDistinguishFamilyVariants() {
        assertEquals("com.google.android.apps.youtube.music", app("open YouTube Music"))
        assertEquals("com.whatsapp.w4b", app("open WhatsApp Business"))
        assertEquals("com.cron.calendar", app("open Notion Calendar"))
        assertEquals("com.ubercab.eats", app("open Uber Eats"))
    }

    @Test fun formerlyRepeatedLauncherPackagesKeepTheirAliases() {
        assertEquals(app("open Chrome"), app("open browser"))
        assertEquals(app("open Uber"), app("open Uber Auto"))
        assertEquals(app("open Rapido"), app("open Rapido Auto"))
    }

    @Test fun regionalAppsHaveSeparatePackages() {
        assertEquals("com.dibd.bhashini", app("open भाषिणी"))
        assertEquals("org.cris.aikyam", app("launch rail one"))
    }

    @Test fun productivityAppsRouteToTheirNamedVendor() {
        assertEquals("com.microsoft.office.excel", app("launch Excel"))
        assertEquals("com.microsoft.office.powerpoint", app("open PowerPoint"))
        assertEquals("com.google.android.apps.docs.editors.sheets", app("open Sheets"))
        assertEquals("com.zoho.notebook", app("open Zoho Notebook"))
        assertEquals("com.microsoft.todos", app("open Microsoft To Do"))
    }

    @Test fun knownGoogleNamesAreNotWebQueries() {
        assertEquals("com.google.android.apps.classroom", app("Google Classroom"))
        assertEquals("com.google.android.apps.tasks", app("Google Tasks"))
        assertIs<BasicVoiceIntent.WebOrStoreSearch>(parse("Google tropical flowers"))
    }

    @Test fun ramDoesNotStealMessagingOrPhotoApps() {
        assertEquals("org.telegram.messenger", app("open Telegram"))
        assertEquals("com.instagram.android", app("open Instagram"))
        assertEquals(BasicVoiceIntent.ReadDeviceStatus("memory"), parse("free RAM"))
    }

    @Test fun suffixAppCanBePartOfTheName() {
        assertEquals("com.whatsapp", app("open Whats App"))
        assertEquals("com.sec.android.app.camera", app("open photo app"))
        assertEquals("com.google.android.youtube", app("please open the YouTube app for me"))
        assertEquals(BasicVoiceIntent.SystemGlobal("switch_app"), parse("switch app"))
    }

    @Test fun hinglishPreservesTheCompleteAppName() {
        assertEquals("com.whatsapp.w4b", app("WhatsApp Business kholo"))
        assertEquals("com.whereismytrain.android", app("where is my train khol do"))
        assertEquals("com.google.android.youtube", app("zara YouTube chalu karo"))
    }

    @Test fun wakePreservesDecimalAndRate() {
        assertEquals(true to "emi 1.5 crore at 9.25%", WakeWordMatcher.extractAfterWake("Hey Goldy, EMI 1.5 crore at 9.25%."))
    }

    @Test fun wakePreservesIndianAndInternationalGroupings() {
        assertEquals("5,00,000", WakeWordMatcher.extractAfterWake("Goldy, 5,00,000!").second)
        assertEquals("500,000.20", WakeWordMatcher.extractAfterWake("Goldy, 500,000.20.").second)
    }

    @Test fun spellingAndMorseKeepLiteralGoldy() {
        assertEquals(false to "spell goldy phonetically", WakeWordMatcher.extractAfterWake("Spell Goldy phonetically"))
        assertEquals(false to "morse goldy", WakeWordMatcher.extractAfterWake("Morse Goldy"))
        assertEquals(true to "morse goldy", WakeWordMatcher.extractAfterWake("Hey Goldy, Morse Goldy."))
    }

    @Test fun suffixWakeStillWorksAfterAction() {
        assertEquals(true to "open youtube", WakeWordMatcher.extractAfterWake("Open YouTube, Goldy"))
        assertEquals(true to "open x", WakeWordMatcher.extractAfterWake("open X Goldy"))
    }

    @Test fun fillerBeforeWakeDoesNotBecomeTheCommand() {
        assertEquals(true to "time", WakeWordMatcher.extractAfterWake("Ah, hey Goldy! Time?"))
        assertEquals(true to "open books", WakeWordMatcher.extractAfterWake("Um Goldie, open books."))
    }

    @Test fun embeddedWakeNameIsNotACommandPrefix() {
        assertEquals(false to "my goldy notes", WakeWordMatcher.extractAfterWake("My Goldy notes"))
        assertEquals("Goldy", assertIs<BasicVoiceIntent.TypeText>(parse("type Goldy")).text)
    }

    @Test fun hindiVoiceRoutes() {
        equivalent("हे गोल्डी, कितने बजे हैं?", "time")
        equivalent("टॉर्च जलाओ", "torch on")
        equivalent("यूट्यूब खोलो।", "open YouTube")
    }

    @Test fun bengaliVoiceRoutes() {
        equivalent("গোল্ডি, ব্যাটারি কত আছে?", "battery")
        equivalent("ভাষা বদলাও", "change language")
        equivalent("পিছনে যাও", "go back")
    }

    @Test fun tamilVoiceRoutes() {
        equivalent("ஹே கோல்டி, மணி என்ன?", "time")
        equivalent("வாட்ஸ்அப் திற", "open WhatsApp")
        equivalent("டார்ச் ஆஃப் செய்", "torch off")
    }

    @Test fun teluguVoiceRoutes() {
        equivalent("హే గోల్డీ, పుస్తకాలు తెరువు", "open books")
        equivalent("బ్యాటరీ ఎంత ఉంది", "battery")
        equivalent("ఆపు", "stop")
    }

    @Test fun marathiVoiceRoutes() {
        equivalent("गोल्डी, किती वाजले?", "time")
        equivalent("मागे जा", "go back")
        equivalent("यूट्यूब उघड", "open YouTube")
    }

    @Test fun gujaratiVoiceRoutes() {
        equivalent("હે ગોલ્ડી, પુસ્તકો ખોલો", "open books")
        equivalent("ભાષા બદલો", "change language")
        equivalent("ટોર્ચ ચાલુ કરો", "torch on")
    }

    @Test fun kannadaVoiceRoutes() {
        equivalent("ಹೇ ಗೋಲ್ಡಿ, ಸಮಯ ಎಷ್ಟು?", "time")
        equivalent("ವಾಟ್ಸಾಪ್ ತೆರೆ", "open WhatsApp")
        equivalent("ಹಿಂದೆ ಹೋಗು", "go back")
    }

    @Test fun malayalamVoiceRoutes() {
        equivalent("ഹേ ഗോൾഡി, സമയം എത്രയായി?", "time")
        equivalent("പുസ്തകങ്ങൾ തുറക്കൂ", "open books")
        equivalent("നിർത്തൂ", "stop")
    }

    @Test fun punjabiVoiceRoutes() {
        equivalent("ਹੇ ਗੋਲਡੀ, ਬੈਟਰੀ ਕਿੰਨੀ ਹੈ?", "battery")
        equivalent("ਭਾਸ਼ਾ ਬਦਲੋ", "change language")
        equivalent("ਟਾਰਚ ਬੰਦ ਕਰੋ", "torch off")
    }

    @Test fun odiaVoiceRoutes() {
        equivalent("ହେ ଗୋଲ୍ଡି, କେତେ ବାଜିଲା?", "time")
        equivalent("ପଛକୁ ଯାଅ", "go back")
        equivalent("ୟୁଟ୍ୟୁବ୍ ଖୋଲ", "open YouTube")
    }

    @Test fun mixedLanguageAppNamesUseKnownPackages() {
        for (verb in listOf("খোলো", "खोलो", "திற", "తెరువు", "उघड", "ખોલો", "ತೆರೆ", "തുറക്കൂ", "ਖੋਲ੍ਹੋ", "ଖୋଲ")) {
            assertEquals("com.spotify.music", app("Spotify $verb"), verb)
        }
    }

    @Test fun quotedNativeActionStaysInTheNote() {
        val note = assertIs<BasicVoiceIntent.CreateReminderOrNote>(parse("take a note टॉर्च चालू करो"))
        assertEquals("टॉर्च चालू करो", note.title)
    }

    @Test fun timerPlatformLimitsAreInclusive() {
        assertEquals(1, assertIs<BasicVoiceIntent.SetAlarmOrTimer>(parse("timer 1 second")).durationSeconds)
        for (duration in listOf("24 hours", "1440 minutes", "86400 seconds")) {
            assertEquals(86_400, assertIs<BasicVoiceIntent.SetAlarmOrTimer>(parse("set a timer for $duration")).durationSeconds)
        }
    }

    @Test fun timerRejectsZeroAndOutOfRangeValues() {
        for (duration in listOf("0 minutes", "25 hours", "1441 min", "86401 sec", "-1 hour", "1.5 minutes")) {
            assertNull(parse("set timer for $duration"), duration)
        }
    }

    @Test fun timerRejectsOverflowInsteadOfWrapping() {
        for (duration in listOf("1193047 hours", "2147483647 minutes", "99999999999999999999 sec")) {
            assertNull(parse("set timer for $duration"), duration)
        }
    }

    @Test fun alarmsRejectInvalidClockFields() {
        for (time in listOf("25:00", "13:30 pm", "0 am", "19:60", "99:99", "12:999", "8:1")) {
            assertNull(parse("set alarm for $time"), time)
        }
    }

    @Test fun midnightAndNoonAreDistinct() {
        for ((time, expected) in listOf("12 am" to 0, "12 pm" to 12, "1 p m" to 13, "23:59" to 23)) {
            val intent = assertIs<BasicVoiceIntent.SetAlarmOrTimer>(parse("wake me up at $time"))
            assertEquals(expected, intent.hour)
            assertEquals(if (time == "23:59") 59 else 0, intent.minute)
        }
    }

    @Test fun malformedReminderDelaysNeverUseTheDefault() {
        for (duration in listOf("0 hours", "2147483647 hours", "99999999999999999999 mins",
            "0 minutes", "-1 hour", "1.5 hours", "2 days", "5 seconds")) {
            assertNull(parse("remind me to stretch in $duration"), duration)
        }
    }

    @Test fun reminderAcceptsBothUnitsAndRetainsTheTitle() {
        for ((duration, expected) in listOf("1 hr" to 60, "3 hours" to 180, "25 mins" to 25)) {
            val intent = assertIs<BasicVoiceIntent.CreateReminderOrNote>(parse("remind me to check in with Ma in $duration"))
            assertEquals("check in with ma", intent.title)
            assertEquals(expected, intent.delayMinutes)
        }
    }

    @Test fun timerWordsInsideANoteCannotStartAClock() {
        val intent = assertIs<BasicVoiceIntent.CreateReminderOrNote>(parse("take a note set timer for 15 minutes"))
        assertEquals("set timer for 15 minutes", intent.title)
    }
}
