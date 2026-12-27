//! Local-only, bounded JSON operations. A serialized object never grants click or voice authority.
use crate::{
    Command, Mode, parse, replay, safety, simulate,
    workshop::{Topic, Workshop},
};
use serde::Deserialize;
use serde_json::{Value, json};

const LIMIT: usize = 65536;
const MAX_STEPS: usize = 128;
#[derive(Deserialize)]
#[serde(tag = "op", rename_all = "snake_case", deny_unknown_fields)]
enum Local {
    Parse {
        text: String,
        #[serde(default)]
        active: bool,
    },
    Practice {
        commands: Vec<String>,
    },
    Replay {
        commands: Vec<String>,
        #[serde(default = "guide")]
        mode: Mode,
    },
    Workshop {
        topic: Topic,
        commands: Vec<String>,
    },
}
fn guide() -> Mode {
    Mode::Guide
}
fn local(request: Local) -> Option<Value> {
    match request {
        Local::Parse { text, active } => {
            // Diagnostic parse results disclose command type, never the body of an edit.
            let cmd = parse(&text, active);
            if let Some(Command::Edit { replace, .. }) = cmd {
                return Some(json!({"kind":"edit","replace":replace}));
            }
            Some(json!(cmd))
        }
        Local::Replay { commands, mode } => {
            if commands.len() > MAX_STEPS {
                return None;
            }
            Some(json!(replay(&commands, mode)))
        }
        Local::Practice { commands } => {
            if commands.len() > MAX_STEPS {
                return None;
            }
            Some(json!(simulate(&commands)))
        }
        Local::Workshop { topic, commands } => {
            if commands.len() > MAX_STEPS || commands.iter().any(|s| safety::malformed(s)) {
                return None;
            }
            let mut lesson = Workshop::new(topic);
            let mut result = vec![lesson.board()];
            result.extend(commands.iter().map(|s| lesson.request(s)));
            Some(json!(result))
        }
    }
}
pub fn handle_json(request: &str) -> String {
    if request.len() <= LIMIT
        && let Some(result) = serde_json::from_str(request).ok().and_then(local)
    {
        return json!({"ok":true,"result":result}).to_string();
    }
    r#"{"ok":false,"error":"Invalid local cursor request."}"#.into()
}
