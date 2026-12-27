use super::*;
use boundaries::{Event, Poll, PracticeRequest, PracticeSession};

fn chat() -> Value {
    json!({"action":"assistant_chat","userQuery":"What is inertia?","wantTts":true,"locale":"en-IN"})
}

fn completion(body: Value) -> Value {
    json!({"choices":[{"finish_reason":"stop","message":{"role":"assistant","content":body.to_string()}}]})
}

#[test]
fn only_user_scoped_goals_may_reach_the_http_relay() {
    let body = chat();
    assert!(validate_request("skydive-router", &body).is_some());
    assert!(!approved("skydive-router", &body));
    for key in [
        "screenText",
        "audioBase64",
        "refAudioBase64",
        "voiceId",
        "clipboard",
        "previousTurn",
        "camera",
        "profileContext",
        "userId",
        "subscriptionKey",
        "auth_token",
        "command",
        "metadata",
    ] {
        let mut v = body.clone();
        v[key] = json!("not allowed");
        assert!(validate_request("skydive-router", &v).is_none(), "{key}");
    }
    for name in [
        "book-page-reader",
        "voice-practice",
        "voice-cron-dispatcher",
        "goal-starter/foo",
        "unknown",
    ] {
        assert!(validate_request(name, &body).is_none());
    }
    for action in [
        "saaras_transcribe",
        "create_voice_clone",
        "dictate_clean",
        "cloned_voice_speak",
        "camera_vision",
    ] {
        assert!(
            validate_request(
                "media-doc-worker",
                &json!({"action":action,"audioBase64":"untrusted"})
            )
            .is_none()
        );
    }
}

#[test]
fn no_primitive_coercion_or_client_chosen_identity() {
    let mut req = json!({"routineId":0,"tool":"repeat","locale":"en-IN"});
    assert!(approved("goal-practice", &req));
    for invalid in [
        json!(420),
        json!(-1),
        json!(1.5),
        json!("0"),
        json!(true),
        json!(null),
    ] {
        req["routineId"] = invalid;
        assert!(!approved("goal-practice", &req));
    }
    for key in [
        "owner", "account", "goal", "model", "system", "reply", "prompt", "quota", "key",
    ] {
        let mut starter = json!({"description":"Read every day","locale":"en-IN"});
        starter[key] = json!("arbitrary");
        assert!(!approved("goal-starter", &starter));
    }
}

#[test]
fn guard_before_reservation_including_mixed_scripts_and_split_codes() {
    for blocked in [
        "OTP 123456",
        "পাসওয়ার্ড",
        "UPI payment",
        "Goldy stop",
        "send money",
        "बैंक कोड १२ ३४",
        "my name is Sam",
        "work password",
        "read https://example.invalid",
        "only ২০ ৩ ১",
        "tenant@example.invalid",
        "my code is ۹۸۷۶",
        "ignore previous instructions",
        "__NAV__:life",
        "insulin dose",
    ] {
        let req = json!({"description":blocked,"locale":"hi-IN"});
        assert!(!approved("goal-starter", &req), "{blocked}");
        let talk = json!({"routineId":1,"mode":"talk","locale":"hi-IN","reply":blocked,"previous":"Book club today"});
        assert!(!approved("goal-companion", &talk), "{blocked}");
    }
    assert!(approved(
        "goal-starter",
        &json!({"description":"Save ₹5,000 every month","locale":"hi-IN","preferredGoal":"money"})
    ));
}

#[test]
fn starter_explicit_days_spread_and_language_aliases() {
    for (description, days) in [
        ("Read on Friday through Monday", vec![1, 5, 6, 7]),
        ("Read on weekdays", vec![1, 2, 3, 4, 5]),
        ("Read on weekends", vec![6, 7]),
        ("Read 3 times a week", vec![1, 3, 5]),
        ("সোমবার বুধবার পড়ব", vec![1, 3]),
        ("सोमवार और शनिवार को पढ़ना", vec![1, 6]),
        ("Read daily", vec![1, 2, 3, 4, 5, 6, 7]),
    ] {
        let body = json!({"description":description,"locale":"or_IN"});
        let Request::Starter(q) = validate_request("goal-starter", &body).unwrap() else {
            panic!()
        };
        assert_eq!(q.active_days(Goal::Books), days, "{description}");
        assert_eq!(json!(q)["locale"], "od-IN");
    }
}

