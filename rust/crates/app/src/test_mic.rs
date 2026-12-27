//! UI-only test double. It cannot open an audio device or return a successful capture.
#[derive(Default)]
pub struct Mic {
    pub attempts: u32,
    pub cancelled: bool,
}
impl Mic {
    pub fn request_permission(&self) {}
    pub fn start(&mut self, _: u32) -> Result<(), String> {
        self.attempts += 1;
        Err("Allow microphone access, then start a new check.".into())
    }
    pub fn poll(&mut self) -> Option<Result<Vec<i16>, String>> {
        None
    }
    pub fn cancel(&mut self) {
        self.cancelled = true;
    }
}
