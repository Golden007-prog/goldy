use goldy_assistant::{conversation::Memory, *};

#[test]
fn explicit_cues_override_preferences_for_one_reply_only() {
    let examples = [
        ("कृपया अंग्रेज़ी में बताइए", "en-IN"),
        ("इसे अंग्रेज़ी में समझाओ", "en-IN"),
        ("मुझे बांग्ला में जवाब दो", "bn-IN"),
        ("हिन्दी में बताओ कि गति क्या है", "hi-IN"),
        ("হিন্দিতে বলো", "hi-IN"),
        ("দয়া করে এটা ইংরেজিতে বুঝিয়ে বলুন", "en-IN"),
        ("বলুন, চাঁদ কেন উজ্জ্বল? বাংলায় উত্তর দিন", "bn-IN"),
        ("বাংলা ভাষায় বলো", "bn-IN"),
        ("Explain inertia in simple Bangla", "bn-IN"),
        ("Explain in Urdu", "ur-IN"),
        ("Reply in Odia", "od-IN"),
        ("In Telugu please", "te-IN"),
        ("Translate this into English", "en-IN"),
        ("RAM Hindi mein samjhao", "hi-IN"),
        ("यह Bengali में समझाओ", "bn-IN"),
        ("English e bolo", "en-IN"),
        ("What is inertia in Bengali?", "bn-IN"),
        ("Hindi please", "hi-IN"),
        ("Please English", "en-IN"),
    ];
    let mut memory = Memory::default();
    for (command, want) in examples {
        for auto in [true, false] {
            let request = memory.request("owner", command, "ta-IN", auto, false, 0);
            assert_eq!(request.locale, want, "{command}");
            assert!(!request.auto_language);
        }
    }
    assert_eq!(
        memory
            .request("owner", "answer in English", "en-GB", true, false, 0)
            .locale,
        "en-GB"
    );
}

#[test]
fn quoted_and_negated_instructions_cannot_override_a_fixed_language() {
    for q in [
        "How many vowels are in Hindi?",
        "Tell me about Bengali",
        "What is Hindi cinema?",
        "How do I write in Bengali?",
        "What does “reply in Bengali” mean?",
        "What does 'हिंदी में बताओ' mean?",
        "Do not reply in English",
        "हिंदी में मत बोलो",
        "ইংরেজিতে বলো না",
        "In Hindi or in Tamil?",
        "The word বাংলা",
        "Translate from Bengali",
        "Read \x60in Urdu\x60 literally",
    ] {
        let request = Memory::default().request("owner", q, "ta-IN", false, false, 0);
        assert_eq!(request.locale, "ta-IN", "{q}");
        assert!(!request.auto_language);
    }
}

#[test]
fn one_turn_context_is_bounded_and_cannot_be_replayed() {
    let mut memory = Memory::default();
    let q = "Explain inertia in Bengali";
    let request = memory.request("a", q, "en-IN", true, false, 1000);
    memory.remember("a", q, "42", &request, true, 1001);
    let follow = memory.request("a", "Give me an example", "en-IN", true, false, 1200);
    assert_eq!(follow.locale, "bn-IN");
    assert_eq!(follow.previous_turn.as_ref().unwrap().question, q);
    memory.remember("a", q, "Old callback", &request, true, 1201);
    assert!(
        memory
            .request("a", "Why?", "en-IN", true, false, 1202)
            .previous_turn
            .is_none()
    );
    for (owner, when, screen) in [
        ("b", 1500, false),
        ("a", 500, false),
        ("a", 121002, false),
        ("a", 1300, true),
    ] {
        let request = memory.request("a", q, "en-IN", true, false, 1000);
        memory.remember("a", q, "A book at rest.", &request, true, 1001);
        assert!(
            memory
                .request(owner, "Why?", "en-IN", true, screen, when)
                .previous_turn
                .is_none()
        );
    }
}

#[test]
fn privacy_block_and_stop_discard_pending_context() {
    for (q, a) in [
        ("Read my screen", "Example"),
        ("What is this?", "OTP 123456"),
        ("my address", "test"),
        ("show my camera", "view"),
        ("paste from clipboard", "test"),
        ("Goldy stop", "test"),
    ] {
        let mut memory = Memory::default();
        let request = memory.request("a", q, "en-IN", true, false, 1000);
        memory.remember("a", q, a, &request, true, 1001);
        assert!(
            memory
                .request("a", "Why?", "en-IN", true, false, 1200)
                .previous_turn
                .is_none()
        );
    }
    let mut memory = Memory::default();
    let q = "Explain gravity";
    let request = memory.request("a", q, "en-IN", true, false, 0);
    memory.clear();
    memory.remember("a", q, "A force.", &request, true, 10);
    assert!(
        memory
            .request("a", "Give me an example", "en-IN", true, false, 11)
            .previous_turn
            .is_none()
    );
    let request = memory.request("a", q, "en-IN", true, false, 0);
    memory.remember("b", q, "A force.", &request, true, 10);
    assert!(
        memory
            .request("b", "Give me an example", "en-IN", true, false, 11)
            .previous_turn
            .is_none()
    );
}

#[test]
fn five_travel_phrases_are_available_offline_in_all_twelve_translations() {
    assert_eq!(catalog::phrasebooks().len(), 13);
    for book in catalog::phrasebooks() {
        for (index, phrase) in catalog::phrasebooks()[0].phrases.iter().enumerate() {
            assert_eq!(
                catalog::travel_phrase(phrase, book.locale),
                Some(book.phrases[index])
            );
        }
    }
    let response = handle(
        &mut State::new("owner"),
        &Session::typed("owner", 0, 0),
        "How do I say “Where is the bus stop?” in Bengali?",
    );
    assert_eq!(response.kind, Kind::Answer);
    assert_eq!(response.text, "বাস স্টপ কোথায়?");
    assert_eq!(response.language, "bn-IN");
    assert!(response.actions.is_empty());
}
