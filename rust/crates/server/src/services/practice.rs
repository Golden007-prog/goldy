//! Exercises use only immutable catalog IDs. Answers are checked locally.
use super::{Locale, Value, json, parse, routine, text};
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Serialize, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Tool {
    Sequence,
    Match,
    Repair,
    Sort,
    Complete,
    Dialogue,
    Repeat,
    Privacy,
    Investigate,
    Compare,
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
pub struct Practice {
    routine_id: u16,
    tool: Tool,
    locale: Locale,
}

#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct Exercise {
    ok: bool,
    routine_id: u16,
    tool: Tool,
    locale: Locale,
    prompt: String,
    rows: Vec<Row>,
}

#[derive(Serialize, Deserialize, Default)]
#[serde(deny_unknown_fields)]
struct Row {
    text: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    options: Option<Vec<String>>,
    #[serde(skip_serializing_if = "Option::is_none")]
    answer: Option<i8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    detail: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    reason: Option<String>,
}

// A time estimate is prose, even when its first word is also a permission button.
// Keep this grammar closed and limited to feedback. Never accept an arbitrary suffix.
fn feedback(text: &str) -> bool {
    if !text::fits(text, 170) || text.chars().any(char::is_control) {
        return false;
    }
    let note = text.trim().trim_end_matches('.').to_ascii_lowercase();
    let words = note.split_whitespace().collect::<Vec<_>>();
    matches!(
        words.as_slice(),
        ["allow", "time"] | ["allow", "extra" | "more" | "enough", "time"]
    ) || text::exercise(text, 170)
}

impl Row {
    fn valid(&self, gap: bool) -> bool {
        let clean = self.text.replace("___", "blank");
        self.text.matches("___").count() == usize::from(gap)
            && text::exercise(&clean, 162)
            && self.reason.as_deref().is_none_or(feedback)
            && self.detail.as_ref().is_none_or(|s| text::exercise(s, 160))
            && self.options.as_ref().is_none_or(|items| {
                text::distinct(items.iter().map(String::as_str))
                    && items.iter().all(|s| text::exercise(s, 105))
            })
    }
    fn choices(&self, count: usize) -> bool {
        self.reason.is_some()
            && self.detail.is_none()
            && self
                .options
                .as_ref()
                .is_some_and(|items| items.len() == count)
            && self.answer.is_some_and(|n| n >= 0 && (n as usize) < count)
    }
}

fn sequence(rows: &[Row]) -> bool {
    if rows.len() != 3
        || rows
            .iter()
            .any(|r| r.detail.is_some() || r.reason.is_none() || r.options.is_some())
    {
        return false;
    }
    // Exactly one first card, then one unique successor at every step. Reject cycles.
    let mut parent = -1;
    let mut visited = [false; 3];
    for _ in 0..3 {
        let mut next = rows
            .iter()
            .enumerate()
            .filter(|(_, r)| r.answer == Some(parent));
        let Some((idx, _)) = next.next() else {
            return false;
        };
        if visited[idx] || next.next().is_some() {
            return false;
        }
        visited[idx] = true;
        parent = idx as i8;
    }
    true
}

