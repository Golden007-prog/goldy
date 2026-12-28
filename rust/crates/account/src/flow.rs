//! This object lives on one worker thread. Only a verified identity, browser
//! destination, or a generic status can reach the UI. All input is untrusted.
use crate::{Failure, Grant, Pending, Session};
use zeroize::Zeroizing;

pub trait Vault {
    fn read(&self, key: &str) -> Result<Option<Zeroizing<String>>, Failure>;
    fn write(&self, key: &str, data: Option<&str>) -> Result<(), Failure>;
}

pub enum Operation {
    Restore,
    Ask {
        owner: String,
        text: String,
        locale: String,
    },
    Begin,
    Callback(Zeroizing<String>),
    Cancel,
    SignOut,
}

pub struct Identity {
    pub owner: String,
    pub email: String,
    pub expires: u64,
}

pub enum Outcome {
    SignedOut,
    Waiting { launch: Option<String>, until: u64 },
    Active(Identity),
    Answer { owner: String, text: String },
}

pub struct Flow<T> {
    store: T,
    session: Option<Session>,
    #[cfg(test)]
    reply: Option<Vec<u8>>,
}

impl<T: Vault> Flow<T> {
    pub fn new(store: T) -> Self {
        Self {
            store,
            session: None,
            #[cfg(test)]
            reply: None,
        }
    }
    fn exchange(
        &mut self,
        grant: Grant,
        now: u64,
        valid: &impl Fn() -> bool,
    ) -> Result<Session, Failure> {
        #[cfg(test)]
        {
            let _ = valid;
            crate::parse_reply(
                self.reply.as_deref().unwrap_or_default(),
                grant.expected.as_deref(),
                now,
            )
        }
        #[cfg(not(test))]
        {
            grant.exchange(now, valid)
        }
    }
    fn accept(
        &mut self,
        grant: Grant,
        now: u64,
        valid: &impl Fn() -> bool,
    ) -> Result<Outcome, Failure> {
        if !valid() {
            return Err(Failure::Cancelled);
        }
        let session = self.exchange(grant, now, valid)?;
        if !valid() {
            return Err(Failure::Cancelled);
        }
        self.store.write("session", Some(&session.seal_input()))?;
        if !valid() {
            self.store.write("session", None)?;
            return Err(Failure::Cancelled);
        }
        let identity = Identity {
            owner: session.user_id.clone(),
            email: session.email.clone(),
            expires: session.expires,
        };
        self.session = Some(session);
        Ok(Outcome::Active(identity))
    }

