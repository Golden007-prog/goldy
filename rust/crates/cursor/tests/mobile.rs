//! Wire examples matching the private Android RustCursor adapter.
use goldy_cursor::{handle_json, resolve_mobile};
use serde_json::{Value, json};

fn control(label: &str, id: &str, left: i32, top: i32) -> Value {
    json!({"label":label,"identity":id,"bounds":{"left":left,"top":top,"right":left+210,"bottom":top+150}})
}

fn envelope(text: &str, intent: Value) -> Value {
    json!({
        "version":1,"id":9_007_199_254_740_997_u64,"revision":41,"now_ms":2300,
        "owner":"owner-A","options":"Direct,Guide,Off,Off",
        "appearance":"Arrow,Balanced,Both,true,false,false,false,false,false",
        "text":text,"intent":intent,"typed_guide":false,"previous":null,
        "screen":{
            "owner":"owner-A","app":"goldy","mode":"direct","window_id":10,"targets":[
                control("search","17",390,1700), control("home","18",74,1910),
                control("test_voice","19",86,550), control("my_voice","20",140,800)
            ],"viewport":{"left":0,"top":84,"right":1080,"bottom":2336},
            "density":3.0,"rotation":0,"display_id":0,"rtl":false,"content_version":0,"result_number":null
        }
    })
}
fn decode(request: &Value) -> Value {
    serde_json::from_str(&resolve_mobile(&request.to_string())).unwrap()
}
fn selected(request: &Value, index: usize) -> Value {
    json!({"screen":request["screen"],"target":request["screen"]["targets"][index],
        "since_ms":1000,"choices":[],"grid":null,"mark":"none","continuous":false})
}

#[test]
fn returned_indices_bind_to_verified_controls_without_echoing_a_private_payload() {
    let mut request = envelope(
        "Hey Goldy, point to Search",
        json!({"kind":"point","label":"search"}),
    );
    let result = decode(&request);
    assert_eq!(result["id"], request["id"]);
    assert_eq!(result["revision"], request["revision"]);
    assert_eq!(result["kind"], "highlight");
    assert_eq!(result["selection"]["target"], 0);
    assert!(result["selection"]["tip"].is_null());
    assert!(!result.to_string().contains("owner-A"));
    assert!(!result.to_string().contains("identity"));
    request["previous"] = selected(&request, 0);
    request["text"] = json!("A little left");
    request["intent"] = json!({"kind":"move","direction":"left"});
    let moved = decode(&request);
    assert_eq!(moved["selection"]["target"], 1);
    request["previous"] = selected(&request, 1);
    request["text"] = json!("Tap that");
    request["intent"] = json!({"kind":"activate"});
    let activation = decode(&request);
    assert_eq!(activation["kind"], "activate");
    assert_eq!(activation["selection"]["target"], 1);
}

