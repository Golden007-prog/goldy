//! A separate offline lesson picker. All controls select fixed examples.
//! There is no recipient, file chooser, payment, clipboard or service callback.
use crate::{Command, parse};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Topic {
    #[default]
    Message,
    Shopping,
    Travel,
    Work,
    Reading,
    Gestures,
    LargeText,
}
impl Topic {
    pub const ALL: [Self; 7] = [
        Self::Message,
        Self::Shopping,
        Self::Travel,
        Self::Work,
        Self::Reading,
        Self::Gestures,
        Self::LargeText,
    ];
    pub fn title(self) -> &'static str {
        match self {
            Self::Message => "Message",
            Self::Shopping => "Compare prices",
            Self::Travel => "Travel",
            Self::Work => "Work",
            Self::Reading => "Reading",
            Self::Gestures => "Gestures",
            Self::LargeText => "Larger letters",
        }
    }
    pub fn steps(self) -> &'static [&'static str] {
        match self {
            Self::Message => &[
                "Find the attachment button",
                "Write a sample reply",
                "Make it warmer",
                "Leave it as a draft",
            ],
            Self::Shopping => &[
                "Show delivery fees",
                "Compare delivered prices",
                "Draft a reminder",
            ],
            Self::Travel => &["Show another route", "Compare routes", "Draft a trip note"],
            Self::Work => &[
                "Sort by attendance",
                "Make a bar chart",
                "Keep the title and shorten the rest",
            ],
            Self::Reading => &[
                "Select the sentence",
                "Explain the sentence",
                "Draft a study note",
            ],
            Self::Gestures => &["Show where to swipe", "Preview a drag", "Show how to zoom"],
            Self::LargeText => &[
                "Find Font size",
                "Make the sample larger",
                "Compare the sizes",
            ],
        }
    }
}

#[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum Language {
    #[default]
    English,
    Hindi,
    Bengali,
}
#[derive(Debug, Default, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(default, deny_unknown_fields)]
pub struct Preferences {
    pub language: Language,
    pub prefer_quick: bool,
    pub large_type: bool,
}
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Offer {
    pub name: &'static str,
    pub price: u32,
    pub delivery: u32,
    pub minutes: u16,
}
impl Offer {
    pub fn new(name: &'static str, price: u32, delivery: u32, minutes: u16) -> Option<Self> {
        (price <= 99_999 && delivery <= 99_999 && (1..=1440).contains(&minutes)).then_some(Self {
            name,
            price,
            delivery,
            minutes,
        })
    }
    pub fn total(&self) -> u64 {
        u64::from(self.price) + u64::from(self.delivery)
    }
}

pub fn compare(a: &Offer, b: &Offer, quick: bool) -> String {
    let cost = a.total().abs_diff(b.total());
    let time = a.minutes.abs_diff(b.minutes);
    if cost == 0 && time == 0 {
        return "Same cost and time. Choose either.".into();
    }
    let by_time = time > 0 && (quick || cost == 0);
    let first = if by_time {
        a.minutes < b.minutes
    } else {
        a.total() < b.total()
    };
    let (winner, other) = if first { (a, b) } else { (b, a) };
    let trade = match () {
        _ if cost == 0 => "at the same cost".into(),
        _ if time == 0 => "in the same time".into(),
        _ if by_time && winner.total() > other.total() => format!("but costs ₹{cost} more"),
        _ if by_time => format!("and saves ₹{cost}"),
        _ if winner.minutes > other.minutes => format!("but takes {time} minutes longer"),
        _ => format!("and saves {time} minutes"),
    };
    let savings = if by_time {
        format!("{time} minutes")
    } else {
        format!("₹{cost}")
    };
    format!("{} saves {savings} {trade}.", winner.name)
}

#[derive(Debug, Default, Clone, PartialEq, Eq)]
pub struct Workshop {
    topic: Topic,
    step: usize,
    prefs: Preferences,
    draft: String,
    preview: Option<String>,
    previous: Option<String>,
    redo: Option<String>,
    seven: bool,
    stopped: bool,
}

