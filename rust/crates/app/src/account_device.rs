//! Android glue for the foreground browser and two private OAuth records.
//! The caller owns PKCE, callback validation, account lifetimes and cancellation.
//! Keep read/write on a worker. No credential or Java exception is logged here.
use crate::mic::{Check, Failure, attached};
use android_activity::AndroidApp;
use jni::{
    JNIEnv,
    objects::{JByteArray, JObject, JString, JValue},
};
use std::sync::Mutex;
use zeroize::Zeroizing;

const AUTHORIZE: &str = "https://rxtwlaxkkmbhjfrldchi.supabase.co/auth/v1/authorize?";
const VIEW: &str = "android.intent.action.VIEW";
const STORE: &str = "AndroidKeyStore";
const ALIAS: &str = "goldy.rust.oauth.v1";
const FILE: &str = "goldy_rust_oauth_v1";
const MAX_BYTES: usize = 65_536;
const IV: usize = 12;
const TAG: usize = 16;
static STORAGE: Mutex<()> = Mutex::new(());
static CALLBACK: Mutex<()> = Mutex::new(());

fn foreground(env: &mut JNIEnv<'_>, activity: &JObject<'_>) -> Check<bool> {
    Ok(!env.call_method(activity, "isDestroyed", "()Z", &[])?.z()?
        && !env.call_method(activity, "isFinishing", "()Z", &[])?.z()?
        && env
            .call_method(activity, "hasWindowFocus", "()Z", &[])?
            .z()?)
}

pub(super) fn launch(app: &AndroidApp, url: &str) -> bool {
    let Some(query) = url.strip_prefix(AUTHORIZE) else {
        return false;
    };
    let mut providers = query
        .split('&')
        .filter_map(|part| part.strip_prefix("provider="));
    if url.len() > 4096
        || !url
            .bytes()
            .all(|c| c.is_ascii_graphic() && c != b'#' && c != b'\\')
        || providers.next() != Some("google")
        || providers.next().is_some()
        || app.native_window().is_none()
    {
        return false;
    }
    attached(app, |env, activity| {
        if !foreground(env, activity)? {
            return Ok(false);
        }
        let link = env.new_string(url)?;
        let uri = env
            .call_static_method(
                "android/net/Uri",
                "parse",
                "(Ljava/lang/String;)Landroid/net/Uri;",
                &[JValue::Object(&link)],
            )?
            .l()?;
        let action = env.new_string(VIEW)?;
        let intent = env.new_object(
            "android/content/Intent",
            "(Ljava/lang/String;Landroid/net/Uri;)V",
            &[JValue::Object(&action), JValue::Object(&uri)],
        )?;
        // Use the application context from android_main. Only the framework
        // performs the transition; this thread never updates a Java View.
        let context = env
            .call_method(
                activity,
                "getApplicationContext",
                "()Landroid/content/Context;",
                &[],
            )?
            .l()?;
        env.call_method(
            &intent,
            "addFlags",
            "(I)Landroid/content/Intent;",
            &[JValue::Int(0x1000_0000)],
        )?;
        env.call_method(
            &context,
            "startActivity",
            "(Landroid/content/Intent;)V",
            &[JValue::Object(&intent)],
        )?;
        Ok(true)
    })
    .unwrap_or(false)
}

/// Consume only the exact Intent we read. Never call setIntent here, as a newer
/// callback might already have replaced it on the Android UI thread.
pub(super) fn take_url(app: &AndroidApp) -> Option<String> {
    app.native_window()?;
    let _guard = CALLBACK.try_lock().ok()?;
    attached(app, |env, activity| {
        if !foreground(env, activity)? {
            return Ok(None);
        }
        let intent = env
            .call_method(activity, "getIntent", "()Landroid/content/Intent;", &[])?
            .l()?;
        if intent.is_null() {
            return Ok(None);
        }
        let data = env
            .call_method(&intent, "getDataString", "()Ljava/lang/String;", &[])?
            .l()?;
        if data.is_null() {
            return Ok(None);
        }
        let action = env
            .call_method(&intent, "getAction", "()Ljava/lang/String;", &[])?
            .l()?;
        if action.is_null() || env.get_string(&JString::from(action))?.to_bytes() != VIEW.as_bytes()
        {
            return Ok(None);
        }
        env.call_method(
            &intent,
            "setData",
            "(Landroid/net/Uri;)Landroid/content/Intent;",
            &[JValue::Object(&JObject::null())],
        )?;
        if env.call_method(&data, "length", "()I", &[])?.i()? > 4096 {
            return Ok(None);
        }
        let text: String = env.get_string(&JString::from(data))?.into();
        Ok(Some(text))
    })
    .ok()
    .flatten()
}

