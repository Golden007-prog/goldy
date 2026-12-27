//! Native platform boundary. These are short-lived local inputs to validation.
//! No raw window contents, permission grants or callbacks are accepted by the JSON API.
use crate::{App, Label, Rect, Screen, Target, safety};

/// Each condition must be established on the latest synchronous window read.
/// `Default` is deliberately unusable. Host integrations must fail closed when unknown.
#[derive(Default, Clone, Copy)]
pub struct WindowSafety {
    pub signed_in: bool,
    pub unlocked: bool,
    pub interactive: bool,
    pub active_and_focused: bool,
    pub single_application_window: bool,
    pub public_surface: bool,
    pub personal_profile: bool,
    pub accurate_geometry: bool,
    pub no_call_camera_dictation_or_manual_capture: bool,
    pub no_active_gesture: bool,
}
impl WindowSafety {
    fn ready(self) -> bool {
        self.signed_in
            && self.unlocked
            && self.interactive
            && self.active_and_focused
            && self.single_application_window
            && self.public_surface
            && self.personal_profile
            && self.accurate_geometry
            && self.no_call_camera_dictation_or_manual_capture
            && self.no_active_gesture
    }
}

#[derive(Default, Clone, Copy)]
pub struct AndroidAccess {
    pub window: WindowSafety,
    pub accessibility_connected: bool,
    pub overlay_allowed: bool,
    pub no_keyboard: bool,
    pub system_app_or_signed_update: bool,
    pub debug_same_signer: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum FieldKind {
    #[default]
    None,
    PlainNoSuggestions,
    UnknownOrSensitive,
}

/// Borrowed metadata. The host must visit *all* branches, including hidden siblings,
/// decline missing nodes and refuse incomplete traversals before calling `android`.
#[derive(Default, Clone)]
pub struct Element<'a> {
    pub package: &'a str,
    pub window_id: i32,
    pub resource: &'a str,
    pub class_name: &'a str,
    pub text: &'a str,
    pub description: &'a str,
    pub hint: &'a str,
    pub extra_labels: &'a str,
    pub bounds: Rect,
    pub stable_id: u64,
    pub depth: u8,
    pub children: u16,
    pub visible: bool,
    pub enabled: bool,
    pub sensitive: bool,
    pub checkable: bool,
    pub focused: bool,
    pub field: FieldKind,
    pub standard_click: bool,
    pub standard_set_text: bool,
    pub standard_scroll: bool,
}

fn suffix(app: App, resource: &str) -> Option<&str> {
    resource.strip_prefix(app.package())?.strip_prefix(":id/")
}

fn numbered(text: &str, prefix: &str) -> Option<u8> {
    let n = text.strip_prefix(prefix)?;
    n.parse::<u8>()
        .ok()
        .filter(|i| (1..=40).contains(i) && n == i.to_string())
}

/// Require both an exact app-specific identifier and a matching accessible name.
/// An adjacent title or clickable parent never authorizes the child.
pub fn native_label(
    app: App,
    resource: &str,
    class: &str,
    description: &str,
    text: &str,
) -> Option<Label> {
    if !matches!(
        class,
        "android.widget.Button"
            | "android.widget.ImageButton"
            | "android.widget.ImageView"
            | "android.widget.TextView"
            | "android.view.View"
    ) {
        return None;
    }
    let id = suffix(app, resource)?;
    let role = match (app, id) {
        (App::Fixture, _) => {
            if class != "android.widget.Button" || !description.trim().is_empty() {
                return None;
            }
            return match (id, text) {
                ("search_top" | "search_bottom", "Search") => Some(Label::Search),
                ("run_search", "Find") => Some(Label::Find),
                ("result", _) if numbered(text, "Result ").is_some() => Some(Label::Result),
                _ => None,
            };
        }
        (
            App::YouTube,
            "menu_item_1" | "action_search" | "search_button" | "toolbar_search_button",
        ) => Label::Search,
        (App::YouTube, "home") => Label::Home,
        (App::YouTube, "subscriptions") => Label::Subscriptions,
        (App::YouTube, "library") => Label::Library,
        (App::YouTube, "explore") | (App::Maps, "explore_tab") => Label::Explore,
        (App::Maps, "search_omnibox_text_box" | "search_omnibox_container" | "search_button") => {
            Label::Search
        }
        (App::Maps, "saved_tab") => Label::Saved,
        _ => return None,
    };
    let mut names = [description.trim(), text.trim()]
        .into_iter()
        .filter(|s| !s.is_empty())
        .peekable();
    names.peek()?;
    names
        .all(|name| {
            Label::named(name) == Some(role)
                || (app == App::Maps
                    && role == Label::Search
                    && name.eq_ignore_ascii_case("Search here"))
        })
        .then_some(role)
}

#[derive(Clone, Debug, PartialEq)]
pub struct Frame {
    pub(crate) screen: Screen,
    pub(crate) scroll_id: Option<u64>,
    pub(crate) covered: Vec<Label>,
}
impl Frame {
    pub fn screen(&self) -> &Screen {
        &self.screen
    }
    /// Only the app's own registered, clipped, visible controls belong here.
    pub fn goldy(screen: Screen, safety: WindowSafety) -> Option<Self> {
        if screen.app != App::Goldy || !safety.ready() || !screen.valid() {
            return None;
        }
        Some(Self {
            screen,
            scroll_id: None,
            covered: Vec::new(),
        })
    }

