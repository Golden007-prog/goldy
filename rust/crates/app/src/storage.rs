//! One private, atomically replaced snapshot. Keep the automatic zone dynamic:
//! a saved UTC offset means the user explicitly selected a fixed offset.
use super::Goldy;
#[cfg(test)]
use super::OWNER;
use std::{
    fs::{self, OpenOptions},
    io::{self, Read, Write},
    path::Path,
    sync::atomic::{AtomicU64, Ordering},
    time::{SystemTime, UNIX_EPOCH},
};

const FILE: &str = "goldy.json";
const OVERRIDE: &str = "clock_override_minutes";
pub(super) const OFFSET_RANGE: std::ops::RangeInclusive<i32> = -720..=840;

pub(super) fn resolve_offset(
    manual: Option<i32>,
    now_ms: i64,
    device: impl FnOnce(i64) -> Option<i32>,
) -> Option<i32> {
    manual
        .or_else(|| device(now_ms))
        .filter(|n| OFFSET_RANGE.contains(n))
}

#[cfg(test)]
fn load(dir: &Path) -> Option<(Goldy, Option<i32>)> {
    load_for(dir, OWNER)
}
pub(super) fn load_for(dir: &Path, owner: &str) -> Option<(Goldy, Option<i32>)> {
    // Leave bounded room for the optional local field above the core's limit.
    const LIMIT: usize = goldy_core::MAX_REQUEST + 64;
    let mut data = String::new();
    fs::File::open(dir.join(FILE))
        .ok()?
        .take((LIMIT + 1) as u64)
        .read_to_string(&mut data)
        .ok()?;
    if data.len() > LIMIT {
        return None;
    }
    let mut document: serde_json::Value = serde_json::from_str(&data).ok()?;
    // Strip only the local UI setting. The core still validates the account,
    // schema, owner and bounds, including legacy snapshots without this key.
    let Some(raw) = document.as_object_mut()?.remove(OVERRIDE) else {
        return Some((Goldy::restore(owner, &data).ok()?, None));
    };
    let offset = raw
        .as_i64()
        .and_then(|n| i32::try_from(n).ok())
        .filter(|n| OFFSET_RANGE.contains(n));
    Some((Goldy::restore(owner, &document.to_string()).ok()?, offset))
}

pub(super) fn save(dir: &Path, session: &Goldy, manual: Option<i32>) -> Result<(), &'static str> {
    let mut text = session.snapshot()?;
    if text.len() > goldy_core::MAX_REQUEST {
        return Err("Saved data is too large.");
    }
    if let Some(minutes) = manual {
        if !OFFSET_RANGE.contains(&minutes) {
            return Err("Choose a valid time zone offset.");
        }
        let mut document: serde_json::Value =
            serde_json::from_str(&text).map_err(|_| "Cannot save settings.")?;
        document[OVERRIDE] = minutes.into();
        text = document.to_string();
    }
    fs::create_dir_all(dir).map_err(|_| "Storage unavailable.")?;
    replace(dir, text.as_bytes()).map_err(|_| "Settings could not be saved.")
}

