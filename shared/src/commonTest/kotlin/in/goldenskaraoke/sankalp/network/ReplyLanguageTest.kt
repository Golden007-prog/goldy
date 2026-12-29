package `in`.goldenskaraoke.sankalp.network

import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReplyLanguageTest {
    private val memory = FollowUpMemory()

    private fun ask(question: String, selected: String = "ta-IN", auto: Boolean = true) =
        memory.request("local", question, selected, auto, screen = false)

    @Test fun explicitOutputBeatsTheSelectedLocaleWithoutChangingIt() {
        val requests = mapOf(
            "कृपया अंग्रेज़ी में बताइए" to "en-IN",
            "इसे अंग्रेज़ी में समझाओ" to "en-IN",
            "मुझे बांग्ला में जवाब दो" to "bn-IN",
            "हिन्दी में बताओ कि गति क्या है" to "hi-IN",
            "হিন্দিতে বলো" to "hi-IN",
            "দয়া করে এটা ইংরেজিতে বুঝিয়ে বলুন" to "en-IN",
            "বলুন, চাঁদ কেন উজ্জ্বল? বাংলায় উত্তর দিন" to "bn-IN",
            "বাংলা ভাষায় বলো" to "bn-IN",
            "Explain inertia in simple Bangla" to "bn-IN",
            "Explain in Urdu" to "ur-IN",
            "Reply in Odia" to "od-IN",
            "In Telugu please" to "te-IN",
            "Translate this into English" to "en-IN",
            "RAM Hindi mein samjhao" to "hi-IN",
            "यह Bengali में समझाओ" to "bn-IN",
            "English e bolo" to "en-IN",
            "What is inertia in Bengali?" to "bn-IN",
            "Hindi please" to "hi-IN",
            "Please English" to "en-IN"
        )
        for ((question, expected) in requests) {
            for (auto in listOf(true, false)) {
                val choice = ask(question, auto = auto)
                assertEquals(expected, choice.locale, question)
                assertFalse(choice.autoLanguage, question)
            }
        }
        assertEquals("en-GB", ask("answer in English", "en-GB").locale)
        assertEquals("ta-IN", ask("What is gravity?", auto = false).locale)
    }

    @Test fun languageTopicsQuotesNegationAndAmbiguousTargetsDontRequestASwitch() {
        for (question in listOf(
            "How many vowels are in Hindi?", "Tell me about Bengali", "What is Hindi cinema?",
            "How do I write in Bengali?", "What does “reply in Bengali” mean?", "What does 'हिंदी में बताओ' mean?",
            "Do not reply in English", "हिंदी में मत बोलो", "ইংরেজিতে বলো না", "In Hindi or in Tamil?",
            "The word বাংলা", "Translate from Bengali", "Read `in Urdu` literally"
        )) {
            assertNull(ReplyLanguage.inspect(question).target, question)
            assertEquals(AnswerRequest("ta-IN", false, null), ask(question, auto = false), question)
        }
    }

    @Test fun languageOnlyAndMixedFollowUpsReuseJustOneEligibleTurn() {
        for (change in listOf(
            "in English", "বাংলায় বোঝাও", "हिंदी में", "এটা ইংরেজিতে বলো", "Hindi me samjhao",
            "একটা example দাও", "আরও একটা উদাহরণ দিন", "আরেকটা example দাও", "एक और example दो", "ek aur example do",
            "इसे simple बनाओ", "এটা simple করে বলুন"
        )) {
            memory.remember("local", "Explain inertia", Conversation.local("Objects resist a change in motion."))
            val previous = assertNotNull(ask(change).previousTurn, change)
            assertEquals(setOf("question", "answer"), previous.keys)
            assertEquals("Explain inertia", previous["question"]!!.jsonPrimitive.content)
            assertEquals("Objects resist a change in motion.", previous["answer"]!!.jsonPrimitive.content)
        }
        assertNull(ask("Explain gravity in Hindi").previousTurn)
    }

    @Test fun aShortCueRetainsAnExplicitChoiceAcrossANumberAndThroughTheNextReply() {
        val q = "বাংলায় বলো"
        val first = ask(q)
        memory.remember("local", q, Conversation.local("42"), first)
        val next = ask("Why?")
        assertEquals("bn-IN", next.locale)
        assertFalse(next.autoLanguage)
        memory.remember("local", "Why?", Conversation.local("একটি সাধারণ উদাহরণ।"), next)
        val shorter = ask("Make it simpler")
        assertEquals("bn-IN", shorter.locale)
        assertEquals("Why?", shorter.previousTurn?.get("question")?.jsonPrimitive?.content)
        assertEquals("hi-IN", ask("हिंदी में बताओ").locale)
        assertEquals("gu-IN", ask("shorter", "gu-IN", false).locale)
    }

    @Test fun scriptOfAPriorAnswerHelpsBriefPromptsButNotAnUnrelatedQuestion() {
        for ((text, lang) in mapOf(
            "This is an example." to "en-IN",
            "यह एक उदाहरण है।" to "hi-IN", "এটি একটি উদাহরণ।" to "bn-IN", "ഇത് ഒരു ഉദാഹരണമാണ്." to "ml-IN",
            "এখানে ‘reply in Hindi’ লেখা আছে। এটি কেবল একটি উদাহরণ।" to "bn-IN"
        )) {
            memory.remember("local", "Explain gravity", Conversation.local(text))
            val askAgain = ask("Give me another example")
            assertEquals(lang, askAgain.locale, text)
            assertFalse(askAgain.autoLanguage)
            assertNull(ask("Which planets have rings?").previousTurn)
            assertEquals("ta-IN", ask("Why?").locale)
        }
        val abbreviation = ask("RAM?", selected = "bn-IN")
        assertEquals("bn-IN", abbreviation.locale)
        assertFalse(abbreviation.autoLanguage)
    }

    @Test fun normalAutoModeStillRecognizesIndependentLanguagesAndHinglish() {
        for (q in listOf("What is RAM?", "RAM aur storage mein kya farak hai?",
            "একটা উদাহরণ দাও", "একটা example দাও", "एक और example दो", "Answer in Hinglish")) {
            val choice = ask(q, "bn-IN")
            assertTrue(choice.autoLanguage, q)
            assertEquals("bn-IN", choice.locale)
            assertFalse(ask(q, "bn-IN", auto = false).autoLanguage)
        }
    }

    @Test fun privateContentNeverTravelsWithNewLanguageFollowUps() {
        for (sensitive in listOf("এটা আমার স্ক্রিন", "यह स्क्रीन", "পাসওয়ার্ড", "पासकोड", "ওটিপি ১২৩৪",
            "OTP 4321", "पिन ३४५६", "टैप भुगतान", "পেমেন্ট", "clipboard", "3\u200B434")) {
            for (answer in listOf(true, false)) {
                memory.remember("local", if (answer) "Why?" else sensitive,
                    Conversation.local(if (answer) sensitive else "A permitted reply."))
                assertNull(ask("বাংলায় বলো").previousTurn, sensitive)
            }
            memory.remember("local", "What is sound?", Conversation.local("Air moves."))
            assertNull(ask("Explain it in Hindi. $sensitive").previousTurn, sensitive)
        }
    }

    @Test fun accountExpiryClearAndScreenReadsDropLanguageWithTheirContext() {
        var now = 1L
        val m = FollowUpMemory { now }
        fun remember() = m.remember("a", "In Hindi", Conversation.local("42"), AnswerRequest("hi-IN", false, null))
        fun next(owner: String = "a", screen: Boolean = false) = m.request(owner, "Why?", "en-IN", true, screen)
        val empty = AnswerRequest("en-IN", false, null)
        remember()
        assertEquals(empty, next("b"))
        assertEquals(empty, next())
        remember()
        now += 120001L
        assertEquals(empty, next())
        remember()
        assertEquals(empty, next(screen = true))
        assertEquals(empty, next())
        remember()
        m.clear()
        assertEquals(empty, next())
    }

    @Test fun handlesBoundariesCombiningMarksAndQuotedLanguageNames() {
        assertEquals("hi", ReplyLanguage.inspect("Could you please tell me in simple Hindi?").target)
        assertEquals("bn", ReplyLanguage.inspect("বাংলায় বলুন").target)
        assertEquals("en", ReplyLanguage.inspect("अंग्रेज़ी भाषा में बताओ").target)
        assertNull(ReplyLanguage.inspect("Don't explain this in English.").target)
        assertNull(ReplyLanguage.inspect("“In Hindi” or “in English”").target)
        assertNull(ReplyLanguage.inspect("Explain this in Hindi or in Bengali.").target)
        assertNull(ReplyLanguage.inspect("Explain in Hindistan").target)
        assertTrue(ReplyLanguage.inspect("RAM-12?!").ambiguous)
        assertFalse(ReplyLanguage.inspect("RAM-123").ambiguous)
    }

    @Test fun contextCannotRetainHiddenMarksOrSeparatedDigits() {
        val m = FollowUpMemory { 1L }
        for (privateText in listOf("A 1.2-3 4", "क १-२.३ ४", "৩.৪ - ৫ ৬", "a\u200Db", "a\uDB40\uDC01b")) {
            m.remember("local", privateText, Conversation.local("A permitted reply."))
            assertNull(m.previous("local", "Why?"))
            m.remember("local", "What about sound?", Conversation.local(privateText))
            assertNull(m.previous("local", "Why?"))
        }
        m.remember("local", "What is sound?", Conversation.local("Air moves."))
        assertNull(m.previous("local", "Which cities are large?"))
    }
}
