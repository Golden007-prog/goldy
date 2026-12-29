//! Optional offline RedimNet CPU encoder for Goldy's Rust host.
//! The host owns permission and cancellation. Only `goldy_voice` decides
//! whether a sample passes any comparison. A missing encoder grants nothing.
#![forbid(unsafe_code)]

/// Checked against the unmodified model bundled by the original Android client.
pub const MODEL_SHA256: &str = "a499fc718847e33ac03fba276110362695fbdb2d98b9caf4d555e7da05fb75d0";
pub const MODEL_NOTICE: &str =
    include_str!("../../../../androidApp/src/main/assets/speaker/NOTICE.txt");
pub const MODEL_LICENSE: &str =
    include_str!("../../../../androidApp/src/main/assets/speaker/LICENSE.txt");

#[cfg(any(
    target_os = "android",
    target_os = "linux",
    target_os = "macos",
    target_os = "windows"
))]
mod native;
#[cfg(any(
    target_os = "android",
    target_os = "linux",
    target_os = "macos",
    target_os = "windows"
))]
pub use native::Encoder;

// Keep unsupported Rust targets buildable without an ONNX library or embedded model.
#[cfg(not(any(
    target_os = "android",
    target_os = "linux",
    target_os = "macos",
    target_os = "windows"
)))]
mod unavailable {
    pub enum Encoder {}
    impl Encoder {
        pub fn new() -> Result<Self, String> {
            Err("The offline speaker encoder is unavailable on this platform.".to_owned())
        }
        pub fn encode(&mut self, _: &[f32]) -> Option<goldy_voice::Embedding> {
            None
        }
    }
}
#[cfg(not(any(
    target_os = "android",
    target_os = "linux",
    target_os = "macos",
    target_os = "windows"
)))]
pub use unavailable::Encoder;