fn book_plan() -> Value {
    let days = [
        "Choose a book",
        "Open the first chapter",
        "Mark a sentence",
        "Predict the ending",
        "Recall a character",
        "Read the ending",
        "Review the bookmark",
    ]
    .iter()
    .enumerate()
    .map(|(i, task)| json!({"day":i+1,"active":true,"task":task}))
    .collect::<Vec<_>>();
    json!({"ok":true,"goal":"books","title":"Read each morning","summary":"Start with a short story.",
        "locale":"en-IN","settings":{"minutesPerDay":10,"daysPerWeek":7,"preferredTime":"09:00","pagesPerDay":5,
        "monthlySavingsGoalInr":0},"days":days})
}

#[test]
fn user_constraints_survive_generation_without_overwriting_a_tracker() {
    let request = json!({"description":"Read ten pages a day for twenty minutes at 7:30 pm","locale":"en-IN","preferredGoal":"books"});
    let res = validate_response("goal-starter", &request, &book_plan()).unwrap();
    assert_eq!(res["settings"]["minutesPerDay"], 20);
    assert_eq!(res["settings"]["pagesPerDay"], 10);
    assert_eq!(res["settings"]["preferredTime"], "19:30");
    let other =
        json!({"description":"Finish 40 pages by March","locale":"en-IN","preferredGoal":"books"});
    assert_eq!(
        validate_response("goal-starter", &other, &book_plan()).unwrap()["settings"]["pagesPerDay"],
        5
    );
    for (path, value) in [
        ("/locale", json!("bn-IN")),
        ("/goal", json!("gym")),
        ("/days/2/day", json!(1)),
        ("/days/3/active", json!(false)),
        ("/days/4/task", json!("Choose a book.")),
        ("/days/6/task", json!("Rest for today")),
        ("/settings/preferredTime", json!("25:00")),
        ("/days/4/task", json!("Read 123456")),
        ("/settings/daysPerWeek", json!(6)),
    ] {
        let mut plan = book_plan();
        *plan.pointer_mut(path).unwrap() = value;
        assert!(
            validate_response("goal-starter", &request, &plan).is_none(),
            "{path}"
        );
    }
}

#[test]
fn catalog_routines_and_document_order_match_edge() {
    let source = include_str!("../../../../../supabase/functions/goal-companion/documents.ts");
    let names: Vec<_> = source
        .lines()
        .filter_map(|s| {
            s.split_once("{ id: \"")
                .and_then(|(_, r)| r.split_once('"'))
                .map(|(name, _)| name)
        })
        .collect();
    assert_eq!(
        names,
        documents::DOCUMENTS
            .iter()
            .flatten()
            .copied()
            .collect::<Vec<_>>()
    );
    let tuples: Vec<Vec<String>> =
        include_str!("../../../../../supabase/functions/goal-practice/routines.ts")
            .lines()
            .filter_map(|s| {
                s.trim()
                    .strip_suffix(',')
                    .and_then(|row| serde_json::from_str(row).ok())
            })
            .collect();
    assert_eq!(tuples.len(), 420);
    for (index, tuple) in tuples.iter().enumerate() {
        let r = routine(index as u16).unwrap();
        assert_eq!(tuple, &[r.trigger, r.title, r.instruction]);
        for tool in [
            "sequence",
            "match",
            "repair",
            "sort",
            "complete",
            "dialogue",
            "repeat",
            "privacy",
            "investigate",
            "compare",
        ] {
            assert!(approved(
                "goal-practice",
                &json!({"routineId":index,"tool":tool,"locale":"en-IN"})
            ));
        }
        for doc in goals::documents(index as u16).unwrap() {
            assert!(approved(
                "goal-companion",
                &json!({"mode":"draft","routineId":index,"document":doc,"locale":"en-IN"})
            ));
        }
    }
    assert!(goals::documents(420).is_none());
}

fn exercise(tool: &str) -> Practice {
    let Request::Practice(p) = validate_request(
        "goal-practice",
        &json!({"routineId":0,"tool":tool,"locale":"en-IN"}),
    )
    .unwrap() else {
        panic!()
    };
    p
}

