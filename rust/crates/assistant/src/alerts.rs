//! Local-only public alert triage. Raw notifications are borrowed for one call and never
//! serialized, echoed in the digest, persisted, forwarded to a model, or parsed as commands.
use crate::{Session, State, catalog, redact_otp, sensitive_label};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Reason {
    Important,
    MissedCall,
    Urgent,
    Due,
    Change,
    Mention,
    Task,
    Reply,
    Meeting,
    Delivery,
    Travel,
    Reminder,
    Question,
    Weather,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Sender {
    Any,
    Direct,
    Group,
    App,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Priority {
    Any,
    High,
    Normal,
    Quiet,
}
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Rule {
    pub package: String,
    pub reason: Reason,
    pub priority: Priority,
    pub age_minutes: u16,
    pub sender: Sender,
    pub buttons: Option<bool>,
}

pub struct Notice<'a> {
    pub key: &'a str,
    pub package: &'a str,
    pub posted_ms: i64,
    pub importance: u8,
    pub sender: Sender,
    pub has_buttons: bool,
    pub public: bool,
    pub same_user: bool,
    pub body: &'a str,
    pub extra: &'a str,
}

/// The host must fetch new permission, profile and lock state for each call.
pub struct Access {
    pub granted: bool,
    pub unlocked: bool,
    pub personal_profile: bool,
}

#[derive(Debug, PartialEq, Eq, Serialize)]
pub struct Summary {
    pub items: Vec<Item>,
    pub total: usize,
    pub high_priority: usize,
    pub next_expiry_ms: Option<i64>,
}
#[derive(Debug, PartialEq, Eq, Serialize)]
pub struct Item {
    pub app: &'static str,
    pub reason: Reason,
    pub age_minutes: i64,
    pub high_priority: bool,
}

struct Profile {
    app: &'static str,
    people: bool,
    allowed: Vec<Reason>,
}
fn parse_tag(name: &str) -> Reason {
    serde_json::from_str(&format!("\"{name}\"")).expect("checked-in reason")
}
static PROFILES: LazyLock<HashMap<&'static str, Profile>> = LazyLock::new(|| {
    let mut profiles = HashMap::new();
    for raw in include_str!("../data/alert_profiles.tsv").lines() {
        let mut fields = raw.split('\t');
        let app = fields.next().unwrap();
        let people = fields.next() == Some("true");
        let tags = fields.next().unwrap();
        for definition in catalog::apps().iter().filter(|a| a.name == app) {
            profiles.insert(
                definition.package,
                Profile {
                    app,
                    people,
                    allowed: tags.split('|').map(parse_tag).collect(),
                },
            );
        }
    }
    profiles
});
static TAGS: LazyLock<Vec<(Reason, regex::Regex)>> = LazyLock::new(|| {
    include_str!("../data/alert_tags.tsv")
        .lines()
        .map(|line| {
            let (key, labels) = line.split_once('\t').unwrap();
            let terms = labels
                .split('|')
                .map(regex::escape)
                .collect::<Vec<_>>()
                .join("|");
            (
                parse_tag(key),
                regex::Regex::new(&format!(
                    r"(?:^|[^\p{{L}}\p{{M}}])(?:{terms})(?:$|[^\p{{L}}\p{{M}}])"
                ))
                .unwrap(),
            )
        })
        .collect()
});

impl Rule {
    pub fn supported(&self) -> bool {
        matches!(
            self.age_minutes,
            5 | 15 | 30 | 60 | 120 | 240 | 480 | 720 | 1440 | 2880
        ) && PROFILES.get(self.package.as_str()).is_some_and(|profile| {
            (profile.people || self.sender == Sender::Any)
                && (self.reason == Reason::Important || profile.allowed.contains(&self.reason))
        })
    }
    fn matches(&self, item: &Notice, reason: Reason, now: i64) -> bool {
        self.package == item.package
            && (self.reason == Reason::Important || self.reason == reason)
            && (self.sender == Sender::Any || self.sender == item.sender)
            && self.buttons.is_none_or(|yes| item.has_buttons == yes)
            && now - item.posted_ms < i64::from(self.age_minutes) * 60_000
            && match self.priority {
                Priority::Any => true,
                Priority::High => item.importance >= 4,
                Priority::Normal => item.importance == 3,
                Priority::Quiet => item.importance <= 2,
            }
    }
}