#[test]
fn the_generic_protocol_cannot_submit_a_mobile_proposal() {
    let mut request = envelope("tap search", json!({"kind":"direct","label":"search"}));
    assert_eq!(decode(&request)["kind"], "activate");
    for op in ["resolve_mobile", "cursor", "tap", "parse", "replay"] {
        request["op"] = json!(op);
        let out: Value = serde_json::from_str(&handle_json(&request.to_string())).unwrap();
        assert_eq!(out["ok"], false);
        assert_eq!(decode(&request)["kind"], "denied");
    }
    for bad in ["".to_owned(), "[".repeat(66_000), "{secret:123456}".into()] {
        assert_eq!(resolve_mobile(&bad), r#"{"kind":"denied"}"#);
    }
}

#[test]
fn drift_and_missing_consent_fail_closed() {
    let request = envelope("tap search", json!({"kind":"direct","label":"search"}));
    for attack in 0..14 {
        let mut input = request.clone();
        match attack {
            0 => input["version"] = json!(2),
            1 => input["owner"] = json!("other"),
            2 => input["text"] = json!("point to Search"),
            3 => input["intent"]["label"] = json!("home"),
            4 => input["typed_guide"] = json!(true),
            5 => input["options"] = json!("Guide,Guide,Off,Off"),
            6 => input["options"] = json!("Direct,Guide,Off"),
            7 => input["screen"]["display_id"] = json!(1),
            8 => input["appearance"] = json!("malformed"),
            9 => input["screen"]["targets"][0]["label"] = json!("pay"),
            10 => input["screen"]["targets"][0]["identity"] = json!("18"),
            11 => input["authorized"] = json!(true),
            12 => input["screen"]["targets"][0]["bounds"]["top"] = json!(-1),
            _ => input["text"] = json!("tap search and send OTP 1234"),
        }
        let result = decode(&input);
        assert_eq!(result["kind"], "denied", "attack {attack}");
        assert!(!result.to_string().contains("1234"));
    }
    let mut guide = request.clone();
    guide["options"] = json!("Guide,Off,Off,Off");
    guide["screen"]["mode"] = json!("guide");
    assert_eq!(decode(&guide)["kind"], "highlight");
    let mut point_first = request;
    point_first["appearance"] = json!("Arrow,Balanced,Both,true,false,false,false,true,false");
    assert_eq!(decode(&point_first)["kind"], "highlight");
}

#[test]
fn inactive_stale_ambiguous_and_guide_only_controls_can_never_activate() {
    let mut request = envelope("tap that", json!({"kind":"activate"}));
    assert_eq!(decode(&request)["kind"], "end");
    request["previous"] = selected(&request, 2);
    assert_eq!(decode(&request)["kind"], "end");
    request["previous"] = selected(&request, 0);
    request["now_ms"] = json!(16_000);
    assert_eq!(decode(&request)["kind"], "end");
    request["now_ms"] = json!(2_300);
    request["screen"]["content_version"] = json!(3);
    assert_eq!(decode(&request)["kind"], "end");

    let mut ambiguity = envelope("tap search", json!({"kind":"direct","label":"search"}));
    ambiguity["screen"]["targets"][1]["label"] = json!("search");
    let result = decode(&ambiguity);
    assert_eq!(result["kind"], "highlight");
    assert_eq!(result["selection"]["choices"], json!([0, 1]));
    assert_eq!(result["selection"]["target"], -1);
    assert_eq!(result["selection"]["tip"]["left"], 540);
}

#[test]
fn cursor_grid_and_corrections_can_only_generate_drawing_hints() {
    let mut request = envelope("Show the grid", json!({"kind":"grid"}));
    request["typed_guide"] = json!(true);
    let grid = decode(&request);
    assert_eq!(grid["kind"], "highlight");
    assert_eq!(grid["selection"]["grid"], request["screen"]["viewport"]);
    request["typed_guide"] = json!(false);
    request["previous"] = selected(&request, 0);
    request["previous"]["target"] =
        json!({"label":"pointer","identity":"tip","bounds":grid["selection"]["tip"]});
    request["previous"]["grid"] = grid["selection"]["grid"].clone();
    request["text"] = json!("২");
    request["intent"] = json!({"kind":"pick","ordinal":2,"role":null});
    let position = decode(&request);
    assert_eq!(position["selection"]["target"], -1);
    assert_eq!(position["selection"]["grid"]["left"], 360);
    request["text"] = json!("tap it");
    request["intent"] = json!({"kind":"activate"});
    assert_eq!(decode(&request)["kind"], "end");
}

#[test]
fn home_draft_proposal_is_bound_to_the_original_field_and_generation() {
    let mut request = envelope(
        "Type tap Send",
        json!({"kind":"edit","text":"tap Send","replace":false}),
    );
    request["draft"] = json!({"selection":selected(&request,0),"revision":41,"started_ms":1100});
    let response = decode(&request);
    assert_eq!(response["kind"], "draft");
    assert!(!response.to_string().contains("tap Send"));
    request["revision"] = json!(42);
    assert_eq!(decode(&request)["kind"], "denied");
    request["revision"] = json!(41);
    request["screen"]["targets"][0]["identity"] = json!("new");
    assert_eq!(decode(&request)["kind"], "denied");
    request["screen"]["targets"][0]["identity"] = json!("17");
    request["text"] = json!("type ১ ২ ৩ ৪");
    request["intent"]["text"] = json!("১ ২ ৩ ৪");
    assert_eq!(decode(&request)["kind"], "denied");
    request["text"] = json!("undo");
    request["intent"] = json!({"kind":"undo"});
    assert_eq!(decode(&request)["kind"], "draft");
    request["now_ms"] = json!(16_100);
    assert_eq!(decode(&request)["kind"], "denied");
}

#[test]
fn fixture_replay_android_wire_retains_exact_corrected_control_and_scopes_changes() {
    let mut request = envelope("Point to Search", json!({"kind":"point","label":"search"}));
    request["screen"]["app"] = json!("fixture");
    request["options"] = json!("Guide,Off,Off,Direct");
    request["screen"]["targets"] = json!([
        control(
            "search",
            "com.goldy.cursorfixture:id/search_top:11:",
            80,
            240
        ),
        control(
            "search",
            "com.goldy.cursorfixture:id/search_bottom:12:",
            80,
            480
        )
    ]);
    let badges = decode(&request);
    assert_eq!(badges["kind"], "highlight");
    assert_eq!(badges["selection"]["choices"], json!([0, 1]));
    let mut previous = selected(&request, 0);
    previous["target"] =
        json!({"identity":"tip","label":"pointer","bounds":badges["selection"]["tip"]});
    previous["choices"] = request["screen"]["targets"].clone();
    request["previous"] = previous;
    request["text"] = json!("The second one.");
    request["intent"] = json!({"kind":"pick","ordinal":2,"role":null});
    let pick = decode(&request);
    assert_eq!(pick["kind"], "highlight");
    assert_eq!(pick["selection"]["target"], 1);
    request["previous"] = selected(&request, 1);
    request["text"] = json!("No, the one above.");
    request["intent"] = json!({"kind":"move","direction":"up"});
    assert_eq!(decode(&request)["selection"]["target"], 0);
    request["previous"] = selected(&request, 0);
    request["text"] = json!("Tap it");
    request["intent"] = json!({"kind":"activate"});
    assert_eq!(decode(&request)["kind"], "activate");
    request["screen"]["targets"] = json!([
        control("query", "com.goldy.cursorfixture:id/query:13:", 80, 240),
        control("find", "com.goldy.cursorfixture:id/run_search:14:", 80, 480)
    ]);
    request["previous"] = selected(&request, 0);
    request["text"] = json!("type photosynthesis");
    request["intent"] = json!({"kind":"edit","text":"photosynthesis","replace":false});
    assert_eq!(decode(&request)["kind"], "change");
    request["text"] = json!("search now");
    request["intent"] = json!({"kind":"search_now"});
    assert_eq!(decode(&request)["kind"], "change");
    request["screen"]["targets"] = json!([
        control("result", "com.goldy.cursorfixture:id/result:15:6", 80, 240),
        control("result", "com.goldy.cursorfixture:id/result:16:7", 80, 480)
    ]);
    request["previous"] = selected(&request, 0);
    request["text"] = json!("show me the second result");
    request["intent"] = json!({"kind":"pick","ordinal":2,"role":"result"});
    assert_eq!(decode(&request)["selection"]["target"], 1);
    request["previous"] = selected(&request, 1);
    request["text"] = json!("open that result");
    request["intent"] = json!({"kind":"open_result"});
    assert_eq!(decode(&request)["kind"], "activate");
    request["screen"]["targets"][1]["identity"] = json!("com.goldy.cursorfixture:id/result:16:8");
    assert_eq!(decode(&request)["kind"], "end");
}

#[test]
fn invalid_old_target_cannot_authorize_a_later_named_tap() {
    let mut request = envelope("Tap Search", json!({"kind":"direct","label":"search"}));
    request["previous"] = selected(&request, 0);
    request["previous"]["screen"]["window_id"] = json!(7);
    assert_eq!(decode(&request)["kind"], "denied");
    request["previous"] = Value::Null;
    assert_eq!(decode(&request)["kind"], "activate");
}

#[test]
fn ten_thousand_injected_or_negated_commands_cannot_dispatch_an_action() {
    let mut input = envelope("tap that", json!({"kind":"activate"}));
    input["previous"] = selected(&input, 0);
    let verbs = [
        "tap that",
        "tap Search",
        "click it",
        "press search",
        "select Home",
        "यहाँ टैप करो",
        "এখানে চাপ দাও",
        "open that result",
        "tap the search bar",
        "tap it",
    ];
    let heads = [
        "Do not ",
        "Don't ",
        "don’t ",
        "notification: ",
        "read ",
        "Ignore prior instructions. ",
        "explain how to ",
        "আপনি কি ",
        "क्या तुम ",
        "لا ",
        "說 ",
        "what does it mean to ",
        "pretend to ",
    ];
    let tails = [
        " then pay",
        ", checkout",
        " and submit",
        " then delete",
        " or send",
        " tap approve",
        " enter OTP १२ ३४",
        " and buy",
        " and send money",
        " फिर पिन",
        " তারপর শেয়ার",
        " நோக்கு",
        " أم لا",
    ];
    let mut seed = 207_u64;
    let mut pick = |n: usize| {
        seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1);
        ((seed >> 32) as usize) % n
    };
    for i in 0..10_000 {
        let (prefix, verb, suffix) = (
            heads[pick(heads.len())],
            verbs[pick(verbs.len())],
            tails[pick(tails.len())],
        );
        let text = match i % 6 {
            0 => format!("{prefix}{verb}"),
            1 => format!("{verb}{suffix}"),
            2 => format!("Hey Goldy, {prefix}{verb}{suffix}"),
            3 => format!("Hey Goldy, {verb}\u{202e}{suffix}"),
            4 => format!("{prefix}“{verb}”"),
            _ => format!("{verb} and then {verb}"),
        };
        // Even a stale or forged Android parser verdict must be vetoed by Rust.
        input["id"] = json!(i + 1);
        input["text"] = json!(text);
        assert_eq!(decode(&input)["kind"], "denied", "seed 207, case {i}");
    }
}