fn valid_rows(tool: Tool, rows: &[Row], prompt: &str) -> bool {
    use Tool::*;
    if !text::distinct(rows.iter().map(|r| r.text.as_str()))
        || !rows.iter().all(|r| r.valid(tool == Complete))
    {
        return false;
    }
    match tool {
        Sequence => sequence(rows),
        Match | Sort | Complete => {
            let count = if tool == Complete { 2 } else { 3 };
            if rows.len() != count
                || !rows
                    .iter()
                    .all(|r| r.choices(3) && r.options == rows[0].options)
            {
                return false;
            }
            let mut used = [false; 3];
            for row in rows {
                let index = row.answer.unwrap() as usize;
                if used[index] {
                    return false;
                }
                used[index] = true;
                let answer = &row.options.as_ref().unwrap()[index];
                if row.text.eq_ignore_ascii_case(answer)
                    || (tool == Complete
                        && row.text.replace("___", answer) != *row.reason.as_ref().unwrap())
                {
                    return false;
                }
            }
            true
        }
        Repair => rows.len() == 2 && rows.iter().all(|r| r.choices(3)),
        Dialogue => rows.len() == 3 && rows.iter().all(|r| r.choices(2)),
        Repeat => {
            rows.len() == 1
                && rows[0].answer.is_none()
                && rows[0].options.is_none()
                && rows[0].detail.is_none()
                && rows[0].reason.is_some()
                && !rows[0].text.chars().any(char::is_numeric)
                && rows[0].text.split_whitespace().count() >= 2
        }
        Privacy | Compare => {
            rows.len() == 4
                && rows.iter().filter(|r| r.answer == Some(0)).count() == 2
                && rows.iter().all(|r| {
                    if r.options.is_some() || r.reason.is_none() || !matches!(r.answer, Some(0 | 1))
                    {
                        return false;
                    }
                    if tool == Compare {
                        return r
                            .detail
                            .as_ref()
                            .is_some_and(|s| (s == &r.text) == (r.answer == Some(0)));
                    }
                    let lower = r.text.to_lowercase();
                    r.detail.is_none()
                        && (r.answer == Some(1)
                            || ![
                                "client",
                                "employer",
                                "personal",
                                "private",
                                "salary",
                                "address",
                                "contact",
                                "location",
                                "names",
                                "customer",
                                "income",
                                "health",
                                "निजी",
                                "ব্যক্তিগত",
                            ]
                            .iter()
                            .any(|s| lower.contains(s)))
                })
        }
        Investigate => {
            if rows.len() != 4
                || !rows[3].choices(3)
                || !rows[..3].iter().all(|r| {
                    r.detail.is_some()
                        && r.options.is_none()
                        && r.reason.is_none()
                        && r.answer.is_none()
                })
            {
                return false;
            }
            let cause = &rows[3].options.as_ref().unwrap()[rows[3].answer.unwrap() as usize];
            text::distinct(rows[..3].iter().filter_map(|r| r.detail.as_deref()))
                && !prompt.to_lowercase().contains(&cause.to_lowercase())
        }
    }
}

impl Practice {
    pub(super) fn parse(v: &Value) -> Option<Self> {
        let request: Self = parse(v)?;
        routine(request.routine_id)?;
        (v["locale"] == request.locale.tag()).then_some(request)
    }

    pub fn topic(&self) -> Option<Value> {
        let r = routine(self.routine_id)?;
        Some(json!({"activity":r.trigger,"title":r.title,"instruction":r.instruction}))
    }

    pub(super) fn response(&self, v: &Value) -> Option<Value> {
        let result: Exercise = parse(v)?;
        if !result.ok
            || result.routine_id != self.routine_id
            || result.locale != self.locale
            || result.tool != self.tool
            || !text::exercise(&result.prompt, 220)
            || !valid_rows(result.tool, &result.rows, &result.prompt)
        {
            return None;
        }
        serde_json::to_value(result).ok()
    }