fn classified(body: &str) -> Option<String> {
    let text: String = body.nfkc().collect::<String>().to_lowercase();
    if text.contains(['₹','$','€','£','¥','@']) || text.contains("://") || sensitive_label(&text)
        || redact_otp(&text)!=text || pattern!(r"\p{Cf}|(?:\p{Nd}[\s\p{P}]*){4}").is_match(&text)
        || pattern!(r"(?:^|[^\p{L}\p{M}])(?:o\W*t\W*p|pin|cvv|cvc|login|log in|sign in|signin|verification|verify|code|passcode|security|authentication|authenticate|two factor|2fa|mfa|password|reset|account|banking|debited|credited|transaction|balance|paid|refund|billed|invoice|purchase|credentials?|access key|token|passkey|magic link|log-in|sign-in|rupee|paisa|rs|card|cash|upi|payment|amount|rupees?|inr|withdrawal|deposit|recharge|credit|debit|नेटबैंकिंग|रुपये|राशि|खाता|भुगतान|पासकोड|कोड|ओटीपी|पैसे|बैंक|লেনদেন|টাকা|পাসওয়ার্ড|ওটিপি|কোড|ব্যাংক|পেমেন্ট|promo|marketing|coupon|flash sale|offer ends|deal ends|discount|unsubscribe)(?:$|[^\p{L}\p{M}])").is_match(&text){
        return None;
    }
    Some(text)
}

impl State {
    /// Require an explicit local settings edit. Empty rules revoke all approved apps.
    pub fn set_alert_rules(&mut self, session: &Session, mut rules: Vec<Rule>) -> bool {
        if session.is_voice()
            || session.account != self.account
            || !self.valid()
            || rules.len() > 256
            || !rules.iter().all(Rule::supported)
        {
            return false;
        }
        let mut unique = Vec::new();
        for rule in rules.drain(..) {
            if !unique.contains(&rule) {
                unique.push(rule);
            }
        }
        self.settings.alert_rules = unique;
        true
    }

    pub fn public_alerts(
        &self,
        session: &Session,
        access: &Access,
        notices: &[Notice],
    ) -> Option<Summary> {
        let rules = &self.settings.alert_rules;
        if session.account != self.account
            || !self.valid()
            || !access.granted
            || !access.unlocked
            || !access.personal_profile
            || rules.is_empty()
            || notices.len() > 2048
            || session.now_ms < 1
        {
            return None;
        }
        let now = session.now_ms;
        let mut seen = HashSet::new();
        let mut selected = Vec::new();
        let mut expiry = None;
        for n in notices {
            if !n.public
                || !n.same_user
                || n.key.trim().is_empty()
                || n.key.len() > 256
                || n.sender == Sender::Any
                || n.body.trim().is_empty()
                || !(1..=now).contains(&n.posted_ms)
                || !(1..=5).contains(&n.importance)
                || n.body.encode_utf16().count() + n.extra.encode_utf16().count() > 4096
                || !rules.iter().any(|rule| rule.package == n.package)
            {
                continue;
            }
            let Some(profile) = PROFILES.get(n.package) else {
                continue;
            };
            let Some(text) = classified(&format!("{} {}", n.body, n.extra)) else {
                continue;
            };
            let mut reason = None;
            for (tag, words) in TAGS.iter() {
                if !profile.allowed.contains(tag)
                    || !(words.is_match(&text)
                        || (*tag == Reason::Question && text.contains(['?', '؟'])))
                {
                    continue;
                }
                for rule in rules.iter().filter(|rule| rule.matches(n, *tag, now)) {
                    reason = Some(reason.unwrap_or(*tag).min(*tag));
                    if let Some(expires) = n
                        .posted_ms
                        .checked_add(i64::from(rule.age_minutes) * 60_000)
                    {
                        expiry = Some(expiry.unwrap_or(expires).min(expires));
                    }
                }
            }
            if let Some(reason) = reason
                && seen.insert(n.key)
            {
                selected.push((
                    std::cmp::Reverse(n.importance),
                    reason,
                    std::cmp::Reverse(n.posted_ms),
                    profile.app,
                ));
            }
        }
        selected.sort_unstable();
        let high_priority = selected.iter().filter(|x| x.0.0 >= 4).count();
        let total = selected.len();
        let items = selected
            .into_iter()
            .take(20)
            .map(|(importance, reason, posted, app)| Item {
                app,
                reason,
                age_minutes: (now - posted.0) / 60000,
                high_priority: importance.0 >= 4,
            })
            .collect();
        Some(Summary {
            items,
            total,
            high_priority,
            next_expiry_ms: expiry,
        })
    }
}