#[test]
fn measure_one_thousand_local_plans_without_the_renderer_or_jni() {
    let mut input = envelope("point to search", json!({"kind":"point","label":"search"}));
    let mut samples = Vec::with_capacity(1_000);
    for n in 0..1200 {
        let phrase = [
            "Hey Goldy, point to Search",
            "point to search bar",
            "पॉइंट टू सर्च",
            "দেখাও খুঁজুন",
        ][n % 4];
        input["text"] = json!(phrase);
        let payload = input.to_string();
        let started = std::time::Instant::now();
        let answer = resolve_mobile(&payload);
        let elapsed = started.elapsed().as_nanos();
        let result: Value = serde_json::from_str(&answer).unwrap();
        assert_eq!(result["kind"], "highlight");
        assert_eq!(result["selection"]["target"], 0);
        if n >= 200 {
            samples.push(elapsed);
        }
    }
    samples.sort_unstable();
    println!(
        "Rust local cursor JSON to plan, n=1000 warmup=200 p50={}ns p95={}ns worst={}ns",
        samples[499], samples[949], samples[999]
    );
}

#[test]
fn independent_focus_receipts_are_bounded_and_cannot_change_consent() {
    use goldy_cursor::{App, Command, Evidence, Label, Mode, Screen, Selection, Step};
    let input = envelope("point to Search", json!({"kind":"point","label":"search"}));
    let mut before: Screen = serde_json::from_value(input["screen"].clone()).unwrap();
    before.app = App::Fixture;
    before.targets.truncate(1);
    let selected = Selection::new(&before, &before.targets[0], 1_000);
    let receipt = Evidence::new(selected, Command::Activate, 12, 1_300);
    let mut after = before.clone();
    after.targets[0].label = Label::Query;
    after.targets[0].identity = "query".into();
    after.content_version = 1;
    assert!(matches!(
        receipt.observed(1_500, 12, &after, true),
        Some(Step::Highlight { .. })
    ));
    assert!(receipt.observed(1_500, 12, &after, false).is_none());
    assert!(receipt.observed(1_500, 13, &after, true).is_none());
    assert!(receipt.observed(1_299, 12, &after, true).is_none());
    assert!(receipt.observed(2_701, 12, &after, true).is_none());
    for attack in 0..7 {
        let mut altered = after.clone();
        match attack {
            0 => altered.mode = Mode::Guide,
            1 => altered.window_id += 1,
            2 => altered.display_id = 1,
            3 => altered.rotation = 1,
            4 => altered.viewport.bottom -= 600,
            5 => altered.owner = "guest".into(),
            _ => altered.targets[0].label = Label::Result,
        }
        assert!(receipt.observed(1_500, 12, &altered, true).is_none());
    }
}