    /// Command order is serialized. The owner of the worker advances its
    /// generation on cancel or logout, including during a network exchange.
    pub fn run(
        &mut self,
        op: Operation,
        now: u64,
        valid: impl Fn() -> bool,
    ) -> Result<Outcome, Failure> {
        if !valid() {
            return Err(Failure::Cancelled);
        }
        match op {
            Operation::Ask {
                owner,
                text,
                locale,
            } => {
                let text = Zeroizing::new(text);
                let session = self.session.as_ref().ok_or(Failure::Rejected)?;
                let mut answer = crate::answer::ask(
                    session,
                    &owner,
                    &text,
                    &locale,
                    now,
                    &valid,
                    #[cfg(test)]
                    self.reply.as_deref(),
                )?;
                if !valid() {
                    return Err(Failure::Cancelled);
                }
                Ok(Outcome::Answer {
                    owner,
                    text: std::mem::take(&mut *answer),
                })
            }
            Operation::Restore => {
                self.session = None;
                if let Some(saved) = self.store.read("session")? {
                    let result =
                        Grant::renew(&saved).and_then(|grant| self.accept(grant, now, &valid));
                    if matches!(result, Err(Failure::Rejected)) {
                        self.session = None;
                        self.store.write("session", None)?;
                    }
                    return result;
                }
                if let Some(value) = self.store.read("pending")? {
                    if let Some(p) = Pending::restore(&value, now) {
                        return Ok(Outcome::Waiting {
                            launch: None,
                            until: p.expires(),
                        });
                    }
                    self.store.write("pending", None)?;
                }
                Ok(Outcome::SignedOut)
            }
            Operation::Begin => {
                if self.session.is_some() || self.store.read("session")?.is_some() {
                    return Err(Failure::Interrupted);
                }
                let p = Pending::begin(now)?;
                self.store.write("pending", Some(&p.seal_input()))?;
                Ok(Outcome::Waiting {
                    launch: Some(p.url()),
                    until: p.expires(),
                })
            }
            Operation::Callback(link) => {
                if self.session.is_some() {
                    return Err(Failure::Rejected);
                }
                let Some(data) = self.store.read("pending")? else {
                    return Err(Failure::Expired);
                };
                let pending = Pending::restore(&data, now).ok_or(Failure::Expired)?;
                let grant = pending.finish(&link, now)?;
                // No credential from a link is stored. Consume the one-use code at the
                // server and revoke the pending attempt before accepting an identity.
                let result = self.accept(grant, now, &valid);
                if result.is_ok()
                    && let Err(failure) = self.store.write("pending", None)
                {
                    self.session = None;
                    self.store.write("session", None)?;
                    return Err(failure);
                }
                result
            }
            Operation::Cancel => {
                self.session = None;
                self.store.write("pending", None)?;
                Ok(Outcome::SignedOut)
            }
            Operation::SignOut => {
                let previous = self.session.take();
                self.store.write("pending", None)?;
                self.store.write("session", None)?;
                if let Some(previous) = previous {
                    #[cfg(not(test))]
                    std::thread::spawn(move || {
                        let _ = previous.end();
                    });
                    #[cfg(test)]
                    drop(previous);
                }
                Ok(Outcome::SignedOut)
            }
        }
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    use std::{
        cell::{Cell, RefCell},
        collections::HashMap,
    };
    #[derive(Default)]
    struct Memory(RefCell<HashMap<String, String>>);
    impl Vault for Memory {
        fn read(&self, key: &str) -> Result<Option<Zeroizing<String>>, Failure> {
            Ok(self.0.borrow().get(key).cloned().map(Zeroizing::new))
        }
        fn write(&self, key: &str, value: Option<&str>) -> Result<(), Failure> {
            let mut map = self.0.borrow_mut();
            if let Some(data) = value {
                map.insert(key.to_owned(), data.to_owned());
            } else {
                map.remove(key);
            }
            Ok(())
        }
    }
    fn callback() -> Operation {
        Operation::Callback(Zeroizing::new(
            "goldensankalp://auth/callback?code=fake-code-123456789012345".into(),
        ))
    }
    #[test]
    fn cold_callback_is_one_use_and_binds_restored_owner() {
        let mut start = Flow::new(Memory::default());
        assert!(matches!(
            start.run(Operation::Begin, 10, || true),
            Ok(Outcome::Waiting {
                launch: Some(_),
                ..
            })
        ));
        let mut client = Flow::new(start.store);
        assert!(matches!(
            client.run(Operation::Restore, 11, || true),
            Ok(Outcome::Waiting { launch: None, .. })
        ));
        client.reply = Some(crate::tests::fixture().to_string().into_bytes());
        let Ok(Outcome::Active(who)) = client.run(callback(), 12, || true) else {
            panic!("session missing")
        };
        assert!(client.store.read("pending").unwrap().is_none());
        assert!(client.run(callback(), 13, || true).is_err());
        let mut returning = Flow::new(client.store);
        let mut reply = crate::tests::fixture();
        reply["refresh_token"] = serde_json::json!("next.rotation.value");
        returning.reply = Some(reply.to_string().into_bytes());
        let Ok(Outcome::Active(same)) = returning.run(Operation::Restore, 20, || true) else {
            panic!("restore failed")
        };
        assert_eq!(same.owner, who.owner);
        assert!(
            returning
                .store
                .read("session")
                .unwrap()
                .unwrap()
                .contains("next.rotation.value")
        );
        assert!(matches!(
            returning.run(Operation::SignOut, 21, || true),
            Ok(Outcome::SignedOut)
        ));
        assert!(returning.store.0.borrow().is_empty());
    }
    #[test]
    fn cancellation_while_exchanging_or_writing_never_persists_an_account() {
        for stop_at in [2, 3] {
            let mut client = Flow::new(Memory::default());
            client.run(Operation::Begin, 10, || true).unwrap();
            client.reply = Some(crate::tests::fixture().to_string().into_bytes());
            let checks = Cell::new(0);
            assert!(matches!(
                client.run(callback(), 11, || {
                    let count = checks.get();
                    checks.set(count + 1);
                    count < stop_at
                }),
                Err(Failure::Cancelled)
            ));
            assert!(client.store.read("session").unwrap().is_none());
            client.run(Operation::Cancel, 12, || true).unwrap();
            assert!(client.run(callback(), 13, || true).is_err());
        }
    }
    #[test]
    fn account_questions_never_restore_a_session_or_write_a_question_to_the_vault() {
        let mut flow = Flow::new(Memory::default());
        let active = crate::parse_reply(
            &serde_json::to_vec(&crate::tests::fixture()).unwrap(),
            None,
            0,
        )
        .unwrap();
        let owner = active.user_id.clone();
        let ask = |id: String| Operation::Ask {
            owner: id,
            text: "Why is the sky blue?".into(),
            locale: "en-IN".into(),
        };
        assert!(matches!(
            flow.run(ask(owner.clone()), 12, || true),
            Err(Failure::Rejected)
        ));
        flow.session = Some(active);
        flow.reply=Some(serde_json::json!({"ok":true,"replyText":"Light scatters.","nativeSpokenText":"Light scatters.",
           "audioBase64":null,"targetRoute":"goldy","suggestedQuickAction":"","safetyPause":false}).to_string().into_bytes());
        assert!(matches!(
            flow.run(ask("someone".into()), 12, || true),
            Err(Failure::Rejected)
        ));
        assert!(
            matches!(flow.run(ask(owner.clone()),12,||true),Ok(Outcome::Answer{owner:who,text}) if who==owner && text=="Light scatters.")
        );
        assert!(matches!(
            flow.run(ask(owner.clone()), 3600, || true),
            Err(Failure::Expired)
        ));
        assert!(flow.store.0.borrow().is_empty());
        flow.run(Operation::SignOut, 3601, || true).unwrap();
        assert!(matches!(
            flow.run(ask(owner), 3602, || true),
            Err(Failure::Rejected)
        ));
    }
}