fn replace(dir: &Path, bytes: &[u8]) -> io::Result<()> {
    static COUNTER: AtomicU64 = AtomicU64::new(0);
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos();
    let mut options = OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    // A crash may leave a previous process's temporary file behind. Never
    // truncate, follow or unlink a path this attempt did not create.
    for _ in 0..16 {
        let serial = COUNTER.fetch_add(1, Ordering::Relaxed);
        let temp = dir.join(format!(
            ".{FILE}.{}.{stamp}.{serial}.tmp",
            std::process::id()
        ));
        let mut file = match options.open(&temp) {
            Ok(file) => file,
            Err(e) if e.kind() == io::ErrorKind::AlreadyExists => continue,
            Err(e) => return Err(e),
        };
        let result = file.write_all(bytes).and_then(|()| file.sync_all());
        drop(file);
        let result = result.and_then(|()| fs::rename(&temp, dir.join(FILE)));
        if result.is_err() {
            let _ = fs::remove_file(temp);
        }
        return result;
    }
    Err(io::ErrorKind::AlreadyExists.into())
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::Client;
    use std::path::PathBuf;

    struct Temp(PathBuf);

    impl Temp {
        fn new() -> Self {
            static SEQ: AtomicU64 = AtomicU64::new(0);
            let stamp = SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .unwrap()
                .as_nanos();
            let path = std::env::temp_dir().join(format!(
                "goldy-app-test-{}-{stamp}-{}",
                std::process::id(),
                SEQ.fetch_add(1, Ordering::Relaxed)
            ));
            fs::create_dir(&path).unwrap();
            Self(path)
        }
    }
    impl Drop for Temp {
        fn drop(&mut self) {
            let _ = fs::remove_dir_all(&self.0);
        }
    }

    #[test]
    fn clock_reads_the_zone_for_each_instant_and_respects_explicit_utc() {
        let device = |time| Some(if time < 1000 { -300 } else { -240 });
        assert_eq!(resolve_offset(None, 999, device), Some(-300));
        assert_eq!(resolve_offset(None, 1000, device), Some(-240));
        assert_eq!(
            resolve_offset(Some(0), 1000, |_| panic!("should not read device")),
            Some(0)
        );
        assert_eq!(resolve_offset(None, 1000, |_| None), None);
        assert_eq!(resolve_offset(None, 1000, |_| Some(841)), None);
        let mut session = Goldy::new(OWNER).unwrap();
        let offset = resolve_offset(None, 0, |_| Some(345)).unwrap();
        let reply = session.typed("What time is it?", 0, offset);
        assert!(reply.text.contains("5:45"), "{}", reply.text);
    }

    #[test]
    fn legacy_data_and_explicit_offset_survive_repeated_saves_with_a_stale_temp_file() {
        let dir = Temp::new();
        let mut legacy = Goldy::new(OWNER).unwrap();
        legacy.account.assistant.settings.language = "hi-IN".into();
        fs::write(dir.0.join(FILE), legacy.snapshot().unwrap()).unwrap();
        let stale = dir.0.join("goldy.json.tmp");
        fs::write(&stale, b"previous attempt").unwrap();
        let open = || Client::new(Some(dir.0.clone()));
        let mut client = open();
        assert!(client.clock_override.is_none());
        assert_eq!(client.session.account.assistant.settings.language, "hi-IN");
        client.clock_override = Some(330);
        client.save().unwrap();
        let mut restored = open();
        assert_eq!(restored.clock_override, Some(330));
        assert_eq!(restored.offset_at(0), Some(330));
        assert_eq!(
            restored.session.account.assistant.settings.language,
            "hi-IN"
        );
        assert!(!restored.session.account.assistant.settings.listening);
        restored.clock_override = None;
        restored.save().unwrap();
        assert!(open().clock_override.is_none());
        assert_eq!(fs::read(&stale).unwrap(), b"previous attempt");
        assert_eq!(fs::read_dir(&dir.0).unwrap().count(), 2);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let mode = fs::metadata(dir.0.join(FILE)).unwrap().permissions().mode();
            assert_eq!(mode & 0o777, 0o600);
        }
    }

    #[test]
    fn bad_local_offset_cannot_bypass_the_owner_check_or_replace_a_good_snapshot() {
        let dir = Temp::new();
        let session = Goldy::new(OWNER).unwrap();
        save(&dir.0, &session, Some(-210)).unwrap();
        assert!(save(&dir.0, &session, Some(-721)).is_err());
        assert_eq!(load(&dir.0).unwrap().1, Some(-210));
        save(&dir.0, &Goldy::new("different").unwrap(), Some(345)).unwrap();
        assert!(load(&dir.0).is_none());
    }

    #[test]
    fn a_failed_rename_cleans_up_this_attempt_and_allows_retry() {
        let dir = Temp::new();
        let target = dir.0.join(FILE);
        fs::create_dir(&target).unwrap();
        let client = Client::new(Some(dir.0.clone()));
        assert!(client.save().is_err());
        assert!(target.is_dir());
        assert_eq!(fs::read_dir(&dir.0).unwrap().count(), 1);
        fs::remove_dir(&target).unwrap();
        client.save().unwrap();
        assert!(load(&dir.0).is_some());
    }
}
