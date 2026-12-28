//! A single worker owns session credentials. The UI can only request a bounded
//! operation, receive an identity, or show a generic failure.
use crate::{
    Client, OWNER, account_device as device,
    editor::Editor,
    login::{self, Action, Phase},
    mic::{Mic, attached},
    studio::Studio,
    unix_ms,
};
use android_activity::AndroidApp;
use eframe::egui;
use goldy_account::{
    Failure,
    flow::{Flow, Identity, Operation, Outcome, Vault},
};
use jni::objects::JString;
use std::{
    path::PathBuf,
    sync::{
        Arc,
        atomic::{AtomicU64, Ordering},
        mpsc::{self, Receiver, Sender},
    },
    time::Duration,
};
use zeroize::Zeroizing;

struct Device(AndroidApp);
impl Vault for Device {
    fn read(&self, key: &str) -> Result<Option<Zeroizing<String>>, Failure> {
        device::read(&self.0, key)
            .map(|o| o.map(Zeroizing::new))
            .map_err(|_| Failure::Interrupted)
    }
    fn write(&self, key: &str, value: Option<&str>) -> Result<(), Failure> {
        device::write(&self.0, key, value).map_err(|_| Failure::Interrupted)
    }
}
fn connected(app: &AndroidApp) -> bool {
    attached(app, |env, activity| {
        let s = env
            .call_method(activity, "getPackageName", "()Ljava/lang/String;", &[])?
            .l()?;
        let value: String = env.get_string(&JString::from(s))?.into();
        Ok(value == "in.goldenskaraoke.goldy.rust.connected")
    })
    .unwrap_or(false)
}

fn now() -> u64 {
    (unix_ms().max(0) as u64) / 1000
}
struct Worker {
    version: Arc<AtomicU64>,
    tx: Sender<(u64, Operation)>,
    rx: Receiver<(u64, Result<Outcome, Failure>)>,
}
impl Worker {
    fn start(app: AndroidApp) -> Self {
        let (tx, requests) = mpsc::channel();
        let (answers, rx) = mpsc::channel();
        let version = Arc::new(AtomicU64::new(0));
        let active = version.clone();
        std::thread::spawn(move || {
            let mut flow = Flow::new(Device(app));
            while let Ok((id, op)) = requests.recv() {
                let valid = || active.load(Ordering::Acquire) == id;
                if !valid() {
                    continue;
                }
                let answer = flow.run(op, now(), valid);
                if valid() && answers.send((id, answer)).is_err() {
                    break;
                }
            }
        });
        Self { version, tx, rx }
    }
    fn send(&self, op: Operation) -> bool {
        let id = self.version.fetch_add(1, Ordering::AcqRel) + 1;
        self.tx.send((id, op)).is_ok()
    }
    fn next(&self) -> Option<Result<Outcome, Failure>> {
        loop {
            match self.rx.try_recv() {
                Ok((id, answer)) if id == self.version.load(Ordering::Acquire) => {
                    return Some(answer);
                }
                Ok(_) => continue,
                Err(mpsc::TryRecvError::Disconnected) => return Some(Err(Failure::Interrupted)),
                Err(mpsc::TryRecvError::Empty) => return None,
            }
        }
    }
}
impl Drop for Worker {
    fn drop(&mut self) {
        self.version.fetch_add(1, Ordering::AcqRel);
    }
}

