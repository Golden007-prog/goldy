use super::*;

#[derive(Deserialize)]
#[serde(tag = "op", rename_all = "snake_case", deny_unknown_fields)]
enum Request {
    Version,
    ExerciseLink {
        text: String,
    },
    Exercises {
        #[serde(default)]
        query: String,
        group: Option<usize>,
        #[serde(default)]
        offset: usize,
        limit: Option<usize>,
    },
    Exercise {
        id: usize,
        #[serde(default)]
        commands: Vec<String>,
    },
    ExerciseStep {
        text: String,
    },
    Preflight {
        text: String,
    },
    Redact {
        text: String,
    },
    Local {
        text: String,
        now_ms: i64,
        offset_minutes: i32,
        locale: String,
    },
    Language {
        text: String,
        preferred: String,
    },
    Typed {
        owner: String,
        text: String,
        now_ms: i64,
        offset_minutes: i32,
        #[serde(default)]
        snapshot: Option<String>,
    },
    Practice {
        owner: String,
        commands: Vec<String>,
    },
    Cursor {
        request: Value,
    },
    Compare {
        online: String,
        shipping: String,
        shop: String,
    },
    Catalog {
        collection: String,
        #[serde(default)]
        query: String,
    },
}

fn dispatch(req: Request) -> Result<Value, &'static str> {
    match req {
        Request::ExerciseLink { text } => Ok(json!(exercises::destination(&text))),
        Request::Exercises {
            query,
            group,
            offset,
            limit,
        } => {
            if query.chars().count() > 80
                || query.chars().any(char::is_control)
                || group.is_some_and(|g| g >= exercises::GROUPS.len())
                || limit.is_some_and(|n| !(1..=12).contains(&n))
            {
                return Err("Invalid task search.");
            }
            let page = exercises::browse(&query, group, offset, limit.unwrap_or(8));
            Ok(
                json!({"groups":exercises::GROUPS,"available":exercises::TOTAL,"total":page.total,"items":page.items}),
            )
        }
        Request::Exercise { id, commands } => {
            let frame = exercises::play(id, &commands).ok_or("Invalid task or too many steps.")?;
            Ok(json!(frame))
        }
        Request::ExerciseStep { text } => Ok(json!(exercises::canonical(&text))),
        Request::Version => Ok(json!({"version": VERSION, "build": build_number()})),
        Request::Local {
            text,
            now_ms,
            offset_minutes,
            locale,
        } => {
            if now_ms < 0 || !(-840..=840).contains(&offset_minutes) || locale.len() > 64 {
                return Err("Invalid clock or locale.");
            }
            let decision = policy::decision(&text);
            let query = assistant::strip_wake(&text);
            let result = if decision != "allow" {
                None
            } else {
                let session = Session::typed("local", now_ms, offset_minutes);
                assistant::clock::answer(query, &session, &locale)
                    .or_else(|| assistant::math::prices(&query.to_lowercase()))
                    .or_else(|| assistant::math::evaluate(query))
            };
            Ok(json!({"decision":decision,"answer":result}))
        }
        Request::Preflight { text } => Ok(json!(policy::decision(&text))),
        Request::Redact { text } => Ok(json!(assistant::redact_otp(&text))),
        Request::Language { text, preferred } => {
            Ok(json!(assistant::reply_language(&text, &preferred)))
        }
        Request::Typed {
            owner,
            text,
            now_ms,
            offset_minutes,
            snapshot,
        } => {
            if now_ms < 0 || !(-840..=840).contains(&offset_minutes) {
                return Err("Invalid local clock.");
            }
            let mut app = match snapshot {
                Some(data) => Goldy::restore(&owner, &data)?,
                None => Goldy::new(&owner)?,
            };
            let answer = app.typed(&text, now_ms, offset_minutes);
            Ok(json!({"answer":answer, "snapshot":app.snapshot()?}))
        }
        Request::Practice { owner, commands } => {
            if commands.len() > 48 || commands.iter().any(|s| s.len() > MAX_INPUT) {
                return Err("Lesson too long.");
            }
            let mut app = Goldy::new(&owner)?;
            let mut steps = vec![];
            for (n, text) in commands.iter().enumerate() {
                steps.push(app.practice(text, n as u64 * 1000));
                if policy::decision(text) == "stop" {
                    break;
                }
            }
            Ok(json!(steps))
        }
        Request::Cursor { request } => {
            serde_json::from_str(&cursor::handle_json(&request.to_string()))
                .map_err(|_| "Invalid cursor input.")
        }
        Request::Compare {
            online,
            shipping,
            shop,
        } => policy::compare(&online, &shipping, &shop),
        Request::Catalog { collection, query } => catalog::search(&collection, &query),
    }
}

pub fn dispatch_json(input: &str) -> String {
    let result = if input.len() > MAX_REQUEST {
        Err("Request too large.")
    } else {
        serde_json::from_str::<Request>(input)
            .map_err(|_| "Invalid request.")
            .and_then(dispatch)
    };
    match result {
        Ok(payload) => json!({"ok":true,"result":payload}),
        Err(reason) => json!({"ok":false,"error":reason}),
    }
    .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn no_cross_account_revival() {
        let a = Goldy::new("one").unwrap().snapshot().unwrap();
        assert!(Goldy::restore("two", &a).is_err());
        assert!(Goldy::new("").is_err());
        assert!(Goldy::restore("one", &a).is_ok());
    }
    #[test]
    fn never_trust_a_voice_flag_or_leak_malformed_input() {
        for text in [
            r#"{"op":"typed","owner":"x","text":"tap","verified":true,"now_ms":1,"offset_minutes":0}"#,
            r#"{"op":"verified_voice","text":"open"}"#,
            "secret code 123456",
        ] {
            let response: Value = serde_json::from_str(&dispatch_json(text)).unwrap();
            assert_eq!(response["ok"], false);
            assert!(!response.to_string().contains("123456"));
        }
    }
}
