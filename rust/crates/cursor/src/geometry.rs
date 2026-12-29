//! Physical pixels in one window. Right and bottom are exclusive, including in RTL.
//! Coordinates are for drawing. They are never sent to an action adapter as tap points.
use crate::{App, Label, Mark, Mode, model::LIFETIME_MS, safety};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

#[derive(Default, Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Rect {
    pub left: i32,
    pub top: i32,
    pub right: i32,
    pub bottom: i32,
}
impl Rect {
    pub const fn new(left: i32, top: i32, right: i32, bottom: i32) -> Self {
        Self {
            left,
            top,
            right,
            bottom,
        }
    }
    pub fn valid(self) -> bool {
        self.left >= 0
            && self.top >= 0
            && self.right <= 65_535
            && self.bottom <= 65_535
            && self.right > self.left
            && self.bottom > self.top
    }
    pub fn width(self) -> i32 {
        self.right.saturating_sub(self.left)
    }
    pub fn height(self) -> i32 {
        self.bottom.saturating_sub(self.top)
    }
    pub fn center(self) -> (i32, i32) {
        (
            self.left.saturating_add(self.width() / 2),
            self.top.saturating_add(self.height() / 2),
        )
    }
    pub fn contains(self, other: Self) -> bool {
        self.valid()
            && other.valid()
            && other.left >= self.left
            && other.top >= self.top
            && other.right <= self.right
            && other.bottom <= self.bottom
    }
    pub fn intersects(self, other: Self) -> bool {
        self.left < other.right
            && self.right > other.left
            && self.top < other.bottom
            && self.bottom > other.top
    }
    pub fn cell(self, index: i8) -> Option<Self> {
        if !self.valid() || self.width() < 9 || self.height() < 9 || !(1..=9).contains(&index) {
            return None;
        }
        let i = i32::from(index - 1);
        let (col, row) = (i % 3, i / 3);
        Some(Self::new(
            self.left + self.width() * col / 3,
            self.top + self.height() * row / 3,
            self.left + self.width() * (col + 1) / 3,
            self.top + self.height() * (row + 1) / 3,
        ))
    }
    pub fn point(self, x: i32, y: i32) -> Option<Target> {
        if !self.valid() {
            return None;
        }
        let x = x.clamp(self.left, self.right - 1);
        let y = y.clamp(self.top, self.bottom - 1);
        Some(Target::new(
            Label::Pointer,
            "tip",
            Self::new(x, y, x + 1, y + 1),
        ))
    }
    pub fn midpoint(self) -> Option<Target> {
        let (x, y) = self.center();
        self.point(x, y)
    }
    pub fn position(self, x: u8, y: u8, density: f32) -> Option<Target> {
        if !self.valid() || x > 2 || y > 2 || !(0.5..=8.0).contains(&density) {
            return None;
        }
        let margin = (19. * density).round() as i32;
        let locate = |at: u8, size: i32| match at {
            0 => margin.min(size / 2),
            2 => (size - 1 - margin).max(size / 2),
            _ => size / 2,
        };
        self.point(
            self.left + locate(x, self.width()),
            self.top + locate(y, self.height()),
        )
    }
    pub fn moved(
        self,
        from: &Target,
        delta: (i8, i8),
        dp: i16,
        continuous: bool,
        density: f32,
    ) -> Option<Target> {
        let (dx, dy) = delta;
        if !self.contains(from.bounds)
            || !(-1..=1).contains(&dx)
            || !(-1..=1).contains(&dy)
            || (dx, dy) == (0, 0)
            || !(0.5..=8.).contains(&density)
        {
            return None;
        }
        let (x, y) = from.bounds.center();
        let amount = match dp {
            -1 if delta == (0, -1) && !continuous => (y - self.top) / 2,
            1..=320 => ((if continuous { 220. } else { f32::from(dp) }) * density).round() as i32,
            _ => return None,
        };
        self.point(x + amount * i32::from(dx), y + amount * i32::from(dy))
    }
}

