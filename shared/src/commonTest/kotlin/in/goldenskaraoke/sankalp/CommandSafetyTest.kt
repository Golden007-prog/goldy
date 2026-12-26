package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.BasicActions90kEngine
import `in`.goldenskaraoke.sankalp.brain.BasicVoiceIntent
import `in`.goldenskaraoke.sankalp.brain.CommandSafety
import `in`.goldenskaraoke.sankalp.workflow.WorkflowEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CommandSafetyTest {
    private fun guarded(command: String) {
        assertTrue(CommandSafety.blocksCommand(command), command)
        val intent = assertIs<BasicVoiceIntent.ClickOnScreen>(BasicActions90kEngine.parseBasicIntent(command))
        assertTrue(intent.paymentBlocked, command)
    }

    private fun hidden(context: String, digits: String) {
        val (masked, blocked) = WorkflowEngine.redactSensitiveOtp(context)
        assertTrue(blocked, context)
        assertFalse(masked.contains(digits), context)
        assertTrue(masked.contains("[BLOCKED_OTP]"))
        assertEquals(masked to false, WorkflowEngine.redactSensitiveOtp(masked))
    }

    @Test fun commandsBlockPayBeforeScreenMatching() {
        listOf("tap pay now", "GoLdY, press PaY!", "select PAY ₹ 20", "click on pay").forEach(::guarded)
    }

    @Test fun holdAndLongPressCannotBypassGuard() {
        for (input in listOf("long press Checkout", "hold UPI", "hold CVV")) {
            guarded(input)
            assertTrue((BasicActions90kEngine.parseBasicIntent(input) as BasicVoiceIntent.ClickOnScreen).longPress)
        }
    }

    @Test fun paymentWordsSurviveFormattingAndInvisibleSeparators() {
        listOf("tap p.a.y", "press U-P-I", "click P\u200bIN", "tap p a y", "tap o.t.p").forEach(::guarded)
    }

    @Test fun orderPhrasesStopBeforeConfirmation() {
        listOf("tap place order", "press Place my order", "select Place_order", "hold Confirm order", "tap buy now").forEach(::guarded)
    }

    @Test fun checkoutSplitAndJoinedFormsAreBlocked() {
        listOf("click check out", "hit checkout", "press check-out").forEach(::guarded)
    }

    @Test fun transferAndBankingAppsHaveProtectedButtons() {
        listOf("tap transfer", "tap send money", "tap GPay", "click netbanking", "hold Paytm").forEach(::guarded)
    }

    @Test fun hindiAndBengaliFinancialActionsStop() {
        listOf("भुगतान दबाओ", "टैप पेमेंट", "tap पिन", "পেমেন্ট চাপুন", "click ওটিপি").forEach(::guarded)
    }

    @Test fun southernScriptPaymentControlsStop() {
        listOf("tap பணம் செலுத்து", "press చెల్లించండి", "tap ಪಾವತಿ", "tap പണമടയ്ക്കുക").forEach(::guarded)
    }

    @Test fun punjabiGujaratiAndOdiaPaymentLabelsStop() {
        listOf("tap ਭੁਗਤਾਨ", "click ચુકવણી", "tap ଦେୟ").forEach(::guarded)
    }

    @Test fun protectsSensitiveStepsInEntireUtterance() {
        listOf("open books and then tap pay", "vibrate, press place order", "tap OTP and open focus").forEach(::guarded)
    }

    @Test fun otpIsAbsentFromReturnedIntent() {
        val input = "type my OTP 248615 and send"
        guarded(input)
        assertFalse(BasicActions90kEngine.parseBasicIntent(input).toString().contains("248615"))
    }

    @Test fun typedPasswordCannotAppearInStatusLabel() {
        val input = "write password apricot"
        guarded(input)
        assertFalse(BasicActions90kEngine.parseBasicIntent(input).toString().contains("apricot"))
    }

    @Test fun credentialsAreProtectedEvenWhenTapIsOmitted() {
        listOf("read my OTP", "share security code", "tell me my PIN", "copy CVV").forEach(::guarded)
    }

    @Test fun fieldMetadataUnderstandsCamelCaseAndResourceIds() {
        for (name in listOf("com.example:id/otp_input", "editTextPin", "cardNumber", "securityCode",
            "txtPassword", "otpEditText", "pin_field", "CVV2", "auth_code", "validation_otp_6")) {
            assertTrue(CommandSafety.isSensitiveField(name), name)
        }
    }

    @Test fun fieldsDetectSpokenCodeSynonyms() {
        for (label in listOf("One-time code", "enter one time password", "Verification Code", "UPI PIN", "mPIN", "CVC")) {
            assertTrue(CommandSafety.isSensitiveField(label), label)
        }
    }

    @Test fun regularWordsDoNotContainPrivateCodes() {
        listOf("shopping", "Pinterest", "spin", "payroll", "notepad", "front page", "shipping address").forEach {
            assertFalse(CommandSafety.isSensitiveLabel(it), it)
        }
    }

    @Test fun genericSearchTapStillAllowed() {
        val action = assertIs<BasicVoiceIntent.ClickOnScreen>(BasicActions90kEngine.parseBasicIntent("tap Search"))
        assertFalse(action.paymentBlocked)
        assertTrue(WorkflowEngine.shouldAllowAutoTap(null, "My library", "Search", 0.9))
    }

    @Test fun openingPaymentAppIsDifferentFromApprovingPayment() {
        for (name in listOf("Google Pay", "Paytm", "PhonePe", "1Password")) {
            assertFalse(CommandSafety.blocksCommand("open $name"))
            assertIs<BasicVoiceIntent.OpenApp>(BasicActions90kEngine.parseBasicIntent("open $name"))
        }
    }

    @Test fun offlineCalculatorsAreUnaffected() {
        for (s in listOf("emi for 5,00,000 at 9% for 5 years", "saved 500 rupees", "skipped coffee 250",
            "how much have I saved", "split 2400 among 4 with 10% tip", "add task shopping")) {
            assertFalse(CommandSafety.blocksCommand(s), s)
        }
    }

    @Test fun paymentScreenRejectsGenericContinue() {
        for (screen in listOf("Complete your payment", "Card number", "UPI", "PhonePe", "Pay", "Place Order")) {
            assertFalse(WorkflowEngine.shouldAllowAutoTap(null, screen, "Continue", 1.0), screen)
        }
    }

    @Test fun rejectNonFiniteOrOutOfRangeConfidence() {
        listOf(Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 1.1, 0.899, -1.0).forEach {
            assertFalse(WorkflowEngine.shouldAllowAutoTap(null, "Library", "Sort", it))
        }
    }

    @Test fun allShortBankCodesAreRedacted() {
        for (size in 4..8) {
            val digits = "02345678".take(size)
            hidden("Your bank code is $digits", digits)
        }
    }

    @Test fun speechSplitDigitsDisappearTogether() {
        hidden("Verification code 3 7 1 4 2 0.", "3 7 1")
        hidden("OTP 543‑287", "543")
        hidden("OTP 12\u200B34\u200B56", "34")
    }

    @Test fun nativeDecimalDigitsAreMasked() {
        hidden("ओटीपी १२३४५६", "१२३४५६")
        hidden("ওটিপি ৯৮৭৬৫৪", "৯৮৭৬৫৪")
        hidden("PIN ௧௨௩௪", "௧௨௩௪")
    }

    @Test fun bareClipboardCodeIsNotSpoken() {
        hidden("7461", "7461")
        hidden(" 00 12 45 ", "00")
    }

    @Test fun creditCardCodeCanHaveThreeDigits() = hidden("CVV 987", "987")

    @Test fun codeWithoutWhitespaceIsMasked() = hidden("OTP456789", "456789")

    @Test fun repeatedCodesAreAllSuppressed() {
        val text = "Bank code 5555 and new code 123456"
        assertEquals("Bank code [BLOCKED_OTP] and new code [BLOCKED_OTP]", CommandSafety.redactOtp(text).first)
    }

    @Test fun financialCodeContextCanFollowTheDigits() = hidden("4829 is your verification code.", "4829")

    @Test fun redactionPrecedesClipping() {
        val input = "939492" + " please note".repeat(40) + " OTP"
        assertFalse(CommandSafety.redactOtp(input).first.take(50).contains("939492"))
    }

    @Test fun ordinaryAmountsAreNotSensitiveByLengthAlone() {
        for (s in listOf("", "Meeting at 12:15", "I saved 12000 rupees", "A23", "9876543210", "Read 4000 pages")) {
            assertEquals(s to false, CommandSafety.redactOtp(s), s)
        }
    }

    @Test fun emergencyShortCodesAlwaysRequireManualDialling() {
        for (code in listOf("100", "101", "102", "108", "112", "911")) {
            val call = assertIs<BasicVoiceIntent.PlaceCall>(BasicActions90kEngine.parseBasicIntent("call $code"))
            assertTrue(CommandSafety.isEmergencyNumber(call.target), code)
        }
    }

    @Test fun emergencyHandlesCountryCodeAndPunctuation() {
        for (code in listOf("1 1 2", "+91-108", "0 100", "tel:911", "(112)", "112,48", "100;50")) {
            assertTrue(CommandSafety.isEmergencyNumber(code), code)
        }
    }

    @Test fun emergencyUsesNativeDecimalDigits() {
        listOf("११२", "১০০", "೧೦೮", "૯૧૧").forEach { assertTrue(CommandSafety.isEmergencyNumber(it), it) }
    }

    @Test fun commonContactNumbersAreNotEmergencyShortcodes() {
        listOf("1120001234", "8888888911", "+919876543210", "Ma", "").forEach {
            assertFalse(CommandSafety.isEmergencyNumber(it), it)
        }
    }
}