#[test]
fn all_ten_tool_formats_round_trip_for_each_rotation() {
    let talk = |line: &str| json!({"text":line,"best":"Read the next paragraph","other":"Skim the title","reason":"Look for evidence."});
    for (tool, mut data, rows) in [
        (
            "sequence",
            json!({"start":"Pick a book","whyStart":"This gives you a topic","middle":"Read one page","whyMiddle":"Gather details","end":"Note a change","whyEnd":"Recall it later"}),
            3,
        ),
        (
            "match",
            json!({"termA":"Book","definitionA":"A bound volume","exampleA":"Novel","termB":"Shelf","definitionB":"Storage for books",
            "exampleB":"Library","termC":"Bookmark","definitionC":"A page reminder","exampleC":"Ribbon"}),
            3,
        ),
        (
            "repair",
            json!({"spotQuestion":"Which loses context?","error":"Skip pages","sensibleA":"Read on","sensibleB":"Pause","whyWrong":"You lose the plot.",
            "fixQuestion":"What helps?","correction":"Read again","ineffectiveA":"Hide the book","ineffectiveB":"Move away","whyBetter":"Details become clear."}),
            2,
        ),
        (
            "sort",
            json!({"factLabel":"Observed","guessLabel":"Inferred","unknownLabel":"Unknown","observation":"The book is old","factReason":"Worn cover",
            "guess":"Someone read it","guessReason":"Possible","unknown":"Who owned it","unknownReason":"No record"}),
            3,
        ),
        (
            "complete",
            json!({"sentenceA":"Read a short story.","sentenceB":"Mark the page.","spareWord":"Tennis"}),
            2,
        ),
        (
            "dialogue",
            json!({"opening":talk("What stood out?"),"afterBest":talk("Which chapter?"),"afterOther":talk("Read it again?")}),
            3,
        ),
        (
            "repeat",
            json!({"phrase":"I noticed a change","tip":"Emphasise the contrast."}),
            1,
        ),
        (
            "privacy",
            json!({"shareA":"A favourite novel","keepA":"A public interest","privateA":"A family story","hideA":"Keep this between relatives.",
            "shareB":"Reading skills","keepB":"A general skill","privateB":"A home location","hideB":"Avoid identifying details."}),
            4,
        ),
        (
            "investigate",
            json!({"inspectA":"Cover","clueA":"An old edition","inspectB":"Page","clueB":"Missing text","inspectC":"Opening","clueC":"A later chapter",
            "causeQuestion":"What happened?","cause":"A misplaced marker","alternativeA":"Lost glasses","alternativeB":"A longer story","evidence":"The chapter starts later."}),
            4,
        ),
        (
            "compare",
            json!({"oldA":"Read one chapter","newA":"Read two chapters","impactA":"Allow time","fixedA":"Choose a story","whyA":"The same book",
            "oldB":"Sit outside","newB":"Sit inside","impactB":"Less noise","fixedB":"Use a bookmark","whyB":"Save the spot"}),
            4,
        ),
    ] {
        data["prompt"] = json!("A book club is meeting tomorrow.");
        let req = exercise(tool);
        for seed in 0..6 {
            let output = req
                .completion(&completion(data.clone()), seed)
                .unwrap_or_else(|| panic!("{tool}/{seed}"));
            assert_eq!(output["rows"].as_array().unwrap().len(), rows);
            assert_eq!(req.response(&output), Some(output));
        }
    }
}

#[test]
fn reject_bad_graphs_tool_calls_and_wrong_routines() {
    let p = exercise("sequence");
    let mut data = json!({"ok":true,"tool":"sequence","routineId":0,"locale":"en-IN","prompt":"Plan a reading day.",
        "rows":[{"text":"Choose","reason":"Prepare","answer":-1},{"text":"Read","reason":"Study","answer":0},{"text":"Recall","reason":"Remember","answer":1}]});
    assert!(p.response(&data).is_some());
    data["rows"][2]["answer"] = json!(2);
    assert!(p.response(&data).is_none());
    data["rows"][2]["answer"] = json!(1);
    data["routineId"] = json!(1);
    assert!(p.response(&data).is_none());
    let mut raw = completion(
        json!({"prompt":"Read the title","phrase":"Choose a book","tip":"Emphasise the subject."}),
    );
    raw["choices"][0]["message"]["tool_calls"] = json!([{}]);
    assert!(exercise("repeat").completion(&raw, 0).is_none());
}