/// A host-supplied stable opaque identity, never a raw screen description.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Target {
    pub label: Label,
    pub identity: String,
    pub bounds: Rect,
}
impl Target {
    pub fn new(label: Label, identity: impl Into<String>, bounds: Rect) -> Self {
        Self {
            label,
            identity: identity.into(),
            bounds,
        }
    }
    pub fn valid(&self) -> bool {
        self.bounds.valid()
            && !self.identity.is_empty()
            && self.identity.len() <= 192
            && self
                .identity
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || b"_:.-/".contains(&b))
    }
    pub fn center(&self) -> (i32, i32) {
        self.bounds.center()
    }
    pub fn row_number(&self) -> Option<u8> {
        if self.label != Label::Result {
            return None;
        }
        let (_, suffix) = self.identity.rsplit_once(':')?;
        suffix
            .parse::<u8>()
            .ok()
            .filter(|n| (1..=40).contains(n) && n.to_string() == suffix)
    }
    /// Convert a tip once at draw time. Off-screen or obscured tips decline activation.
    pub fn draw_at(&self, origin: (i32, i32), size: (i32, i32)) -> Option<(i32, i32)> {
        if !self.valid() {
            return None;
        }
        let (cx, cy) = self.center();
        let x = cx.checked_sub(origin.0)?;
        let y = cy.checked_sub(origin.1)?;
        ((0..size.0).contains(&x) && (0..size.1).contains(&y)).then_some((x, y))
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Screen {
    pub owner: String,
    pub app: App,
    pub mode: Mode,
    pub window_id: i32,
    pub targets: Vec<Target>,
    pub viewport: Rect,
    pub density: f32,
    pub rotation: u8,
    pub display_id: u32,
    pub rtl: bool,
    pub content_version: u64,
    pub result_number: Option<u8>,
}
impl Screen {
    pub fn valid(&self) -> bool {
        if !safety::valid_owner(&self.owner)
            || self.window_id < 0
            || self.mode == Mode::Off
            || !self.viewport.valid()
            || self.display_id != 0
            || self.rotation > 3
            || !(0.5..=8.).contains(&self.density)
            || self.targets.len() > 60
            || self
                .result_number
                .is_some_and(|n| self.app != App::Fixture || !(1..=40).contains(&n))
        {
            return false;
        }
        if self.targets.is_empty() && self.result_number.is_none() {
            return false;
        }
        let mut ids = HashSet::with_capacity(self.targets.len());
        self.targets.iter().all(|t| {
            t.valid()
                && self.app.supports(t.label)
                && self.viewport.contains(t.bounds)
                && ids.insert(&t.identity)
                && (t.label != Label::Result || t.row_number().is_some())
        })
    }
    pub fn ordered(&self) -> Vec<&Target> {
        let mut items = self.targets.iter().collect::<Vec<_>>();
        items.sort_by_key(|t| {
            (
                t.bounds.top,
                if self.rtl {
                    t.center().0.saturating_neg()
                } else {
                    t.center().0
                },
            )
        });
        items
    }
    pub fn unique(&self, label: Label) -> Option<&Target> {
        let mut targets = self.targets.iter().filter(|t| t.label == label);
        let target = targets.next()?;
        targets.next().is_none().then_some(target)
    }
    pub fn clear_target(&self, target: &Target) -> bool {
        self.targets.contains(target)
            && self
                .targets
                .iter()
                .all(|t| t == target || !t.bounds.intersects(target.bounds))
    }
    pub fn same_window(&self, next: &Self) -> bool {
        self.owner == next.owner
            && self.mode == next.mode
            && self.app == next.app
            && self.display_id == next.display_id
            && self.rotation == next.rotation
            && self.window_id == next.window_id
            && self.density == next.density
            && self.rtl == next.rtl
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(deny_unknown_fields)]
pub struct Selection {
    pub screen: Screen,
    pub target: Target,
    pub since_ms: u64,
    pub choices: Vec<Target>,
    pub grid: Option<Rect>,
    pub mark: Mark,
    pub continuous: bool,
}
impl Selection {
    pub fn new(screen: &Screen, target: &Target, since_ms: u64) -> Self {
        Self {
            screen: screen.clone(),
            target: target.clone(),
            since_ms,
            choices: Vec::new(),
            grid: None,
            mark: Mark::None,
            continuous: false,
        }
    }
    pub fn current(&self, now_ms: u64, visible: &Screen) -> bool {
        if now_ms
            .checked_sub(self.since_ms)
            .is_none_or(|age| age >= LIFETIME_MS)
            || !visible.valid()
            || self.screen != *visible
            || !self.target.valid()
        {
            return false;
        }
        if self.target.label != Label::Pointer {
            return self.choices.is_empty()
                && self.grid.is_none()
                && visible.clear_target(&self.target);
        }
        let point = self.target.bounds;
        if point.width() != 1 || point.height() != 1 || !visible.viewport.contains(point) {
            return false;
        }
        if let Some(grid) = self.grid {
            return self.choices.is_empty()
                && visible.viewport.contains(grid)
                && grid.contains(point);
        }
        if let Some(first) = self.choices.first() {
            if !(2..=9).contains(&self.choices.len()) {
                return false;
            }
            return visible
                .ordered()
                .into_iter()
                .filter(|t| t.label == first.label)
                .eq(self.choices.iter());
        }
        true
    }
    pub fn actionable(&self) -> bool {
        self.target.label.may_tap()
            && self.choices.is_empty()
            && self.grid.is_none()
            && self.screen.clear_target(&self.target)
    }
}