pub(super) struct AndroidHost {
    app: AndroidApp,
    root: Option<PathBuf>,
    worker: Option<Worker>,
    phase: Phase,
    message: String,
    expires: u64,
    client: Option<Client>,
    awaiting_text: bool,
}
impl AndroidHost {
    pub fn new(app: AndroidApp, root: Option<PathBuf>) -> Self {
        let login = connected(&app);
        let mut host = Self {
            app,
            root,
            worker: None,
            phase: Phase::Checking,
            message: String::new(),
            expires: 0,
            client: None,
            awaiting_text: false,
        };
        if login {
            host.worker = Some(Worker::start(host.app.clone()));
            host.request(Operation::Restore);
        } else {
            host.enter(None);
        }
        host
    }
    fn enter(&mut self, identity: Option<Identity>) {
        let path = self.root.as_ref().map(|root| match &identity {
            Some(who) => root.join("members").join(&who.owner),
            None if self.worker.is_some() => root.join("guest"),
            None => root.to_owned(),
        });
        let owner = identity.as_ref().map_or(OWNER, |who| who.owner.as_str());
        let mut client = Client::for_owner(path, owner);
        client.editor = Some(Editor::new(self.app.clone()));
        client.studio = Some(Studio::new(Mic::new(self.app.clone())));
        self.phase = if let Some(who) = identity {
            self.expires = who.expires;
            client.login_caption = Some(who.email);
            Phase::Member
        } else {
            if self.worker.is_some() {
                client.login_caption = Some(String::new());
            }
            Phase::Offline
        };
        if self.phase == Phase::Member {
            client.message = "Signed in. You can switch accounts in Settings.".into();
        }
        self.client = Some(client);
    }
    fn request(&mut self, op: Operation) {
        self.awaiting_text = false;
        self.phase = if matches!(op, Operation::Callback(_)) {
            Phase::Exchange
        } else {
            Phase::Checking
        };
        self.message.clear();
        if !self.worker.as_ref().is_some_and(|w| w.send(op)) {
            self.phase = Phase::Problem;
            self.message = Failure::Interrupted.message().into();
        }
    }
    fn result(&mut self, result: Result<Outcome, Failure>) {
        match result {
            // A text reply can never establish or renew an account.
            Ok(Outcome::Answer { .. }) => {
                self.phase = Phase::Problem;
            }
            Ok(Outcome::SignedOut) => self.phase = Phase::Welcome,
            Ok(Outcome::Waiting { launch, until }) => {
                self.expires = until;
                self.phase = Phase::Browser;
                if let Some(url) = launch
                    && !device::launch(&self.app, &url)
                {
                    self.request(Operation::Cancel);
                    self.message =
                        "Couldn’t open the browser. Check your default browser and retry.".into();
                }
            }
            Ok(Outcome::Active(who)) => {
                if let Some(client) = &self.client
                    && client.session.owner() == who.owner
                {
                    self.phase = Phase::Member;
                    self.expires = who.expires;
                } else {
                    self.enter(Some(who));
                }
            }
            Err(e) => {
                self.client = None;
                self.message = e.message().into();
                self.phase = if matches!(e, Failure::Interrupted | Failure::Unavailable) {
                    Phase::Problem
                } else {
                    Phase::Welcome
                };
            }
        }
    }
}
impl eframe::App for AndroidHost {
    fn update(&mut self, ctx: &egui::Context, _: &mut eframe::Frame) {
        if matches!(self.phase, Phase::Checking | Phase::Exchange) {
            if let Some(answer) = self.worker.as_ref().and_then(Worker::next) {
                self.result(answer);
            }
            ctx.request_repaint_after(Duration::from_millis(75));
        }
        if self.phase == Phase::Member {
            let remaining = self.expires.saturating_sub(now());
            if remaining <= 30 {
                if let Some(client) = self.client.as_mut() {
                    client.stop();
                }
                self.request(Operation::Restore);
                ctx.request_repaint();
            } else {
                ctx.request_repaint_after(Duration::from_secs(remaining - 30));
            }
        }
        if matches!(self.phase, Phase::Member | Phase::Offline)
            && let Some(client) = &mut self.client
        {
            client.render(ctx);
            if self.phase == Phase::Member
                && let Some(worker) = &self.worker
            {
                use super::Question;
                if self.awaiting_text && !matches!(client.question, Question::Waiting) {
                    // Do not apply a stale answer after editing, navigating or stopping.
                    worker.version.fetch_add(1, Ordering::AcqRel);
                    self.awaiting_text = false;
                }
                if let Some(text) = client.question.take() {
                    let owner = client.session.owner().to_owned();
                    let locale = goldy_core::assistant::reply_language(
                        &text,
                        &client.session.account.assistant.settings.language,
                    );
                    self.awaiting_text = worker.send(Operation::Ask {
                        owner,
                        text,
                        locale,
                    });
                    if !self.awaiting_text {
                        client.question = Question::Idle;
                        client.message = "Couldn’t start a request. Try again.".into();
                    }
                    ctx.request_repaint();
                }
                if self.awaiting_text {
                    ctx.request_repaint_after(Duration::from_millis(110));
                    if let Some(reply) = worker.next() {
                        self.awaiting_text = false;
                        client.question = Question::Idle;
                        client.message = match reply {
                            Ok(Outcome::Answer { owner, text })
                                if owner == client.session.owner() && now() < self.expires =>
                            {
                                text
                            }
                            _ => "Couldn’t get an answer. Check your connection or sign in again."
                                .into(),
                        };
                        ctx.request_repaint();
                    }
                }
            }
            if client.account_requested {
                client.stop();
                self.client = None; // Drop the recorder, voice match, draft and selection together.
                if self.phase == Phase::Member {
                    self.request(Operation::SignOut);
                } else {
                    self.request(Operation::Restore);
                }
                ctx.request_repaint();
            }
            return;
        }
        if self.phase == Phase::Browser {
            ctx.request_repaint_after(Duration::from_millis(250));
            if now() >= self.expires {
                self.request(Operation::Cancel);
                self.message = Failure::Expired.message().into();
            } else if let Some(link) = device::take_url(&self.app) {
                self.request(Operation::Callback(Zeroizing::new(link)));
            }
        }
        if let Some(action) = login::show(ctx, self.phase, &self.message) {
            match action {
                Action::Begin => {
                    // A leftover URL delivered without an outstanding login cannot
                    // be reused as a callback for the next browser attempt.
                    drop(device::take_url(&self.app).map(Zeroizing::new));
                    self.request(Operation::Begin);
                }
                Action::Guest => self.enter(None),
                Action::Retry => self.request(Operation::Restore),
                Action::Forget | Action::Cancel => self.request(Operation::SignOut),
            }
            ctx.request_repaint();
        }
    }
}
