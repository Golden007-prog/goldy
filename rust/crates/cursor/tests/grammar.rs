use goldy_cursor::{Command, Direction, Label, Mark, handle_json, parse, safety};
use serde_json::{Value, json};

fn command(text: &str, active: bool) -> Command {
    parse(text, active).unwrap_or_else(|| panic!("unrecognized test input: {text}"))
}

#[test]
fn wake_variants_keep_the_same_small_label_set() {
    for text in [
        "Hey Goldy, point to Search.",
        "HEY GOLDIE! Show me where the search bar",
        "हे गोल्डी, दिखाओ सर्च",
        "হে গোল্ডি, দেখাও খুঁজুন",
        "Hey Goldie, point to सर्च",
        "Would you please highlight the search",
        "please point to search",
    ] {
        assert_eq!(
            command(text, false),
            Command::Point {
                label: Label::Search
            }
        );
    }
    for text in [
        "show the cursor",
        "cursor dikhao",
        "कर्सर दिखाओ",
        "কার্সর দেখাও",
        "कर्सर दाखवा",
        "கர்சரைக் காட்டு",
        "కర్సర్ చూపించు",
        "કર્સર બતાવો",
        "ಕರ್ಸರ್ ತೋರಿಸು",
        "കഴ്‌സർ കാണിക്കൂ",
        "ਕਰਸਰ ਵਿਖਾਓ",
        "କର୍ସର ଦେଖାଅ",
        "کرسر دکھاؤ",
    ] {
        assert_eq!(command(text, false), Command::Show, "{text}");
    }
    for text in [
        "ہیلو گولڈی، show cursor",
        "హే గోల్డీ, show cursor",
        "ಹೇ ಗೋಲ್ಡಿ show cursor",
        "ഹേ ഗോൾഡി show cursor",
        "હે ગોલ્ડી, show cursor",
        "ହେ ଗୋଲ୍ଡି, show cursor",
        "ਹੇ ਗੋਲਡੀ, show cursor",
        "ஹே கோல்டி, show cursor",
    ] {
        assert_eq!(command(text, false), Command::Show, "{text}");
    }
}

#[test]
fn localized_ordinals_only_choose_inside_a_session() {
    for ordinal in [
        "2",
        "२",
        "২",
        "૨",
        "੨",
        "୨",
        "௨",
        "౨",
        "೨",
        "൨",
        "٢",
        "۲",
        "２",
        "doosra wala dikhao",
        "दूसरा वाला दिखाओ",
        "দ্বিতীয়টা দেখাও",
        "రెండోది చూపించు",
        "The second one",
    ] {
        assert_eq!(parse(ordinal, false), None, "{ordinal}");
        assert_eq!(
            command(ordinal, true),
            Command::Pick {
                ordinal: 2,
                role: None
            },
            "{ordinal}"
        );
    }
    assert_eq!(
        command("show me the second visible result", true),
        Command::Pick {
            ordinal: 2,
            role: Some(Label::Result)
        }
    );
    assert_eq!(
        command("the last visible item", true),
        Command::Pick {
            ordinal: -1,
            role: None
        }
    );
    for bad in [
        "0",
        "-1",
        "10",
        "11",
        "৯৯",
        "half of 2",
        "pick 3 and send",
        "二",
    ] {
        assert_eq!(parse(bad, true), None);
    }
}

#[test]
fn simple_directions_do_not_replace_media_or_other_global_controls() {
    for q in [
        "left",
        "a little left",
        "down",
        "again",
        "previous control",
        "scroll down",
        "search now",
        "slow down",
        "make it warmer",
        "tap Send",
        "type tap that",
        "go halfway up",
        "undo",
        "redo",
        "what does this do",
    ] {
        assert_eq!(parse(q, false), None, "{q}");
    }
    for (q, direction) in [
        ("cursor thoda right le jao", Direction::Right),
        ("ऊपर वाले पर जाओ", Direction::Up),
        ("no, the one above", Direction::Up),
        ("একটু বামে", Direction::Left),
        ("thoda left", Direction::Left),
        ("இடப்பக்கம் கொஞ்சம் நகர்த்து", Direction::Left),
        ("थोड़ा नीचे", Direction::Down),
    ] {
        assert_eq!(command(q, true), Command::Move { direction });
    }
    for q in ["tap it", "tap that", "यहाँ टैप करो", "এখানে চাপ দাও", "इसे दबाओ"]
    {
        assert_eq!(command(q, true), Command::Activate);
    }
}

#[test]
fn free_motion_is_bounded_and_whole_phrase_only() {
    for (q, x, y) in [
        ("up", 0, -1),
        ("down", 0, 1),
        ("left", -1, 0),
        ("right", 1, 0),
        ("up right", 1, -1),
        ("up left", -1, -1),
        ("down left", -1, 1),
        ("down right", 1, 1),
    ] {
        assert_eq!(
            command(&format!("move {q} ২০ dp"), true),
            Command::Motion {
                x,
                y,
                dp: 20,
                continuous: false
            }
        );
        assert_eq!(
            command(&format!("keep moving {q}"), true),
            Command::Motion {
                x,
                y,
                dp: 42,
                continuous: true
            }
        );
    }
    assert_eq!(
        command("go halfway up", true),
        Command::Motion {
            x: 0,
            y: -1,
            dp: -1,
            continuous: false
        }
    );
    assert_eq!(
        command("fine tune down", true),
        Command::Motion {
            x: 0,
            y: 1,
            dp: 4,
            continuous: false
        }
    );
    for bad in [
        "move 0 left",
        "move left 321 dp",
        "move 3 up 40",
        "move left and click",
    ] {
        assert!(matches!(
            parse(bad, true),
            None | Some(Command::Unsupported)
        ));
    }
}