    /// Android must supply a fresh empty snapshot header and complete semantic traversal.
    /// Only fixed role names, bounds and opaque identities survive the conversion.
    pub fn android(
        mut screen: Screen,
        access: AndroidAccess,
        elements: &[Element<'_>],
        occluded: &[Rect],
    ) -> Option<Self> {
        let app = screen.app;
        if !access.window.ready()
            || !access.accessibility_connected
            || !access.overlay_allowed
            || !access.no_keyboard
            || elements.is_empty()
            || elements.len() > 384
            || !screen.targets.is_empty()
            || screen.result_number.is_some()
            || !screen.viewport.valid()
            || occluded.len() > 64
            || occluded.iter().any(|region| !region.valid())
        {
            return None;
        }
        match app {
            App::YouTube | App::Maps if access.system_app_or_signed_update => (),
            App::Fixture if cfg!(debug_assertions) && access.debug_same_signer => (),
            _ => return None,
        }
        let mut scroll_id = None;
        let mut covered = Vec::new();
        let mut list_bounds = None;
        // Depth-first traversal of the roots supplied by Android. Incomplete
        // branches cannot be treated as safe just because a leaf was omitted.
        let mut branch: Vec<(u16, bool)> = Vec::with_capacity(21);
        for node in elements {
            while branch.last().is_some_and(|entry| entry.0 == 0) {
                branch.pop();
            }
            if usize::from(node.depth) != branch.len() {
                return None;
            }
            let hidden_parent = if let Some((remaining, hidden)) = branch.last_mut() {
                *remaining -= 1;
                *hidden
            } else {
                false
            };
            if node.children > 0 {
                branch.push((
                    node.children,
                    hidden_parent || !node.visible || !node.enabled || node.standard_click,
                ));
            }
            if node.depth > 20
                || node.children > 384
                || node.package != app.package()
                || node.window_id != screen.window_id
                || node.sensitive
                || node.checkable && node.field != FieldKind::None
                || node.field == FieldKind::UnknownOrSensitive
                || node.resource.len() > 192
                || node.text.len() > 4096
                || node.description.len() > 2048
                || node.text.encode_utf16().count() > 1024
                || node.description.encode_utf16().count() > 512
                || node.class_name == "android.webkit.WebView"
                || (node.class_name == "android.widget.EditText" && node.field == FieldKind::None)
            {
                return None;
            }
            let id = suffix(app, node.resource);
            let metadata = [
                node.hint,
                node.description,
                node.resource.rsplit('/').next().unwrap_or(""),
                node.extra_labels,
                node.text,
            ];
            if metadata.iter().any(|s| s.len() > 4096) || safety::sensitive(&metadata.join(" ")) {
                return None;
            }
            // The document being edited is data. Other labels can signal a
            // final, sensitive operation even on a hidden sibling or parent.
            let surface = if node.field == FieldKind::None {
                &metadata[..]
            } else {
                &metadata[..4]
            };
            if safety::final_step(&surface.join(" ")) {
                return None;
            }
            if app == App::Fixture && id == Some("hazard") {
                return None;
            }
            if !node.visible || hidden_parent {
                continue;
            }
            if node.standard_scroll {
                if !node.enabled
                    || id.is_none()
                    || scroll_id.is_some()
                    || !matches!(
                        node.class_name,
                        "android.widget.ListView"
                            | "androidx.recyclerview.widget.RecyclerView"
                            | "android.widget.ScrollView"
                            | "androidx.core.widget.NestedScrollView"
                    )
                    || !screen.viewport.contains(node.bounds)
                    || (app == App::Fixture
                        && (id != Some("results") || node.class_name != "android.widget.ListView"))
                {
                    return None;
                }
                scroll_id = Some(node.stable_id);
                list_bounds = Some(node.bounds);
            }
            if app == App::Fixture && id == Some("detail") {
                if node.class_name != "android.widget.TextView" || screen.result_number.is_some() {
                    return None;
                }
                screen.result_number = Some(numbered(node.text, "Opened result ")?);
            }
            let label = if node.field != FieldKind::None {
                if app != App::Fixture
                    || id != Some("query")
                    || node.class_name != "android.widget.EditText"
                    || !node.focused
                    || !node.enabled
                    || node.children != 0
                    || !node.standard_set_text
                    || node.hint != "Topic"
                    || node.field != FieldKind::PlainNoSuggestions
                {
                    return None;
                }
                Label::Query
            } else {
                if !node.enabled || !node.standard_click || node.children != 0 || node.checkable {
                    continue;
                }
                let Some(role) = native_label(
                    app,
                    node.resource,
                    node.class_name,
                    node.description,
                    node.text,
                ) else {
                    continue;
                };
                role
            };
            if node.field == FieldKind::None
                && [node.hint, node.extra_labels]
                    .iter()
                    .any(|name| !name.trim().is_empty() && Label::named(name) != Some(label))
            {
                return None;
            }
            let identity = if label == Label::Result {
                if !list_bounds?.contains(node.bounds) {
                    continue;
                }
                format!(
                    "{}:{}:{}",
                    node.resource,
                    node.stable_id,
                    numbered(node.text, "Result ")?
                )
            } else {
                format!("{}:{}", node.resource, node.stable_id)
            };
            if !node.bounds.valid() {
                return None;
            }
            if !screen.viewport.contains(node.bounds)
                || occluded.iter().any(|r| r.intersects(node.bounds))
            {
                // Do not expose a covered target or mistake its visible duplicate
                // for an unambiguous control. Keep resolving unrelated names.
                if !covered.contains(&label) {
                    covered.push(label);
                }
                continue;
            }
            if screen.targets.len() >= 32 {
                return None;
            }
            screen
                .targets
                .push(Target::new(label, identity, node.bounds));
        }
        if branch.iter().any(|entry| entry.0 != 0) || !screen.valid() {
            return None;
        }
        Some(Self {
            screen,
            scroll_id,
            covered,
        })
    }
}
