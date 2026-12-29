//! Goldy's local cursor, disposable practice board and deterministic host replay.
//!
//! Native hosts should use [CursorSession] and [Adapter] for any device effect.
//! [parse] and [resolve] are pure proposals. [handle_json] accepts local diagnostic
//! and sample requests only. It cannot grant access or dispatch a native action.
//!
//! The application owns account storage, enrollment, permission checks, audio,
//! accessible UI and a monotonic clock. Sign-out must discard all live sessions.
#![forbid(unsafe_code)]

mod actions;
mod geometry;
mod grammar;
mod mobile;
mod model;
pub mod native;
pub mod policy;
mod practice;
mod protocol;
mod replay;
pub mod safety;
mod session;
pub mod workshop;

pub use actions::{CursorDraft, Dispatch, Evidence};
pub use geometry::{Rect, Screen, Selection, Target};
pub use grammar::{Command, Direction, Mark, parse};
pub use mobile::resolve_mobile;
pub use model::*;
pub use policy::{Step, resolve};
pub use practice::{Lesson, Practice, PracticeTarget, simulate};
pub use protocol::handle_json;
pub use replay::{ReplayFrame, Scene, replay};
pub use session::{Adapter, CursorSession, Effect, Feedback, Request, Source, Status};