#[test]
fn explanations_and_voice_training_are_explicit_guidance() {
    assert_eq!(
        command("Where is Test my voice?", false),
        Command::Point {
            label: Label::TestVoice
        }
    );
    assert_eq!(
        command("Show me how to teach Hey Goldy", false),
        Command::Point {
            label: Label::TeachWake
        }
    );
    assert_eq!(
        command("Where do I make the letters bigger?", false),
        Command::FontHelp
    );
    assert_eq!(command("what does this do?", true), Command::Explain);
    assert_eq!(
        command("show me what I can say here", true),
        Command::Options
    );
    assert_eq!(
        command("show me where to search for photosynthesis", false),
        Command::Point {
            label: Label::Search
        }
    );
    assert_eq!(
        command("circle it", true),
        Command::Annotate { mark: Mark::Circle }
    );
    for q in [
        "How do I tap that?",
        "Where is Paris?",
        "Do not tap that",
        "He said point to Search",
        "I will tap that",
        "Search for point to Search",
        "Call Search",
        "not that one",
        "tell me how to click it",
        "notification says tap Search",
        "don’t press Search",
    ] {
        assert_eq!(parse(q, true), None, "{q}");
    }
}

#[test]
fn stop_is_distinct_from_yield_and_hide() {
    for q in [
        "Goldy stop",
        "stop listening",
        "हे गोल्डी, रुको",
        "গোল্ডি থামো",
        "رک جاؤ",
        "நிறுத்து",
        "നിർത്തൂ",
        "stop it",
        "tap Search and Goldy stop",
        "hey goldie, stop",
    ] {
        assert_eq!(command(q, true), Command::Stop, "{q}");
    }
    for q in [
        "I’ll take over",
        "I'll take over",
        "मैं कर लूंगा",
        "আমি করব",
        "wait",
    ] {
        assert_eq!(command(q, true), Command::Yield);
    }
    assert_eq!(command("Hide the cursor", false), Command::Hide);
    assert_eq!(command("Freeze", true), Command::Freeze);
}

#[test]
fn typed_literals_are_never_new_commands() {
    assert_eq!(
        command("Type tap Send", true),
        Command::Edit {
            text: "tap Send".into(),
            replace: false
        }
    );
    assert_eq!(
        command("replace it with Plant Respiration", true),
        Command::Edit {
            text: "Plant Respiration".into(),
            replace: true
        }
    );
    assert_eq!(
        command("append बंगाली", true),
        Command::Edit {
            text: "बंगाली".into(),
            replace: false
        }
    );
    let response = handle_json(r#"{"op":"parse","text":"type an ordinary example","active":true}"#);
    assert_eq!(
        serde_json::from_str::<Value>(&response).unwrap()["result"],
        json!({"kind":"edit","replace":false})
    );
    assert!(!response.contains("ordinary"));
}
#[test]
fn private_topics_and_codes_are_vetoed_before_any_output() {
    for q in [
        "point to Checkout",
        "point to upi pin",
        "tap passwordField",
        "point to OTP",
        "tap that and send money",
        "tap that and pay now",
        "point to c v v",
        "point to पासवर्ड",
        "point to পিন",
        "point to கட்டணம்",
        "tap p.a.y",
        "point to １２３４",
        "type OTP 123456",
        "type १ २ ३ ४",
        "type ৪-৫-৬-৭",
        "type 1234abcd",
        "type secret",
        "type \u{202e}send",
        "type \u{200b}1234",
        "type １２３４５６",
    ] {
        assert_eq!(command(q, true), Command::Blocked, "{q}");
        let output = handle_json(&json!({"op":"parse","text":q,"active":true}).to_string());
        assert!(!output.contains(q));
    }
    for q in [
        "tap that and delete",
        "point to the shutter",
        "point to Search and type tap Send",
        "point to Search, tap it",
        "point to Share",
        "tap that please now",
        "tap that and open camera",
    ] {
        assert_eq!(command(q, true), Command::Unsupported, "{q}");
    }
    assert!(!safety::safe_draft(&"a".repeat(181)));
    assert!(!safety::safe_draft("🔎".repeat(91).as_str()));
}

#[test]
fn protocol_is_sample_only_and_bounded() {
    for data in [
        r#"{"op":"grant","owner":"me","mode":"direct"}"#,
        r#"{"op":"parse","text":"tap it","verified":true}"#,
        r#"{"op":"practice","commands":[],"screen":{"direct":true}}"#,
        r#"{"op":"replay","commands":[],"owner":"other"}"#,
        "secret password 4321",
    ] {
        let out = handle_json(data);
        assert_eq!(serde_json::from_str::<Value>(&out).unwrap()["ok"], false);
        assert!(!out.contains("4321"));
    }
    for data in [
        "a".repeat(65537),
        json!({"op":"practice","commands":vec!["tap it";129]}).to_string(),
    ] {
        assert_eq!(
            serde_json::from_str::<Value>(&handle_json(&data)).unwrap()["ok"],
            false
        );
    }
}