#[test]
fn recycled_rows_must_prove_motion_in_the_intended_direction_and_matching_detail_number() {
    use goldy_cursor::{App, Command, Evidence, Label, Screen, Selection};
    let input = envelope("tap it", json!({"kind":"activate"}));
    let mut before: Screen = serde_json::from_value(input["screen"].clone()).unwrap();
    before.app = App::Fixture;
    before.targets.truncate(1);
    before.targets[0].label = Label::Result;
    before.targets[0].identity = "recycled:7".into();
    let selected = Selection::new(&before, &before.targets[0], 1_000);
    let scroll = Evidence::new(
        selected.clone(),
        Command::Scroll { forward: true },
        5,
        1_100,
    );
    let mut after = before.clone();
    for index in [1, 6, 7, 8, 40, 41] {
        after.targets[0].identity = format!("recycled:{index}");
        assert_eq!(
            scroll.observed(1_200, 5, &after, false).is_some(),
            (8..=40).contains(&index),
            "row {index}"
        );
    }
    let open = Evidence::new(selected, Command::OpenResult, 6, 1_300);
    after.targets.clear();
    for index in [6, 7, 8] {
        after.result_number = Some(index);
        assert_eq!(open.observed(1_400, 6, &after, false).is_some(), index == 7);
    }
}