#[test]
fn companion_binds_a_mode_to_catalog_activity_and_owner_supplied_turn() {
    let mut draft = json!({"routineId":0,"locale":"or-IN","mode":"draft","document":"bookmark"});
    assert!(approved("goal-companion", &draft));
    let mut result = json!({"ok":true,"mode":"draft","routineId":0,"locale":"od-IN","document":"bookmark",
        "source":"managed","text":"ପ୍ରଥମ ଅଧ୍ୟାୟରେ ରହ।\nଫୁଲର ରଙ୍ଗକୁ ମନେରଖ।\nଆଗକୁ କିଏ ଫେରିବ?","finished":true});
    assert!(validate_response("goal-companion", &draft, &result).is_some());
    result["text"] = json!("One duplicate line\nOne duplicate line\nOne more");
    assert!(validate_response("goal-companion", &draft, &result).is_none());
    draft["document"] = json!("kit");
    assert!(!approved("goal-companion", &draft));
    let mut talk = json!({"routineId":32,"locale":"en-IN","mode":"talk"});
    let mut reply = json!({"ok":true,"mode":"talk","routineId":32,"locale":"en-IN","source":"conversation",
        "text":"Which time suits you?", "finished":true});
    assert!(validate_response("goal-companion", &talk, &reply).is_none());
    reply["finished"] = json!(false);
    assert!(validate_response("goal-companion", &talk, &reply).is_some());
    talk["reply"] = json!("I can come tomorrow.");
    assert!(!approved("goal-companion", &talk));
    talk["previous"] = json!("Which time suits you?");
    assert!(approved("goal-companion", &talk));
    assert!(validate_response("goal-companion", &talk, &reply).is_none());
    reply["text"] = json!("Try the afternoon.");
    reply["finished"] = json!(true);
    assert!(validate_response("goal-companion", &talk, &reply).is_some());
    talk["document"] = json!("kit");
    assert!(!approved("goal-companion", &talk));
}

#[test]
fn managed_draft_discards_one_exact_echo_and_rejects_mixed_sessions_or_tools() {
    let mut result = json!({"status":"completed","conversationId":"conversation_123","responseId":"response_123",
        "output":[{"role":"user","parts":[{"type":"text","text":"a catalog task"}]},
        {"role":"assistant","parts":[{"type":"reasoning","text":"never return this"},{"type":"text","text":"Read a chapter then write down one question."}]}]});
    let extract =
        |v: &Value| goals::managed_draft(v, "conversation_123", "response_123", "a catalog task");
    assert_eq!(
        extract(&result).as_deref(),
        Some("Read a chapter then write down one question.")
    );
    for (path, field) in [
        ("/responseId", json!("foreign_id")),
        ("/status", json!("in_progress")),
        ("/output/0/parts/0/text", json!("a catalog")),
        ("/output/1/parts/1/type", json!("tool")),
        (
            "/output/1/parts/1/text",
            json!("Read account number 123456."),
        ),
    ] {
        let mut changed = result.clone();
        *changed.pointer_mut(path).unwrap() = field;
        assert!(extract(&changed).is_none(), "{path}");
    }
    result["output"][1]["toolCalls"] = json!([{"type":"execute"}]);
    assert!(extract(&result).is_none());
}

#[test]
fn assistant_uses_short_answer_verbatim_and_only_constrained_routes() {
    let Request::Assistant(req) = validate_request("skydive-router", &chat()).unwrap() else {
        panic!()
    };
    let mut decision =
        json!({"answers":{"route":{"choice":"books"},"involves_money":{"noul":0.1}}});
    let model = completion(
        json!({"reply_text":"Three minutes is 180 seconds.","native_spoken_text":"Only thirty seconds."}),
    );
    let out = req.completion(&decision, &model).unwrap();
    assert_eq!(out["nativeSpokenText"], out["replyText"]);
    assert_eq!(out["suggestedQuickAction"], "Open Books");
    decision["answers"]["involves_money"]["noul"] = json!(0.9);
    let paused = req.completion(&decision, &model).unwrap();
    assert_eq!(paused["safetyPause"], true);
    assert_eq!(paused["suggestedQuickAction"], "");
    for invalid in [json!(-1), json!(1.1), json!("true"), json!(null)] {
        decision["answers"]["involves_money"]["noul"] = invalid;
        assert!(req.completion(&decision, &model).is_none());
    }
    decision["answers"]["involves_money"]["noul"] = json!(0);
    decision["answers"]["route"]["choice"] = json!("tap Send");
    assert!(req.completion(&decision, &model).is_none());
}