fn prefs<'a>(env: &mut JNIEnv<'a>, activity: &JObject<'_>) -> Check<JObject<'a>> {
    let name = env.new_string(FILE)?;
    Ok(env
        .call_method(
            activity,
            "getSharedPreferences",
            "(Ljava/lang/String;I)Landroid/content/SharedPreferences;",
            &[JValue::Object(&name), JValue::Int(0)],
        )?
        .l()?)
}

fn key<'a>(env: &mut JNIEnv<'a>, create: bool) -> Check<JObject<'a>> {
    let provider = env.new_string(STORE)?;
    let alias = env.new_string(ALIAS)?;
    let store = env
        .call_static_method(
            "java/security/KeyStore",
            "getInstance",
            "(Ljava/lang/String;)Ljava/security/KeyStore;",
            &[JValue::Object(&provider)],
        )?
        .l()?;
    let null = JObject::null();
    env.call_method(
        &store,
        "load",
        "(Ljava/security/KeyStore$LoadStoreParameter;)V",
        &[JValue::Object(&null)],
    )?;
    let key = env
        .call_method(
            &store,
            "getKey",
            "(Ljava/lang/String;[C)Ljava/security/Key;",
            &[JValue::Object(&alias), JValue::Object(&null)],
        )?
        .l()?;
    if !key.is_null() {
        return Ok(key);
    }
    if !create {
        return Err(Failure::Unavailable);
    }

    // PURPOSE_ENCRYPT | PURPOSE_DECRYPT. Keep Android's required randomized encryption.
    let builder = env.new_object(
        "android/security/keystore/KeyGenParameterSpec$Builder",
        "(Ljava/lang/String;I)V",
        &[JValue::Object(&alias), JValue::Int(3)],
    )?;
    env.call_method(
        &builder,
        "setKeySize",
        "(I)Landroid/security/keystore/KeyGenParameterSpec$Builder;",
        &[JValue::Int(256)],
    )?;
    for (method, parameter) in [
        ("setBlockModes", "GCM"),
        ("setEncryptionPaddings", "NoPadding"),
    ] {
        let value = env.new_string(parameter)?;
        let values = env.new_object_array(1, "java/lang/String", &value)?;
        env.call_method(
            &builder,
            method,
            "([Ljava/lang/String;)Landroid/security/keystore/KeyGenParameterSpec$Builder;",
            &[JValue::Object(&values)],
        )?;
    }
    let spec = env
        .call_method(
            &builder,
            "build",
            "()Landroid/security/keystore/KeyGenParameterSpec;",
            &[],
        )?
        .l()?;
    let algorithm = env.new_string("AES")?;
    let generator = env
        .call_static_method(
            "javax/crypto/KeyGenerator",
            "getInstance",
            "(Ljava/lang/String;Ljava/lang/String;)Ljavax/crypto/KeyGenerator;",
            &[JValue::Object(&algorithm), JValue::Object(&provider)],
        )?
        .l()?;
    env.call_method(
        &generator,
        "init",
        "(Ljava/security/spec/AlgorithmParameterSpec;)V",
        &[JValue::Object(&spec)],
    )?;
    Ok(env
        .call_method(&generator, "generateKey", "()Ljavax/crypto/SecretKey;", &[])?
        .l()?)
}

fn cipher<'a>(env: &mut JNIEnv<'a>, slot: &str, iv: Option<&[u8]>) -> Check<JObject<'a>> {
    let key = key(env, iv.is_none())?;
    let transform = env.new_string("AES/GCM/NoPadding")?;
    let cipher = env
        .call_static_method(
            "javax/crypto/Cipher",
            "getInstance",
            "(Ljava/lang/String;)Ljavax/crypto/Cipher;",
            &[JValue::Object(&transform)],
        )?
        .l()?;
    if let Some(bytes) = iv {
        let bytes = env.byte_array_from_slice(bytes)?;
        let spec = env.new_object(
            "javax/crypto/spec/GCMParameterSpec",
            "(I[B)V",
            &[JValue::Int((TAG * 8) as i32), JValue::Object(&bytes)],
        )?;
        env.call_method(
            &cipher,
            "init",
            "(ILjava/security/Key;Ljava/security/spec/AlgorithmParameterSpec;)V",
            &[JValue::Int(2), JValue::Object(&key), JValue::Object(&spec)],
        )?;
    } else {
        env.call_method(
            &cipher,
            "init",
            "(ILjava/security/Key;)V",
            &[JValue::Int(1), JValue::Object(&key)],
        )?;
    }
    let aad = env.byte_array_from_slice(slot.as_bytes())?;
    env.call_method(&cipher, "updateAAD", "([B)V", &[JValue::Object(&aad)])?;
    Ok(cipher)
}

