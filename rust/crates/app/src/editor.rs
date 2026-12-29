//! NativeActivity has no editable InputConnection. Give composition and selection
//! to a real EditText. Dismissing it can only update the current, unsent draft.
use super::{Field, egui, mic::attached};
use android_activity::AndroidApp;
use jni::objects::{GlobalRef, JObject, JString, JValue};
use std::{
    sync::{Arc, Mutex},
    time::Duration,
};
struct Dialog {
    dialog: GlobalRef,
    text: GlobalRef,
}
enum State {
    Waiting,
    Open(Dialog),
    Draft(String),
    Failed,
    Cancelled,
}
type Slot = Arc<Mutex<State>>;
pub(super) struct Editor {
    app: AndroidApp,
    pending: Option<(Field, Slot)>,
}
impl Editor {
    pub fn new(app: AndroidApp) -> Self {
        Self { app, pending: None }
    }
    pub fn is_open(&self) -> bool {
        self.pending.is_some()
    }
    pub fn cancel(&mut self) {
        if let Some((_, slot)) = self.pending.take() {
            let app = self.app.clone();
            self.app.run_on_java_main_thread(Box::new(move || {
                let mut state = slot.lock().unwrap_or_else(|e| e.into_inner());
                if let State::Open(d) = &*state {
                    dismiss(&app, d);
                }
                *state = State::Cancelled;
            }));
        }
    }
    pub fn open(&mut self, field: Field, initial: String, ctx: &egui::Context) {
        if self.pending.is_some() {
            return;
        }
        let app = self.app.clone();
        let slot = Arc::new(Mutex::new(State::Waiting));
        self.pending = Some((field, slot.clone()));
        let ctx = ctx.clone();
        self.app.run_on_java_main_thread(Box::new(move || {
            let mut state = slot.lock().unwrap_or_else(|e| e.into_inner());
            if !matches!(*state, State::Waiting) {
                return;
            }
            *state = attached(&app, |env, activity| {
                build_dialog(env, activity, field, initial)
            })
            .unwrap_or(State::Failed);
            ctx.request_repaint_after(Duration::from_millis(125));
        }));
    }
    pub fn poll(&mut self, ctx: &egui::Context) -> Option<(Field, Option<String>)> {
        let (field, slot) = self.pending.as_ref()?;
        ctx.request_repaint_after(Duration::from_millis(125));
        let mut state = slot.try_lock().ok()?;
        match &mut *state {
            State::Waiting | State::Cancelled => return None,
            State::Open(_) => {
                // There can be only one outstanding poll. All Android View work stays on the UI thread.
                let app = self.app.clone();
                let slot = slot.clone();
                let ctx = ctx.clone();
                let State::Open(handles) = std::mem::replace(&mut *state, State::Waiting) else {
                    return None;
                };
                drop(state);
                self.app.run_on_java_main_thread(Box::new(move || {
                    let mut state = slot.lock().unwrap_or_else(|e| e.into_inner());
                    if matches!(*state, State::Cancelled) {
                        dismiss(&app, &handles);
                        return;
                    }
                    let result = attached(&app, |env, _| {
                        if env
                            .call_method(handles.dialog.as_obj(), "isShowing", "()Z", &[])?
                            .z()?
                        {
                            return Ok(None);
                        }
                        let text = env
                            .call_method(
                                handles.text.as_obj(),
                                "getText",
                                "()Landroid/text/Editable;",
                                &[],
                            )?
                            .l()?;
                        let value = JString::from(
                            env.call_method(&text, "toString", "()Ljava/lang/String;", &[])?
                                .l()?,
                        );
                        let string: String = env.get_string(&value)?.into();
                        Ok(Some(string))
                    });
                    *state = match result {
                        Ok(None) => State::Open(handles),
                        Ok(Some(s)) => State::Draft(s),
                        Err(_) => {
                            dismiss(&app, &handles);
                            State::Failed
                        }
                    };
                    ctx.request_repaint_after(Duration::from_millis(125));
                }));
                return None;
            }
            _ => (),
        }
        let value = if let State::Draft(text) = &mut *state {
            Some(std::mem::take(text))
        } else {
            None
        };
        drop(state);
        let field = *field;
        self.pending = None;
        Some((field, value))
    }
}
fn dismiss(app: &AndroidApp, handles: &Dialog) {
    let _ = attached(app, |env, _| {
        env.call_method(handles.dialog.as_obj(), "dismiss", "()V", &[])?;
        Ok(())
    });
}
impl Drop for Editor {
    fn drop(&mut self) {
        self.cancel();
    }
}

