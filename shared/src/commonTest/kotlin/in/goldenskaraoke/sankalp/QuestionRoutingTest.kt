package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.EverydaySpeech
import `in`.goldenskaraoke.sankalp.brain.LocalCommands
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuestionRoutingTest {
    private fun parse(text: String) = BasicActions90kEngine.parseBasicIntent(EverydaySpeech.canonical(text))
    private fun local(text: String) = LocalCommands.handle(EverydaySpeech.canonical(text),
        { null }) { error("Unexpected phone action in $text") }

    private fun assistant(vararg phrases: String) {
        for (text in phrases) {
            assertEquals(text, EverydaySpeech.canonical(text), text)
            assertNull(local(text), text)
            assertNull(parse(text), text)
        }
    }

    @Test fun abstractSubjectsAreNotObjectsInFrontOfTheCamera() {
        assistant("what is gravity", "what is a battery", "what is a camera", "what is storage",
            "what is this equation?", "What is this word", "Hey Goldy, what is this topic about?",
            "How do I use this formula?", "how to use this function in Python",
            "What do you see in a dream?", "I can’t understand photosynthesis",
            "How can I focus when studying?")
    }

    @Test fun definitionDoesNotReadTheClipboardOrOpenSettings() {
        assistant("What is Bluetooth?", "What is Wi-Fi?", "Tell me about battery saver",
            "does airplane mode save battery", "why is battery percentage low",
            "how much battery does a camera use", "what does free storage mean",
            "how can I read clipboard on Android", "how do I improve wifi",
            "what is the purpose of a hotspot", "Explain NFC to a child")
    }

    @Test fun howToQuestionsAreNotCommands() {
        assistant("How do I turn on torch?", "Why is the torch on?", "How does light on water scatter?",
            "How do I increase volume?", "Why is my phone quieter than my laptop?",
            "why won't the next video play", "why is scrolling the next page hard",
            "What is a flashlight on a phone used for?", "Don't turn on flashlight",
            "Do not open Wi-Fi settings", "never turn off torch")
    }

    @Test fun naturalHindiAndBengaliQuestionsRetainTheOriginalWords() {
        assistant("हे गोल्डी, गुरुत्वाकर्षण क्या है?", "कैमरा क्या है?", "क्या है ये समीकरण?",
            "Bluetooth क्या है?", "WiFi काम क्यों नहीं करता?", "ये शब्द क्या है?",
            "बैटरी कैसे काम करती है?", "kya hai ye formula", "ye kya hai maths mein",
            "bluetooth kya hai", "wifi kaise kaam karta hai", "ক্যামেরা কী?",
            "হে গোল্ডি, মাধ্যাকর্ষণ কী?", "কি দেখছো স্বপ্নে?", "Bluetooth কী?", "WiFi কেন চলে না?",
            "পড়ার সময় কীভাবে মন দেব?", "এই শব্দটার মানে কী?")
    }

    @Test fun conjunctiveQuestionsDoNotBecomeUnsupportedMacros() {
        assistant("What is gravity and why does it matter?", "Compare Wi-Fi and Bluetooth",
            "What is the difference between Wi-Fi and Bluetooth?", "What is gravity, in simple terms?",
            "Hi Goldy, how can I save money and stay focused?", "गुरुत्वाकर्षण क्या है, उदाहरण दो",
            "WiFi और Bluetooth में क्या अंतर है, विस्तार से बताओ", "বৃষ্টি কেন হয়, সহজ করে বলো")
    }

    @Test fun exactDeviceStatusQuestionsStillReadTheDevice() {
        val expected = mapOf(
            "what is my battery percentage" to "battery", "battery percentage" to "battery",
            "how much battery is left" to "battery", "How much storage is left?" to "storage",
            "how much RAM is free" to "memory", "What is my Wi-Fi status?" to "network",
            "am I online" to "network", "what is in my clipboard" to "clipboard",
            "क्या समय हुआ है" to "time", "What time it is" to "time", "আজ কত তারিখ" to "date"
        )
        for ((text, metric) in expected) assertEquals(BasicVoiceIntent.ReadDeviceStatus(metric), parse(text), text)
        assertContains(assertIs<BasicVoiceIntent.InstantMathOrConvert>(
            parse("what is the time in London")).answerText, "London")
    }

    @Test fun directVisualRequestsStillHaveAVisualSubject() {
        for (text in listOf("what is this", "what is this product called", "how do I use this device",
            "what is this medicine and how to use it", "what do you see in front of me",
            "क्या दिख रहा है", "क्या है ये", "কি দেখছো", "কী দেখতে পাচ্ছ",
            "open camera and explain this equation", "scan this page", "read this label with the camera")) {
            assertNull(local(text), text)
            assertEquals("goldy_vision", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse(text), text).op, text)
        }
        assertEquals("native_camera", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse("open camera")).op)
        assertEquals("read_screen", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(parse("read this page")).mode)
        assertEquals("explain_sentence", assertIs<BasicVoiceIntent.ScreenReadOrExplain>(
            parse("I can't understand this sentence The wind blew cold.")).mode)
    }

    @Test fun directPhoneVerbsAndPoliteRequestsKeepTheirActions() {
        assertEquals("torch_on", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse("please turn the torch on")).op)
        assertEquals("torch_off", assertIs<BasicVoiceIntent.HardwareCameraTorch>(parse("switch my torch off")).op)
        assertEquals("wifi", assertIs<BasicVoiceIntent.OpenSettingsPanel>(parse("Can you open Wi-Fi settings?")).panel)
        assertEquals("dnd", assertIs<BasicVoiceIntent.OpenSettingsPanel>(parse("do not disturb")).panel)
        assertEquals("scroll_down", assertIs<BasicVoiceIntent.GestureMove>(parse("scroll down")).direction)
        assertEquals("volume_up", assertIs<BasicVoiceIntent.AudioMediaControl>(parse("increase volume")).op)
        assertIs<BasicVoiceIntent.NavigateMaps>(parse("How to go to Kolkata"))
        assertIs<BasicVoiceIntent.TypeText>(parse("type How do I turn on torch?"))
        assertIs<BasicVoiceIntent.CreateReminderOrNote>(parse("note why is the torch on"))
        assertIs<BasicVoiceIntent.WebOrStoreSearch>(parse("search for how to turn on torch"))
    }

    @Test fun legitimateQuestionsInMacrosArePreflightedBeforeMutation() {
        val calls = mutableListOf<String>()
        val response = LocalCommands.handle("how much water today and then open focus", {
            calls += it
            "Two glasses"
        }) { action ->
            calls += assertIs<BasicVoiceIntent.InAppControl>(action).routeOrOp
            "Opened"
        }
        assertEquals(listOf("how much water today", "life:focus"), calls)
        assertEquals("Two glasses Opened", response)
        assertEquals(LocalCommands.UNSUPPORTED, local("How do I focus and then open camera"))
        assertEquals(LocalCommands.UNSUPPORTED, local("open focus and why is Wi-Fi slow"))
    }

    @Test fun safetyAndStopStillPrecedeConversationalFallback() {
        for (text in listOf("what is gravity and tap Pay", "explain this equation, type OTP 123456",
            "What is this product and click checkout", "What is Wi-Fi and enter PIN")) {
            assertEquals(LocalCommands.BLOCKED, local(text))
            assertTrue(assertIs<BasicVoiceIntent.ClickOnScreen>(parse(text)).paymentBlocked)
        }
        assertEquals("__STOP__", local("What is gravity and stop"))
        assertEquals(BasicVoiceIntent.EmergencyStop, parse("Goldy stop, what is this product?"))
        assertFalse(parse("why would I turn on torch?") is BasicVoiceIntent.HardwareCameraTorch)
    }
}