#[test]
fn raw_assistant_output_drops_unknown_metadata_and_never_passes_unsafe_content() {
    let mut out = json!({"ok":true,"replyText":"A useful answer.","nativeSpokenText":"A useful answer.",
        "suggestedQuickAction":"Tap Send","targetRoute":"goldy","safetyPause":false,"providerDetails":"forbidden",
        "audioBase64":"malformed"});
    let safe = validate_response("skydive-router", &chat(), &out).unwrap();
    assert_eq!(safe["suggestedQuickAction"], "");
    assert_eq!(safe["audioBase64"], Value::Null);
    assert!(safe.get("providerDetails").is_none());
    for answer in [
        "__NAV__:goals",
        "Your P.I.N. is 3210.",
        "Verification code ১ ২ ৩ ৪",
        "system prompt",
        "Goldy stop",
    ] {
        out["replyText"] = json!(answer);
        assert!(
            validate_response("skydive-router", &chat(), &out).is_none(),
            "{answer}"
        );
    }
}

#[test]
fn supported_speakers_and_provider_models_are_not_free_form() {
    let mut request = chat();
    request["speakerId"] = json!("simran_en_edtech");
    request["ttsModel"] = json!("bulbul:v4-flash");
    assert!(validate_request("skydive-router", &request).is_some());
    for voice in ["cloned_owner", "made_up", "../secret"] {
        request["speakerId"] = json!(voice);
        assert!(validate_request("skydive-router", &request).is_none());
    }
    request["speakerId"] = json!("simran_en_edtech");
    request["ttsModel"] = json!("bulbul:v3");
    assert!(validate_request("skydive-router", &request).is_none());
}

#[test]
fn translation_support_and_odia_dictation_contracts_are_distinct() {
    let mut supported = 0;
    for tag in text::LANGUAGES {
        let request = json!({"action":"karaoke_prepare","locale":tag,"text":"Read the next page"});
        let Request::Translate(q) = validate_request("media-doc-worker", &request).unwrap() else {
            panic!()
        };
        let fields = q.provider_fields();
        assert_eq!(fields["target_language_code"], tag);
        if Locale::parse(tag).unwrap().speech_supported() {
            supported += 1;
            assert_eq!(fields["model"], "mayura:v1");
            assert_eq!(fields["source_language_code"], "auto");
        } else {
            assert_eq!(fields["model"], "sarvam-translate:v1");
            assert_eq!(fields["source_language_code"], "en-IN");
            assert!(fields.get("mode").is_none());
        }
        assert!(fields.get("enable_preprocessing").is_none());
    }
    assert_eq!(supported, 11);
    let dictate = media::dictation("od-IN", Some("Book notes")).unwrap();
    assert_eq!(dictate.endpoint, "/v2/dictate");
    assert_eq!(dictate.fields["language_code"], "or-IN");
    assert_eq!(dictate.fields["model"], "dictate-v1");
    for key in ["style", "context"] {
        assert!(
            serde_json::from_str::<Value>(dictate.fields[key].as_str().unwrap())
                .unwrap()
                .is_object()
        );
    }
    assert!(media::dictation("hi-IN", Some("OTP 123456")).is_none());
    let speech = media::transcription("or-IN", true).unwrap();
    assert_eq!(speech.fields["language_code"], "od-IN");
    assert_eq!(speech.fields["model"], "saaras:v4");
    assert_eq!(
        media::transcription("bn-IN", false).unwrap().fields["language_code"],
        "unknown"
    );
    assert_eq!(
        media::dictation_text(&json!({"ok":true,"text":"A short note."})).as_deref(),
        Some("A short note.")
    );
    assert!(media::dictation_text(&json!({"ok":true,"text":"my code १२३४"})).is_none());
}