fn build_dialog(
    env: &mut jni::JNIEnv<'_>,
    activity: &JObject<'_>,
    field: Field,
    initial: String,
) -> super::mic::Check<State> {
    if env.call_method(activity, "isFinishing", "()Z", &[])?.z()?
        || !env
            .call_method(activity, "hasWindowFocus", "()Z", &[])?
            .z()?
    {
        return Ok(State::Failed);
    }
    let input = env.new_object(
        "android/widget/EditText",
        "(Landroid/content/Context;)V",
        &[JValue::Object(activity)],
    )?;
    let single = field != Field::Draft;
    env.call_method(
        &input,
        "setSingleLine",
        "(Z)V",
        &[JValue::Bool(single.into())],
    )?;
    env.call_method(&input, "setImportantForAutofill", "(I)V", &[JValue::Int(8)])?;
    env.call_method(&input, "setSaveEnabled", "(Z)V", &[JValue::Bool(0)])?;
    // IME_FLAG_NO_PERSONALIZED_LEARNING and IME_FLAG_NO_EXTRACT_UI.
    env.call_method(
        &input,
        "setImeOptions",
        "(I)V",
        &[JValue::Int(0x12000000 | if single { 6 } else { 1 })],
    )?;
    let filter = env.new_object(
        "android/text/InputFilter$LengthFilter",
        "(I)V",
        &[JValue::Int(field.limit() as i32)],
    )?;
    let filters = env.new_object_array(1, "android/text/InputFilter", &filter)?;
    env.call_method(
        &input,
        "setFilters",
        "([Landroid/text/InputFilter;)V",
        &[JValue::Object(&filters)],
    )?;
    let initial = env.new_string(initial)?;
    env.call_method(
        &input,
        "setText",
        "(Ljava/lang/CharSequence;)V",
        &[JValue::Object(&initial)],
    )?;
    let end = env.call_method(&input, "length", "()I", &[])?.i()?;
    env.call_method(&input, "setSelection", "(I)V", &[JValue::Int(end)])?;
    let builder = env.new_object(
        "android/app/AlertDialog$Builder",
        "(Landroid/content/Context;)V",
        &[JValue::Object(activity)],
    )?;
    let title = env.new_string(match field {
        Field::Query => "Ask Goldy",
        Field::Filter => "Search",
        Field::Draft => "Edit draft",
    })?;
    env.call_method(
        &builder,
        "setTitle",
        "(Ljava/lang/CharSequence;)Landroid/app/AlertDialog$Builder;",
        &[JValue::Object(&title)],
    )?;
    env.call_method(
        &builder,
        "setView",
        "(Landroid/view/View;)Landroid/app/AlertDialog$Builder;",
        &[JValue::Object(&input)],
    )?;
    let done = env.new_string("Done")?;
    env.call_method(&builder,"setPositiveButton","(Ljava/lang/CharSequence;Landroid/content/DialogInterface$OnClickListener;)Landroid/app/AlertDialog$Builder;",&[JValue::Object(&done),JValue::Object(&JObject::null())])?;
    let dialog = env
        .call_method(&builder, "create", "()Landroid/app/AlertDialog;", &[])?
        .l()?;
    let window = env
        .call_method(&dialog, "getWindow", "()Landroid/view/Window;", &[])?
        .l()?;
    if window.is_null() {
        return Ok(State::Failed);
    }
    env.call_method(&window, "addFlags", "(I)V", &[JValue::Int(0x2000)])?; // FLAG_SECURE
    env.call_method(&window, "setSoftInputMode", "(I)V", &[JValue::Int(0x15)])?;
    env.call_method(&input, "requestFocus", "()Z", &[])?;
    let handles = Dialog {
        dialog: env.new_global_ref(&dialog)?,
        text: env.new_global_ref(&input)?,
    };
    env.call_method(&dialog, "show", "()V", &[])?;
    Ok(State::Open(handles))
}
