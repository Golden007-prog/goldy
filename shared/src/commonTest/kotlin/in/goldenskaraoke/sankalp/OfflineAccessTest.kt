package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.model.LanguageAndVoiceCatalog
import `in`.goldenskaraoke.sankalp.ui.EmergencyCard
import `in`.goldenskaraoke.sankalp.ui.TravelPhrases
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OfflineAccessTest {
    @Test fun shortCodesAreExplicit() =
        assertEquals(listOf("112", "108", "100"), EmergencyCard.numbers.map { it.second })

    @Test fun emergencyProfileIsScoped() = assertNotEquals(EmergencyCard.key("first"), EmergencyCard.key("second"))
    @Test fun noAnonymousProfile() = assertNull(EmergencyCard.key("   "))
    @Test fun emptyCardErasesLocalPreference() = assertEquals("", EmergencyCard.encode(" ", ""))
    @Test fun bloodTypeOnly() = assertEquals("AB-|", EmergencyCard.encode(" ab− ", ""))
    @Test fun contactOnly() = assertEquals("|+12025550123", EmergencyCard.encode("", "+1 (202) 555-0123"))
    @Test fun invalidRhRejected() = assertNull(EmergencyCard.encode("B?", ""))
    @Test fun bloodTypeMustBeComplete() = assertNull(EmergencyCard.blood("A"))
    @Test fun nativePhoneDigits() = assertEquals("2025550123", EmergencyCard.number("२०२५५५०१२३"))
    @Test fun pausesAndServiceCodesRejected() {
        listOf("5550123,112", "5550123;112", "*21*5550123#", "5550123|112", "tel:5550123", "555+0123").forEach {
            assertNull(EmergencyCard.number(it))
        }
    }
    @Test fun shortCodesCannotReplaceContact() {
        listOf("112", "0000112", "0091108").forEach { assertNull(EmergencyCard.number(it)) }
    }
    @Test fun phoneLengthLimited() = assertNull(EmergencyCard.number("1".repeat(16)))
    @Test fun invalidStoredValueNeverDials() = assertEquals("" to "", EmergencyCard.decode("A+|112"))
    @Test fun validCardSurvivesRoundtrip() {
        val encoded = EmergencyCard.encode("O+", "+1 202 555 0123")
        assertEquals("O+" to "+12025550123", EmergencyCard.decode(encoded.orEmpty()))
    }

    @Test fun allLanguagesHaveCompletePhraseSets() {
        assertEquals(12, TravelPhrases.translations.size)
        assertEquals(5, TravelPhrases.prompts.size)
        TravelPhrases.translations.forEach { (locale, phrases) ->
            assertEquals(locale, LanguageAndVoiceCatalog.findLanguage(locale).id)
            assertEquals(TravelPhrases.prompts.size, phrases.distinct().size)
            assertTrue(phrases.all { text -> text.any { it.code > 127 } })
        }
    }
    @Test fun odiaCodeAliases() = assertEquals("od-IN", TravelPhrases.choose("or-IN"))
    @Test fun regionalChoiceMapsToParentLanguage() = assertEquals("bn-IN", TravelPhrases.choose("bn-IN-kolkata"))
    @Test fun unsupportedLocaleUsesHindi() = assertEquals("hi-IN", TravelPhrases.choose("unknown"))
    @Test fun urduReadsRightToLeft() = assertTrue(LanguageAndVoiceCatalog.findLanguage(TravelPhrases.choose("ur-IN")).isRtl)
}