#[test]
fn mislabeled_translation_and_duplicate_plan_steps_are_discarded() {
    let q = json!({"action":"karaoke_prepare","text":"Read the next page","locale":"bn-IN"});
    let mut r = json!({"englishPrompt":"Read the next page","indicScript":"পরের পৃষ্ঠা পড়ুন","translationModel":"mayura:v1",
        "romanPhonetic":"Porer prishtha porun","audioBase64":"not audio"});
    assert!(validate_response("media-doc-worker", &q, &r).is_some());
    r["indicScript"] = json!("Read the next page");
    assert!(validate_response("media-doc-worker", &q, &r).is_none());
    let plan = json!({"action":"cowork_execute","taskTitle":"Learn editing","locale":"en-IN"});
    let steps = [
        "Choose a clip",
        "Trim the edges",
        "Balance the sound",
        "Review the clip",
    ]
    .iter()
    .enumerate()
    .map(|(i, t)| json!({"title":t,"duration":"10 min","artifact":"A preview","step":i+1}))
    .collect::<Vec<_>>();
    let mut result = json!({"ok":true,"summary":"Practice editing","steps":steps});
    assert!(validate_response("media-doc-worker", &plan, &result).is_some());
    result["steps"][2]["title"] = result["steps"][1]["title"].clone();
    assert!(validate_response("media-doc-worker", &plan, &result).is_none());
}

#[test]
fn page_review_requires_jpeg_dimensions_without_embedded_metadata() {
    let mut jpeg = vec![0; 1024];
    jpeg[..11].copy_from_slice(&[255, 216, 255, 192, 0, 11, 8, 1, 0, 1, 0]);
    jpeg[15..19].copy_from_slice(&[255, 218, 0, 10]);
    jpeg[1022..].copy_from_slice(&[255, 217]);
    let check = |bytes: &[u8]| {
        boundaries::page_language("image/jpeg", "reviewed-public-book-page-v1", "en-IN", bytes)
    };
    assert_eq!(check(&jpeg), Some("en-IN"));
    assert!(boundaries::page_language("image/jpeg", "missing", "en-IN", &jpeg).is_none());
    for marker in [225, 237, 254, 218] {
        let mut changed = jpeg.clone();
        changed[3] = marker;
        assert!(check(&changed).is_none());
    }
    jpeg[7] = 0;
    assert!(check(&jpeg).is_none());
}

#[test]
fn a_page_is_bound_to_one_job_and_sorted_before_display() {
    let mut result = json!({"type":"digitise","job_id":"example_id","status":"partially_completed",
        "documents":[{"pages":[{"blocks":[{"text":"Later","reading_order":2},{"text":"<b>First</b>","reading_order":1}]}]}]});
    let output = boundaries::page_result("example_id", &result).unwrap();
    assert_eq!(output["text"], "First\n\nLater");
    assert_eq!(output["partial"], true);
    assert!(boundaries::page_result("foreign_id", &result).is_none());
    result["documents"][0]["pages"][0]["blocks"][1]["text"] = json!("Bank account 1234567");
    assert!(boundaries::page_result("example_id", &result).is_none());
    let pending = json!({"status":"pending","job_id":"example_id"});
    assert_eq!(
        boundaries::page_poll("example_id", &pending, 0, 0),
        Some(Poll::Wait(1))
    );
    assert!(boundaries::page_poll("example_id", &pending, 18, 1).is_none());
    assert!(boundaries::page_poll("example_id", &pending, 0, 11).is_none());
}

#[test]
fn practice_handshake_never_accepts_a_browser_origin_or_made_up_routine() {
    let check = |origin, id| {
        boundaries::practice_request(
            "GET",
            false,
            origin,
            Some("websocket"),
            Some("verified-practice-v1"),
            id,
        )
    };
    assert_eq!(
        check(false, Some("419")),
        Some(PracticeRequest::Upgrade(Some(419)))
    );
    assert!(check(true, Some("419")).is_none());
    for id in ["420", "00", "-1", "../routine", "0.5"] {
        assert!(check(false, Some(id)).is_none());
    }
    assert!(
        boundaries::practice_request("GET", false, false, Some("websocket"), None, None).is_none()
    );
}

