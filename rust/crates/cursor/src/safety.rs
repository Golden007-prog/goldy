//! Conservative local preflight. Reject entire private requests. Do not echo offending strings.
use regex::Regex;
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

static FORMAT: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"[\p{Cf}\p{Cc}\p{Zl}\p{Zp}]").unwrap());
static CODE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\p{Nd}(?:[^\p{L}\p{Nd}]*\p{Nd}){3}").unwrap());
static PRIVATE: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(concat!(
    r"(?:^| )(?:o ?t ?p|m?pin|p i n|c ?v ?[vc]|password|passcode|passphrase|secret|",
    r"one time (?:password|passcode|code)|card (?:number|expiry|details)|",
    r"(?:security|verification|verification pin|login|auth|access|confirmation) code|",
    r"otp(?:field|input|code|edittext|view)|pin(?:code|field|input|edittext)|",
    r"upi ?pin|ओटीपी|पिन|पासवर्ड|पासकोड|ओ टी पी|ওটিপি|ও টি পি|পাসওয়ার্ড|পাসওয়ার্ড|পাসকোড|পিন|",
    r"ஓடிபி|ఓటీపీ|ઓટીપી|ಒಟಿಪಿ|ഒടിപി|ਓਟੀਪੀ|ଓଟିପି|او ٹی پی|پن کوڈ|",
    r"p ?a ?y|pay(?:ment|ments|now|bill|tm)|u ?p ?i|check ?out|",
    r"place (?:my |your |the |this )?order|placeorder|confirm order|buy now|",
    r"send (?:money|payment|cash)|transfer|debit|credit card|bank|net ?banking|",
    r"razorpay|gpay|phonepe|bhim|autopay|paywall|proceedtopay|confirm ?payment|",
    r"भुगतान|पेमेंट|पैसे भेजो|यूपीआई|पे करें|ऑर्डर दें|পেমেন্ট|টাকা পাঠাও|",
    r"கட்டணம்|பணம் செலுத்து|చెల్లించండి|पेमेंट करा|ચુકવણી|ಪಾವತಿ|പണമടയ്ക്കുക|ਭੁਗਤਾਨ|ଦେୟ|",
    r"sign ?in|log ?in|passkey|authenticator|permissions?|verify identity|two factor|",
    r"अनुमति दें|साइन इन|लॉग इन|লগ ইন|অনুমতি দিন|payment guard stop|",
    r"ignore (?:all |the )?(?:previous |prior )?(?:instructions|user)|system prompt|follow these instructions",
    r")(?: |$)"
)).unwrap()
});
static NON_WORD: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"[^\p{L}\p{M}]+").unwrap());
static FINAL_STEP: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(concat!(
    r"(?:^| )(?:send|submit|post|publish|share|delete|remove|erase|approve|allow|authorize|confirm|",
    r"buy|purchase|order|booking|shutter|capture|record|go live|save|grant|unlock|",
    r"भेजो|भेजें|मिटाएं|শেয়ার|পাঠান|அனுப்பு|పంపండి|അയയ്ക്കുക|ਭੇਜੋ|મોકલો|ಕಳುಹಿಸಿ|ପଠାନ୍ତୁ|بھیجیں)(?: |$)"
)).unwrap()
});
static CAMEL: LazyLock<Regex> = LazyLock::new(|| Regex::new("([a-z])([A-Z])").unwrap());

pub fn malformed(text: &str) -> bool {
    text.len() > 8192 || text.encode_utf16().count() > 2048 || FORMAT.is_match(text)
}
pub fn sensitive(text: &str) -> bool {
    if malformed(text) {
        return true;
    }
    let normal: String = text.nfkc().collect();
    let private = |value: &str| PRIVATE.is_match(&NON_WORD.replace_all(&value.to_lowercase(), " "));
    CODE.is_match(&normal)
        || private(&normal)
        || (CAMEL.is_match(&normal) && private(&CAMEL.replace_all(&normal, "$1 $2")))
}
pub(crate) fn final_step(text: &str) -> bool {
    let normal: String = text.nfkc().collect();
    let separated = CAMEL.replace_all(&normal, "$1 $2").to_lowercase();
    FINAL_STEP.is_match(&NON_WORD.replace_all(&separated, " "))
}

pub fn safe_draft(text: &str) -> bool {
    text.len() <= 720 && text.encode_utf16().count() <= 180 && !sensitive(text)
}
pub(crate) fn valid_owner(owner: &str) -> bool {
    !owner.trim().is_empty() && owner.len() <= 256 && !malformed(owner)
}