    /// Convert a checked structured completion to the same exercise shape as
    /// the Edge function. A host chooses a small rotation for reproducible ordering.
    pub fn completion(&self, raw: &Value, rotation: usize) -> Option<Value> {
        use Tool::*;
        let data = super::media::completion_json(raw, 12000)?;
        let get = |key: &str| -> Option<String> {
            let s = data[key].as_str()?;
            let usable = if key.starts_with("impact") || key.starts_with("why") {
                feedback(s)
            } else {
                text::exercise(s, 220)
            };
            usable.then(|| text::clean(s))
        };
        let mut prompt = get("prompt")?;
        let mut rows = vec![];
        let offset = rotation % 3;
        let choice = |source: &Value, keys: &[&str]| -> Option<Row> {
            let read = |k: &str| source[k].as_str().map(text::clean);
            let mut labels = keys[2..]
                .iter()
                .map(|k| read(k))
                .collect::<Option<Vec<_>>>()?;
            let shift = rotation % labels.len();
            labels.rotate_right(shift);
            Some(Row {
                text: read(keys[0])?,
                reason: Some(read(keys[1])?),
                options: Some(labels),
                answer: Some(shift as i8),
                ..Default::default()
            })
        };
        match self.tool {
            Sequence => {
                let order = if rotation.is_multiple_of(2) {
                    [1, 2, 0]
                } else {
                    [2, 0, 1]
                };
                let fields = [
                    ("start", "whyStart"),
                    ("middle", "whyMiddle"),
                    ("end", "whyEnd"),
                ];
                for i in order {
                    let parent = order
                        .iter()
                        .position(|&p| p + 1 == i)
                        .map_or(-1, |p| p as i8);
                    rows.push(Row {
                        text: get(fields[i].0)?,
                        reason: Some(get(fields[i].1)?),
                        answer: Some(parent),
                        ..Default::default()
                    });
                }
            }
            Match | Sort | Complete => {
                let mut pairs = vec![];
                if self.tool == Sort {
                    for (k, field) in [
                        ("fact", "observation"),
                        ("guess", "guess"),
                        ("unknown", "unknown"),
                    ] {
                        pairs.push((
                            get(field)?,
                            get(&format!("{k}Label"))?,
                            get(&format!("{k}Reason"))?,
                        ));
                    }
                    prompt = format!("{prompt} {}", pairs[0].0);
                } else if self.tool == Match {
                    for suffix in ["A", "B", "C"] {
                        pairs.push((
                            get(&format!("term{suffix}"))?,
                            get(&format!("definition{suffix}"))?,
                            get(&format!("example{suffix}"))?,
                        ));
                    }
                } else {
                    for key in ["sentenceA", "sentenceB"] {
                        let sentence = get(key)?;
                        let stem = sentence.trim_end_matches(['.', '!', '?', '।', '॥']);
                        if stem.split_whitespace().count() < 3 {
                            return None;
                        }
                        let word = stem.split_whitespace().next_back()?;
                        if word.chars().any(|c| c.is_numeric()) {
                            return None;
                        }
                        let blank = format!(
                            "{}___{}",
                            &stem[..stem.len() - word.len()],
                            &sentence[stem.len()..]
                        );
                        pairs.push((blank, word.to_owned(), sentence));
                    }
                }
                let mut options = pairs
                    .iter()
                    .map(|(_, answer, _)| answer.clone())
                    .collect::<Vec<_>>();
                if self.tool == Complete {
                    options.push(get("spareWord")?);
                }
                options.rotate_right(offset);
                for (question, answer, reason) in pairs {
                    let n = options.iter().position(|s| s == &answer)?;
                    rows.push(Row {
                        text: question,
                        answer: Some(n as i8),
                        options: Some(options.clone()),
                        reason: Some(reason),
                        detail: None,
                    });
                }
                let len = rows.len();
                rows.rotate_left(rotation % len);
            }
            Repair => {
                rows.push(choice(
                    &data,
                    &[
                        "spotQuestion",
                        "whyWrong",
                        "error",
                        "sensibleA",
                        "sensibleB",
                    ],
                )?);
                rows.push(choice(
                    &data,
                    &[
                        "fixQuestion",
                        "whyBetter",
                        "correction",
                        "ineffectiveA",
                        "ineffectiveB",
                    ],
                )?);
            }
            Dialogue => {
                for field in ["opening", "afterBest", "afterOther"] {
                    rows.push(choice(&data[field], &["text", "reason", "best", "other"])?);
                }
                if rows[0].answer == Some(1) {
                    rows.swap(1, 2);
                }
            }
            Repeat => rows.push(Row {
                text: get("phrase")?,
                reason: Some(get("tip")?),
                ..Default::default()
            }),
            Privacy | Compare => {
                for k in ["A", "B"] {
                    let field = |prefix: &str| get(&format!("{prefix}{k}"));
                    if self.tool == Privacy {
                        for (i, (item, why)) in
                            [("share", "keep"), ("private", "hide")].iter().enumerate()
                        {
                            rows.push(Row {
                                text: field(item)?,
                                reason: Some(field(why)?),
                                answer: Some(i as i8),
                                ..Default::default()
                            });
                        }
                    } else {
                        rows.push(Row {
                            text: field("old")?,
                            reason: Some(field("impact")?),
                            detail: Some(field("new")?),
                            answer: Some(1),
                            options: None,
                        });
                        let fixed = field("fixed")?;
                        rows.push(Row {
                            text: fixed.clone(),
                            reason: Some(field("why")?),
                            detail: Some(fixed),
                            answer: Some(0),
                            options: None,
                        });
                    }
                }
                rows.rotate_left(rotation % 4);
            }
            Investigate => {
                for suffix in ["A", "B", "C"] {
                    rows.push(Row {
                        text: get(&format!("inspect{suffix}"))?,
                        detail: Some(get(&format!("clue{suffix}"))?),
                        ..Default::default()
                    });
                }
                rows.rotate_left(offset);
                rows.push(choice(
                    &data,
                    &[
                        "causeQuestion",
                        "evidence",
                        "cause",
                        "alternativeA",
                        "alternativeB",
                    ],
                )?);
            }
        }
        self.response(&json!({"ok":true,"routineId":self.routine_id,"locale":self.locale,"tool":self.tool,"prompt":prompt,"rows":rows}))
    }
}