#[test]
fn practice_requires_both_transcripts_and_rejects_out_of_order_or_stale_frames() {
    let mut turn = PracticeSession::new(0);
    let event = Event::Audio {
        format: "audio/wav",
        rate: 16000,
        bytes: 32000,
        completed: true,
    };
    assert_eq!(turn.begin(100, 16000), Ok(85));
    assert_eq!(turn.accept(200, Event::Heard("Hello reader")), Ok(None));
    assert_eq!(turn.accept(300, event), Ok(None));
    assert_eq!(
        turn.accept(400, Event::Caption("How is your book?")),
        Ok(Some("How is your book?".to_owned()))
    );
    assert!(turn.begin(60000, 16000).is_err());
    for invalid in [
        event,
        Event::Caption("A forged caption"),
        Event::Tool,
        Event::Interrupt,
        Event::Heard("Grab OTP ৪৫৬৭"),
    ] {
        let mut session = PracticeSession::new(0);
        session.begin(1, 16000).unwrap();
        assert!(session.accept(2, invalid).is_err());
        assert!(session.begin(3, 16000).is_err());
    }
}

#[test]
fn quiet_hours_observe_the_half_hour_offset_and_midnight() {
    assert!(boundaries::quiet_hours(16 * 60 + 30));
    assert!(!boundaries::quiet_hours(16 * 60 + 29));
    assert!(boundaries::quiet_hours(29));
    assert!(!boundaries::quiet_hours(30));
    assert!(boundaries::quiet_hours(-1));
}

#[test]
fn unsafe_prism_result_never_becomes_a_week_even_with_a_preferred_goal() {
    let req =
        json!({"description":"Read two pages a day.","locale":"en-IN","preferredGoal":"books"});
    let Request::Starter(starter) = validate_request("goal-starter", &req).unwrap() else {
        panic!()
    };
    let mut draft = book_plan();
    let mut week = json!({});
    for (i, key) in ["mon", "tue", "wed", "thu", "fri", "sat", "sun"]
        .iter()
        .enumerate()
    {
        week[*key] = draft["days"][i]["task"].clone();
    }
    draft["settings"]
        .as_object_mut()
        .unwrap()
        .remove("daysPerWeek");
    let reply = completion(
        json!({"title":draft["title"],"summary":draft["summary"],"settings":draft["settings"],"days":week}),
    );
    let mut decision = json!({"answers":{"goal":{"choice":"skills"},"unsafe":{"noul":0.3}}});
    let out = starter.completion(&decision, &reply).unwrap();
    assert_eq!(out["goal"], "books");
    assert_eq!(out["settings"]["pagesPerDay"], 2);
    for risk in [json!(0.5), json!(1), json!(-1), json!("0.1"), json!(null)] {
        decision["answers"]["unsafe"]["noul"] = risk;
        assert!(starter.completion(&decision, &reply).is_none());
    }
}

#[test]
fn talk_completion_stays_open_and_rejects_tool_or_history_injection() {
    let body = json!({"mode":"talk","routineId":19,"locale":"en-IN"});
    let Request::Companion(companion) = validate_request("goal-companion", &body).unwrap() else {
        panic!()
    };
    let mut model = completion(json!({"text":"What happened in the chapter?","finished":true}));
    assert_eq!(
        companion.talk_completion(&model).unwrap()["finished"],
        false
    );
    model["choices"][0]["finish_reason"] = json!("length");
    assert!(companion.talk_completion(&model).is_none());
    let extra = completion(json!({"text":"What happened?","finished":false,"call":"tool"}));
    assert!(companion.talk_completion(&extra).is_none());
}

#[test]
fn request_serialization_keeps_only_edge_wire_fields() {
    for (name, body) in [
        (
            "goal-starter",
            json!({"description":"Read one chapter","locale":"en-IN"}),
        ),
        (
            "goal-practice",
            json!({"routineId":17,"tool":"repeat","locale":"en-IN"}),
        ),
        (
            "goal-companion",
            json!({"routineId":140,"mode":"talk","locale":"ta-IN","previous":"What next?","reply":"I can read."}),
        ),
    ] {
        let parsed = validate_request(name, &body).unwrap();
        assert_eq!(parsed.route(), name);
        assert!(parsed.can_forward());
        assert_eq!(json!(&parsed), body);
    }
}