/// Read-only board for native UI bindings.
#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct Board {
    pub topic: Topic,
    pub title: &'static str,
    pub step: usize,
    pub total: usize,
    pub next: Option<&'static str>,
    pub preferences: Preferences,
    pub hint: String,
    pub offers: Option<[Offer; 2]>,
    pub comparison: Option<String>,
    pub sentence: Option<&'static str>,
    pub attendance: Option<[(&'static str, u8); 3]>,
    pub draft: String,
    pub preview: Option<String>,
    pub can_undo: bool,
    pub can_redo: bool,
    pub stopped: bool,
}
impl Workshop {
    pub fn new(topic: Topic) -> Self {
        Self {
            topic,
            ..Self::default()
        }
    }
    pub fn switch(&mut self, topic: Topic) {
        if !self.stopped {
            *self = Self {
                topic,
                prefs: self.prefs,
                ..Self::default()
            };
        }
    }
    pub fn preferences(&mut self, value: Preferences) {
        if self.stopped {
            return;
        }
        let affected = match self.topic {
            Topic::Reading => value.language != self.prefs.language,
            Topic::Travel | Topic::Shopping => value.prefer_quick != self.prefs.prefer_quick,
            _ => false,
        };
        if affected && self.step >= 2 {
            self.switch(self.topic);
            self.step = 2;
        }
        self.prefs = value;
    }
    pub fn next(&self) -> Option<&'static str> {
        if self.stopped {
            return None;
        }
        self.topic.steps().get(self.step).copied()
    }
    fn offers(&self) -> [Offer; 2] {
        if self.topic == Topic::Travel {
            [
                Offer {
                    name: "Lake road",
                    price: 95,
                    delivery: 0,
                    minutes: 38,
                },
                Offer {
                    name: "Express bus",
                    price: 120,
                    delivery: 0,
                    minutes: 23,
                },
            ]
        } else {
            [
                Offer {
                    name: "Market",
                    price: 230,
                    delivery: 55,
                    minutes: 25,
                },
                Offer {
                    name: "Bookshop",
                    price: 265,
                    delivery: 0,
                    minutes: 45,
                },
            ]
        }
    }
    fn comparison(&self) -> String {
        let [a, b] = self.offers();
        compare(&a, &b, self.prefs.prefer_quick)
    }
    fn explanation(&self) -> &'static str {
        match self.prefs.language {
            Language::English => "Leaves use sunlight to make sugar from water and carbon dioxide.",
            Language::Bengali => "পাতা সূর্যের আলো ব্যবহার করে জল ও কার্বন ডাইঅক্সাইড থেকে শর্করা তৈরি করে।",
            Language::Hindi => "पत्तियाँ धूप की मदद से पानी और कार्बन डाइऑक्साइड से शर्करा बनाती हैं।",
        }
    }
    fn hint(&self) -> String {
        use Topic::*;
        if self.stopped {
            return "Stopped.".into();
        }
        match (self.topic, self.step) {
            (Message, 0) => "In a chat, look beside the message box.",
            (Message, 1) => "A paperclip opens attachments. Choose files and recipients yourself.",
            (Message, 2) => "Preview a friendlier version before changing anything.",
            (Message, _) => "Review the time. The sample has no recipient or Send button.",
            (Shopping | Travel, 0) => "Compare the two samples before choosing.",
            (Shopping | Travel, 1) => "Try a different priority to see what changes.",
            (Shopping | Travel, _) => return self.comparison(),
            (Work, 0) => "Sort a column to see the highest value first.",
            (Work, 1) => "The busiest day was Tuesday.",
            (Work, _) => "Longer bars mean more people. The title stays the same.",
            (Reading, 0) => "Choose a sentence before asking for help.",
            (Reading, 1) => "The underline marks what to explain.",
            (Reading, _) => self.explanation(),
            (Gestures, 0) => "Watch the path first. Your phone stays under your control.",
            (Gestures, 1) => "Swipe up inside the list to see the next rows.",
            (Gestures, 2) => "Hold the first item, move to the second position, then release.",
            (Gestures, _) => "Place two fingers together and spread them apart to zoom in.",
            (LargeText, 0) => "Open Settings yourself and look under Display.",
            (LargeText, 1) => "Find Font size. The name can vary by phone.",
            (LargeText, _) => {
                "Move the slider right to enlarge letters. Only this example changed."
            }
        }
        .into()
    }
    pub fn board(&self) -> Board {
        let prices = matches!(self.topic, Topic::Travel | Topic::Shopping);
        Board {
            topic: self.topic,
            title: self.topic.title(),
            step: self.step,
            total: self.topic.steps().len(),
            next: self.next(),
            preferences: self.prefs,
            hint: self.hint(),
            offers: prices.then(|| self.offers()),
            comparison: (prices && self.step >= 2).then(|| self.comparison()),
            sentence: (self.topic == Topic::Reading)
                .then_some("Plants turn light energy into chemical energy."),
            attendance: (self.topic == Topic::Work).then(|| {
                let mut values = [("Monday", 14), ("Tuesday", 23), ("Wednesday", 18)];
                if self.step > 0 {
                    values.sort_by_key(|&(_, count)| std::cmp::Reverse(count));
                }
                values
            }),
            draft: self.draft.clone(),
            preview: self.preview.clone(),
            can_undo: self.preview.is_none()
                && self.previous.is_some()
                && (self.next().is_some() || self.topic != Topic::Message),
            can_redo: self.preview.is_none() && self.redo.is_some(),
            stopped: self.stopped,
        }
    }
    fn advance(&mut self) {
        if self.preview.is_some() || self.next().is_none() {
            return;
        }
        let time = if self.seven { "seven" } else { "six" };
        let preview = match (self.topic, self.step) {
            (Topic::Message, 1) => format!("I’ll arrive at {time}."),
            (Topic::Message, 2) => {
                format!("Hi! I’ll be there at {time}. Looking forward to seeing you.")
            }
            (Topic::Travel, 2) => format!("Check the route before leaving. {}", self.comparison()),
            (Topic::Shopping, 2) => {
                format!("Check the delivered price tomorrow. {}", self.comparison())
            }
            (Topic::Reading, 2) => format!("Photosynthesis\n{}", self.explanation()),
            (Topic::Work, 2) => "Attendance\nTuesday led with 23 people.".into(),
            _ => {
                self.step += 1;
                return;
            }
        };
        self.preview = Some(preview);
    }

    /// Exact, fixed sample controls only. A stale button label cannot advance the next step.
    pub fn request(&mut self, text: &str) -> Board {
        if self.stopped {
            return self.board();
        }
        if parse(text, false) == Some(Command::Stop) {
            *self = Self {
                stopped: true,
                ..Self::default()
            };
            return self.board();
        }
        if self
            .next()
            .is_some_and(|next| next.eq_ignore_ascii_case(text.trim()))
        {
            self.advance();
            return self.board();
        }
        match text.trim().to_ascii_lowercase().as_str() {
            "apply" | "apply to sample" if self.preview.is_some() && self.next().is_some() => {
                if let Some(approved) = self.preview.take() {
                    self.previous = Some(std::mem::replace(&mut self.draft, approved));
                    self.redo = None;
                    self.step += 1;
                }
            }
            "discard" | "discard preview" => self.preview = None,
            "undo" | "undo sample edit" if self.board().can_undo && self.step > 0 => {
                if let Some(previous) = self.previous.take() {
                    self.redo = Some(std::mem::replace(&mut self.draft, previous));
                    self.step -= 1;
                }
            }
            "redo" | "redo sample edit" if self.board().can_redo => {
                if let Some(redo) = self.redo.take() {
                    self.previous = Some(std::mem::replace(&mut self.draft, redo));
                    self.step += 1;
                }
            }
            choice @ ("change to seven" | "change to six")
                if self.topic == Topic::Message
                    && matches!(self.step, 2 | 3)
                    && self.preview.is_none() =>
            {
                let seven = choice.ends_with("seven");
                if seven != self.seven {
                    self.draft = if seven {
                        self.draft.replace("six", "seven")
                    } else {
                        self.draft.replace("seven", "six")
                    };
                    self.seven = seven;
                    self.previous = None;
                    self.redo = None;
                }
            }
            "reset" | "reset this lesson" => self.switch(self.topic),
            "forget lesson preferences" => self.preferences(Preferences::default()),
            "english" => self.preferences(Preferences {
                language: Language::English,
                ..self.prefs
            }),
            "hindi" => self.preferences(Preferences {
                language: Language::Hindi,
                ..self.prefs
            }),
            "bengali" => self.preferences(Preferences {
                language: Language::Bengali,
                ..self.prefs
            }),
            "prefer less time" => self.preferences(Preferences {
                prefer_quick: true,
                ..self.prefs
            }),
            "prefer lower cost" => self.preferences(Preferences {
                prefer_quick: false,
                ..self.prefs
            }),
            "use larger lesson text" => self.preferences(Preferences {
                large_type: true,
                ..self.prefs
            }),
            "use standard lesson text" => self.preferences(Preferences {
                large_type: false,
                ..self.prefs
            }),
            _ => (),
        }
        self.board()
    }
}