fn wipe_java(env: &mut JNIEnv<'_>, bytes: &JByteArray<'_>) -> Check<()> {
    // JNI forbids calling fill with a pending exception. The original failed
    // result is propagated by the caller after cleanup.
    if env.exception_check()? {
        env.exception_clear()?;
    }
    env.call_static_method(
        "java/util/Arrays",
        "fill",
        "([BB)V",
        &[JValue::Object(bytes), JValue::Byte(0)],
    )?;
    Ok(())
}

fn seal<'a>(env: &mut JNIEnv<'a>, slot: &str, value: &str) -> Check<JObject<'a>> {
    let cipher = cipher(env, slot, None)?;
    let plain = env.byte_array_from_slice(value.as_bytes())?;
    let result = env.call_method(&cipher, "doFinal", "([B)[B", &[JValue::Object(&plain)]);
    wipe_java(env, &plain)?;
    let encrypted = JByteArray::from(result?.l()?);
    let iv = JByteArray::from(env.call_method(&cipher, "getIV", "()[B", &[])?.l()?);
    let mut bytes = env.convert_byte_array(iv)?;
    if bytes.len() != IV || env.get_array_length(&encrypted)? as usize != value.len() + TAG {
        return Err(Failure::Unavailable);
    }
    bytes.extend_from_slice(&env.convert_byte_array(encrypted)?);
    let envelope = env.byte_array_from_slice(&bytes)?;
    Ok(env
        .call_static_method(
            "android/util/Base64",
            "encodeToString",
            "([BI)Ljava/lang/String;",
            &[JValue::Object(&envelope), JValue::Int(2)],
        )?
        .l()?)
}

fn open(env: &mut JNIEnv<'_>, slot: &str, encoded: &JObject<'_>) -> Check<String> {
    let length = env.call_method(encoded, "length", "()I", &[])?.i()?;
    if !(1..=90_000).contains(&length) {
        return Err(Failure::Unavailable);
    }
    let decoded = env
        .call_static_method(
            "android/util/Base64",
            "decode",
            "(Ljava/lang/String;I)[B",
            &[JValue::Object(encoded), JValue::Int(2)],
        )?
        .l()?;
    let bytes = env.convert_byte_array(JByteArray::from(decoded))?;
    if !(IV + TAG + 1..=MAX_BYTES + IV + TAG).contains(&bytes.len()) {
        return Err(Failure::Unavailable);
    }
    let (iv, payload) = bytes.split_at(IV);
    let cipher = cipher(env, slot, Some(iv))?;
    let encrypted = env.byte_array_from_slice(payload)?;
    let plain = JByteArray::from(
        env.call_method(&cipher, "doFinal", "([B)[B", &[JValue::Object(&encrypted)])?
            .l()?,
    );
    let result = env.convert_byte_array(&plain);
    wipe_java(env, &plain)?;
    let value = Zeroizing::new(result?);
    std::str::from_utf8(&value)
        .map(str::to_owned)
        .map_err(|_| Failure::Unavailable)
}

pub(super) fn read(app: &AndroidApp, key: &str) -> Result<Option<String>, ()> {
    if !matches!(key, "session" | "pending") {
        return Err(());
    }
    let _guard = STORAGE.lock().map_err(|_| ())?;
    attached(app, |env, activity| {
        let store = prefs(env, activity)?;
        let name = env.new_string(key)?;
        let encoded = env
            .call_method(
                &store,
                "getString",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;",
                &[JValue::Object(&name), JValue::Object(&JObject::null())],
            )?
            .l()?;
        if encoded.is_null() {
            Ok(None)
        } else {
            open(env, key, &encoded).map(Some)
        }
    })
    .map_err(|_| ())
}

pub(super) fn write(app: &AndroidApp, key: &str, value: Option<&str>) -> Result<(), ()> {
    if !matches!(key, "session" | "pending")
        || value.is_some_and(|s| s.is_empty() || s.len() > MAX_BYTES)
    {
        return Err(());
    }
    let _guard = STORAGE.lock().map_err(|_| ())?;
    attached(app, |env, activity| {
        let store = prefs(env, activity)?;
        let editor = env
            .call_method(
                &store,
                "edit",
                "()Landroid/content/SharedPreferences$Editor;",
                &[],
            )?
            .l()?;
        let name = env.new_string(key)?;
        if let Some(value) = value {
            let encrypted = seal(env, key, value)?;
            env.call_method(
                &editor,
                "putString",
                "(Ljava/lang/String;Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;",
                &[JValue::Object(&name), JValue::Object(&encrypted)],
            )?;
        } else {
            env.call_method(
                &editor,
                "remove",
                "(Ljava/lang/String;)Landroid/content/SharedPreferences$Editor;",
                &[JValue::Object(&name)],
            )?;
        }
        if !env.call_method(&editor, "commit", "()Z", &[])?.z()? {
            return Err(Failure::Unavailable);
        }
        Ok(())
    })
    .map_err(|_| ())
}