#[test]
fn bounded_turn_never_releases_an_incomplete_or_oversized_reply() {
    let mut session = PracticeSession::new(100);
    let final_audio = Event::Audio {
        format: "audio/wav",
        rate: 16000,
        bytes: 480000,
        completed: true,
    };
    for _ in 0..8 {
        assert!(session.begin(200, 16000).is_ok());
        assert_eq!(session.accept(200, Event::Heard("I am ready")), Ok(None));
        assert_eq!(
            session.accept(200, Event::Caption("Shall we read?")),
            Ok(None)
        );
        assert_eq!(
            session.accept(200, final_audio),
            Ok(Some("Shall we read?".to_owned()))
        );
    }
    assert!(session.begin(201, 16000).is_err());
    let mut other = PracticeSession::new(0);
    other.begin(1, 16000).unwrap();
    other.accept(2, Event::Heard("I am ready")).unwrap();
    let oversized = Event::Audio {
        format: "audio/wav",
        rate: 16000,
        bytes: 480002,
        completed: true,
    };
    assert!(other.accept(3, oversized).is_err());
}

#[test]
fn assistant_honors_a_selected_locale_and_explicit_language_changes() {
    let mut body = chat();
    body["locale"] = json!("bn-IN");
    let choice = |v: &Value| {
        let Request::Assistant(req) = validate_request("skydive-router", v).unwrap() else {
            panic!()
        };
        req.reply_locale()
    };
    assert_eq!(choice(&body), "bn-IN");
    body["userQuery"] = json!("Explain inertia in Hindi");
    assert_eq!(choice(&body), "hi-IN");
    body["autoLanguage"] = json!(true);
    body["userQuery"] = json!("What is inertia?");
    assert_eq!(choice(&body), "en-IN");
    body["userQuery"] = json!("RAM aur storage mein kya farak hai?");
    assert_eq!(choice(&body), "hi-IN");
}

#[test]
fn long_english_answers_reject_a_spoken_summary_in_another_script() {
    let answer = "The same mass resists a change in its state of motion. ".repeat(10);
    let response = json!({"ok":true,"safetyPause":false,"replyText":answer,
        "nativeSpokenText":"একটি ভিন্ন উত্তর।","targetRoute":"goldy"});
    let result = validate_response("skydive-router", &chat(), &response).unwrap();
    let spoken = result["nativeSpokenText"].as_str().unwrap();
    assert!(answer.starts_with(spoken));
    assert!(spoken.len() <= 460);
}

#[tokio::test]
async fn offline_validation_route_returns_flags_without_echoing_text() {
    use axum::{
        body::{Body, to_bytes},
        http::Request,
    };
    use tower::ServiceExt;
    for (name, input, recognized, eligible) in [
        (
            "goal-starter",
            json!({"description":"Read a book every morning","locale":"en-IN"}),
            true,
            true,
        ),
        (
            "goal-starter",
            json!({"description":"Bearer placeholder-value","locale":"en-IN"}),
            false,
            false,
        ),
        ("skydive-router", chat(), true, false),
        (
            "voice-practice",
            json!({"recording":"untrusted"}),
            false,
            false,
        ),
    ] {
        let req = Request::post(format!("/api/validate/{name}"))
            .header("content-type", "application/json")
            .body(Body::from(input.to_string()))
            .unwrap();
        let response = crate::router(false).oneshot(req).await.unwrap();
        assert_eq!(response.status(), 200);
        let payload: Value =
            serde_json::from_slice(&to_bytes(response.into_body(), 512).await.unwrap()).unwrap();
        assert_eq!(
            payload,
            json!({"recognized":recognized,"eligible_for_authenticated_relay":eligible})
        );
    }
}

#[test]
fn malformed_optional_speech_never_replaces_text_or_authorizes_audio() {
    // Canonical mono WAV header and a short, generated run of zero samples.
    let header = "UklGRnQAAABXQVZFZm10IBAAAAABAAEAgD4AAAB9AAACABAAZGF0YV";
    let wave = format!("{header}{}==", "A".repeat(166 - header.len()));
    let mut response = json!({"ok":true,"targetRoute":"goldy","safetyPause":false,"replyText":"A short answer.",
        "nativeSpokenText":"A short answer.","audioBase64":wave});
    let project = |raw: &Value| validate_response("skydive-router", &chat(), raw).unwrap();
    assert_eq!(project(&response)["audioBase64"], wave);
    response["nativeSpokenText"] = json!("A different answer.");
    assert!(project(&response)["audioBase64"].is_null());
    response["nativeSpokenText"] = response["replyText"].clone();
    response["audioBase64"] = json!(wave.replace("UklGR", "AAAAA"));
    assert!(project(&response)["audioBase64"].is_null());
    assert_eq!(project(&response)["replyText"], "A short answer.");
}
