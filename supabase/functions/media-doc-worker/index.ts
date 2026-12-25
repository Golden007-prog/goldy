import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
};

const JUDGE_USER_ID = "00000000-0000-4000-8000-000000000008";
const MAYURA_LANGS = new Set(["en-IN", "hi-IN", "bn-IN", "gu-IN", "kn-IN", "ml-IN", "mr-IN", "od-IN", "pa-IN", "ta-IN", "te-IN"]);
const CLONE_LANGS = new Set(["as-IN", "bn-IN", "en-IN", "gu-IN", "hi-IN", "kn-IN", "ml-IN", "mr-IN", "od-IN", "pa-IN", "ta-IN", "te-IN"]);
const STT_LANGS = new Set([
  "en-IN", "hi-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "kn-IN", "ml-IN", "mr-IN", "pa-IN", "od-IN",
  "as-IN", "ur-IN", "ne-IN", "kok-IN", "ks-IN", "sd-IN", "sa-IN", "sat-IN", "mni-IN", "brx-IN", "mai-IN", "doi-IN",
]);
const PREVIEW_BY_LANG: Record<string, string> = {
  "en-IN": "Hey, this is my cloned voice on Goldy. Just give me a minute, I will be right with you.",
  "bn-IN": "হ্যালো, এটা গোল্ডিতে আমার নিজের কণ্ঠস্বর। আমাকে শুধু এক মিনিট সময় দিন, আমি এখনই ফোনটা ধরছি।",
  "hi-IN": "नमस्ते, यह गोल्डी पर मेरी अपनी आवाज़ है। बस एक मिनट रुकिए, मैं अभी फोन पर आ रहा हूँ।",
  "ta-IN": "வணக்கம், இது கோல்டியில் என் குரல். ஒரு நிமிடம் பொறுங்கள், உடனே பேசுகிறேன்.",
  "te-IN": "హలో, ఇది గోల్డీలో నా గొంతు. ఒక్క నిమిషం ఆగండి, నేను ఇప్పుడే ఫోన్ తీసుకుంటున్నాను.",
  "mr-IN": "नमस्कार, हा गोल्डीवर माझा आवाज आहे. फक्त एक मिनिट थांबा, मी लगेच बोलतो.",
  "gu-IN": "નમસ્તે, આ ગોલ્ડી પર મારો અવાજ છે. બસ એક મિનિટ રાહ જુઓ, હું હમણાં જ વાત કરું છું.",
  "kn-IN": "ನಮಸ್ಕಾರ, ಇದು ಗೋಲ್ಡಿಯಲ್ಲಿ ನನ್ನ ಧ್ವನಿ. ಒಂದು ನಿಮಿಷ ಕಾಯಿರಿ, ಈಗಲೇ ಮಾತನಾಡುತ್ತೇನೆ.",
  "ml-IN": "ഹലോ, ഇത് ഗോൾഡിയിലെ എന്റെ ശബ്ദമാണ്. ഒരു മിനിറ്റ് കാത്തിരിക്കൂ, ഞാൻ ഉടൻ സംസാരിക്കാം.",
  "pa-IN": "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਇਹ ਗੋਲਡੀ 'ਤੇ ਮੇਰੀ ਆਵਾਜ਼ ਹੈ। ਬੱਸ ਇੱਕ ਮਿੰਟ ਰੁਕੋ, ਮੈਂ ਹੁਣੇ ਆ ਰਿਹਾ ਹਾਂ।",
  "od-IN": "ନମସ୍କାର, ଏହା ଗୋଲ୍ଡିରେ ମୋର ସ୍ୱର। ଟିକିଏ ଗୋଟିଏ ମିନିଟ୍ ଅପେକ୍ଷା କରନ୍ତୁ, ମୁଁ ଏବେ କଥା ହେଉଛି।",
  "as-IN": "নমস্কাৰ, এইটো গোল্ডিত মোৰ নিজৰ মাত। মাত্ৰ এক মিনিট ৰওক, মই এতিয়াই ফোনটো লৈ আছোঁ।",
};

function normalizeBaseLang(raw: string): string {
  const clean = String(raw || "").trim();
  if (!clean || clean.toLowerCase() === "auto" || clean.toLowerCase() === "unknown") return "unknown";
  const mapped = clean.replace(/^or-IN/i, "od-IN");
  const parts = mapped.split("-");
  if (parts.length >= 2) {
    const base = `${parts[0].toLowerCase()}-${parts[1].toUpperCase()}`;
    if (base === "or-IN") return "od-IN";
    if (STT_LANGS.has(base)) return base;
  }
  return "en-IN";
}

function normalizeTtsLang(raw: string): string {
  const base = normalizeBaseLang(raw);
  if (MAYURA_LANGS.has(base)) return base;
  if (base === "as-IN" || base === "mni-IN" || base === "sat-IN") return "bn-IN";
  return "hi-IN";
}

const BULBUL_SPEAKER: Record<string, { lang: string; speaker: string }> = {
  "hi-IN": { lang: "hi-IN", speaker: "ritu_hi_edtech" },
  "bn-IN": { lang: "bn-IN", speaker: "arnab_bn_conversation" },
  "ta-IN": { lang: "ta-IN", speaker: "gokul_ta_narration" },
  "te-IN": { lang: "te-IN", speaker: "kavitha_te_conversation" },
  "kn-IN": { lang: "kn-IN", speaker: "chaitra_kn_conversation" },
  "ml-IN": { lang: "ml-IN", speaker: "shubh_enhi_companion" },
  "mr-IN": { lang: "mr-IN", speaker: "ishita_mr_conversational" },
  "gu-IN": { lang: "gu-IN", speaker: "pooja_gu_conversational" },
  "pa-IN": { lang: "pa-IN", speaker: "anand_pa_conversation" },
  "od-IN": { lang: "od-IN", speaker: "shubh_enhi_companion" },
  "en-IN": { lang: "en-IN", speaker: "simran_en_edtech" },
};

function safeJson(raw: string): Record<string, unknown> {
  const c = raw.trim().replace(/^```json\s*/i, "").replace(/^```\s*/i, "").replace(/```$/g, "").trim();
  try { return JSON.parse(c); } catch {
    const s = c.indexOf("{"), e = c.lastIndexOf("}");
    if (s >= 0 && e > s) { try { return JSON.parse(c.slice(s, e + 1)); } catch { return {}; } }
    return {};
  }
}

function b64ToBytes(b64: string): Uint8Array {
  const clean = b64.includes(",") ? b64.split(",")[1] : b64;
  const bin = atob(clean.replace(/\s+/g, ""));
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

async function getKey(supaAdmin: ReturnType<typeof createClient>, userId: string): Promise<string | null> {
  const { data } = await supaAdmin.rpc("consume_quota_and_get_key", { p_user_id: userId, p_est_tokens: 1200 });
  const row = Array.isArray(data) ? data[0] : data;
  return row?.decrypted_key || Deno.env.get("SARVAM_MASTER_API_KEY") || null;
}

async function dualScriptTranslate(apiKey: string, text: string, targetLang: string, sourceLang = "en-IN") {
  const useMayura = MAYURA_LANGS.has(targetLang);
  const trRes = await fetch("https://api.sarvam.ai/translate", {
    method: "POST",
    headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
    body: JSON.stringify({
      input: text.slice(0, useMayura ? 950 : 1900),
      source_language_code: useMayura ? "auto" : sourceLang,
      target_language_code: targetLang,
      model: useMayura ? "mayura:v1" : "sarvam-translate:v1",
      ...(useMayura ? { mode: "modern-colloquial" } : {}),
    }),
  });
  const trData = trRes.ok ? await trRes.json() : {};
  const indicText = trData.translated_text ?? text;
  let romanPhonetic = text;
  if (useMayura && targetLang !== "en-IN") {
    const tlRes = await fetch("https://api.sarvam.ai/transliterate", {
      method: "POST",
      headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
      body: JSON.stringify({
        input: indicText.slice(0, 950),
        source_language_code: targetLang,
        target_language_code: "en-IN",
        spoken_form: true,
      }),
    });
    if (tlRes.ok) {
      const tlData = await tlRes.json();
      romanPhonetic = tlData.transliterated_text ?? indicText;
    }
  }
  return { indicText, romanPhonetic, model: useMayura ? "mayura:v1" : "sarvam-translate:v1", requestId: trData.request_id ?? null };
}

async function ttsQuick(
  apiKey: string,
  text: string,
  locale: string,
  speakerId?: string | null,
  ttsModel?: string | null,
  pace?: number | null
) {
  const ttsLang = normalizeTtsLang(locale);
  const m = BULBUL_SPEAKER[ttsLang] || BULBUL_SPEAKER["en-IN"];
  const chosenModel = ttsModel === "bulbul:v3" ? "bulbul:v3" : "bulbul:v4-flash";
  const chosenSpeaker = speakerId && speakerId !== "cloned_owner" ? speakerId : m.speaker;
  const safePace = typeof pace === "number" && pace >= 0.5 && pace <= 2.0 ? pace : 1.0;

  const r = await fetch("https://api.sarvam.ai/text-to-speech", {
    method: "POST",
    headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
    body: JSON.stringify({
      text: text.slice(0, 480),
      language_code: m.lang,
      model: chosenModel,
      speaker: chosenSpeaker,
      pace: safePace,
      enable_preprocessing: true,
    }),
  });
  if (r.ok) {
    const d = await r.json();
    return { audioBase64: d.audios?.[0] ?? null, requestId: d.request_id ?? null, speakerUsed: chosenSpeaker };
  }
  const r3 = await fetch("https://api.sarvam.ai/text-to-speech", {
    method: "POST",
    headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
    body: JSON.stringify({
      text: text.slice(0, 480),
      language_code: m.lang,
      model: "bulbul:v3",
      speaker: "shubh",
      pace: safePace,
      enable_preprocessing: true,
    }),
  });
  if (!r3.ok) return { audioBase64: null, requestId: null, speakerUsed: "shubh" };
  const d3 = await r3.json();
  return { audioBase64: d3.audios?.[0] ?? null, requestId: d3.request_id ?? null, speakerUsed: "shubh" };
}

async function callCloneOnce(
  apiKey: string,
  text: string,
  cloneLang: string | null,
  voiceId: string | null,
  refAudioBase64: string | null,
  pace?: number | null
): Promise<{ audioBase64: string | null; requestId: string | null; status: number }> {
  const fd = new FormData();
  if (voiceId) {
    fd.append("voice_id", voiceId);
  } else if (refAudioBase64) {
    const bytes = b64ToBytes(refAudioBase64);
    fd.append("ref_audio", new Blob([bytes], { type: "audio/wav" }), "owner_ref.wav");
    fd.append("remove_background_noise", "true");
    fd.append("enable_vad", "true");
  } else {
    return { audioBase64: null, requestId: null, status: 400 };
  }
  fd.append("text", text);
  if (cloneLang && CLONE_LANGS.has(cloneLang)) {
    fd.append("language_code", cloneLang);
  }
  if (typeof pace === "number" && pace >= 0.5 && pace <= 2.0) {
    fd.append("pace", String(pace));
  }
  fd.append("output_audio_codec", "wav");
  const r = await fetch("https://api.sarvam.ai/voices/clone", {
    method: "POST",
    headers: { "api-subscription-key": apiKey },
    body: fd,
  });
  if (!r.ok) return { audioBase64: null, requestId: null, status: r.status };
  const d = await r.json();
  const b64 = d.audio_b64 ?? d.data?.audio_b64 ?? null;
  return { audioBase64: b64, requestId: d.request_id ?? null, status: r.status };
}

async function speakClonedOrBulbul(
  apiKey: string,
  text: string,
  locale: string,
  voiceId?: string | null,
  refAudioBase64?: string | null,
  speakerId?: string | null,
  ttsModel?: string | null,
  pace?: number | null
): Promise<{ audioBase64: string | null; usedClonedVoice: boolean; requestId: string | null; speakerUsed?: string }> {
  const truncated = text.slice(0, 900);
  // Explicit non-cloned studio voice persona selected by user (259 Bulbul voices)
  if (speakerId && speakerId !== "cloned_owner") {
    const p = await ttsQuick(apiKey, truncated, locale, speakerId, ttsModel, pace);
    return { audioBase64: p.audioBase64, usedClonedVoice: false, requestId: p.requestId, speakerUsed: p.speakerUsed };
  }

  const baseLang = normalizeBaseLang(locale);
  const safeCloneLang = CLONE_LANGS.has(baseLang) ? baseLang : null;
  const hasSavedVoice = Boolean(voiceId && voiceId.length > 3 && voiceId !== "adhoc_ref_audio");
  const hasRef = Boolean(refAudioBase64 && refAudioBase64.length > 200);

  if (hasSavedVoice) {
    try {
      const c1 = await callCloneOnce(apiKey, truncated, safeCloneLang, String(voiceId), null, pace);
      if (c1.audioBase64) return { audioBase64: c1.audioBase64, usedClonedVoice: true, requestId: c1.requestId, speakerUsed: "cloned_owner" };
    } catch { /* Retry with ref below if present */ }
  }
  if (hasRef) {
    try {
      const c2 = await callCloneOnce(apiKey, truncated, safeCloneLang, null, String(refAudioBase64), pace);
      if (c2.audioBase64) return { audioBase64: c2.audioBase64, usedClonedVoice: true, requestId: c2.requestId, speakerUsed: "cloned_owner_ref" };
    } catch { /* Fallback below */ }
  }
  const fb = await ttsQuick(apiKey, truncated, locale, null, null, pace);
  return { audioBase64: fb.audioBase64, usedClonedVoice: false, requestId: fb.requestId, speakerUsed: fb.speakerUsed };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  const supaUrl = Deno.env.get("SUPABASE_URL")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const supaAdmin = createClient(supaUrl, serviceKey);

  try {
    if (req.method === "GET") {
      return Response.json({ ok: true, service: "media-doc-worker-v4" }, { headers: CORS });
    }
    const body = await req.json();
    const userId = JUDGE_USER_ID;
    const apiKey = await getKey(supaAdmin, userId);
    if (!apiKey) return Response.json({ ok: false, error: "Sarvam API key unavailable" }, { status: 503, headers: CORS });

    const action = String(body.action || "");

    // Goldy v4.2: Create Persistent Cloned Voice (Content Studio POST /voices/create with 403 auto-evict + native previews)
    if (action === "create_voice_clone") {
      const audioBase64 = String(body.audioBase64 || "");
      const voiceName = String(body.voiceName || "Goldy Owner Voice").slice(0, 80);
      const baseLang = normalizeBaseLang(String(body.language || "en-IN"));
      const safeLang = CLONE_LANGS.has(baseLang) ? baseLang : "en-IN";
      if (audioBase64.length < 200) {
        return Response.json({ ok: false, error: "Please record 8-15 seconds of clear speech." }, { status: 400, headers: CORS });
      }
      const bytes = b64ToBytes(audioBase64);
      const callCreate = async () => {
        const fd = new FormData();
        fd.append("file", new Blob([bytes], { type: "audio/wav" }), "owner_enroll.wav");
        fd.append("name", voiceName);
        fd.append("language", safeLang);
        fd.append("remove_background_noise", "true");
        return await fetch("https://api.sarvam.ai/voices/create", {
          method: "POST",
          headers: { "api-subscription-key": apiKey },
          body: fd,
        });
      };

      let res = await callCreate();
      // Auto-free an old Goldy probe/voice if org 50-voice cap is reached (403)
      if (res.status === 403) {
        try {
          const lr = await fetch("https://api.sarvam.ai/voices?limit=50", { headers: { "api-subscription-key": apiKey } });
          if (lr.ok) {
            const lj = await lr.json();
            const list = Array.isArray(lj?.data) ? lj.data : (Array.isArray(lj?.voices) ? lj.voices : []);
            const candidate = list.find((v: Record<string, unknown>) => String(v?.name || "").startsWith("Goldy"));
            const oldId = String(candidate?.voice_id || candidate?.id || "");
            if (oldId) {
              await fetch(`https://api.sarvam.ai/voices/delete/${encodeURIComponent(oldId)}`, {
                method: "DELETE",
                headers: { "api-subscription-key": apiKey },
              });
              res = await callCreate();
            }
          }
        } catch { /* Proceed to fallback */ }
      }

      const rJson = await res.json().catch(() => ({}));
      const voiceId = String(rJson?.data?.voice_id || rJson?.voice_id || "");
      const referenceText = String(rJson?.data?.reference_text || rJson?.reference_text || "");
      const previewLine = String(body.previewText || PREVIEW_BY_LANG[safeLang] || PREVIEW_BY_LANG["en-IN"]).slice(0, 400);

      if (res.ok && voiceId) {
        const preview = await speakClonedOrBulbul(apiKey, previewLine, safeLang, voiceId, audioBase64);
        return Response.json({
          ok: true,
          voiceId,
          useRefAudioFallback: false,
          createStatus: res.status,
          referenceText,
          previewAudioBase64: preview.audioBase64,
          usedClonedVoice: preview.usedClonedVoice,
          note: "Permanent cloned voice created and verified.",
        }, { headers: CORS });
      }
      // Graceful ad-hoc reference voice clone fallback (keeps real user voice!)
      const adhoc = await speakClonedOrBulbul(apiKey, previewLine, safeLang, null, audioBase64);
      return Response.json({
        ok: Boolean(voiceId || adhoc.usedClonedVoice),
        voiceId: adhoc.usedClonedVoice ? "adhoc_ref_audio" : "",
        useRefAudioFallback: true,
        createStatus: res.status,
        referenceText,
        note: adhoc.usedClonedVoice
          ? "Using live reference voice clone mode (speak 10-15s matching selected language for permanent ID)."
          : "Sample was too quiet or language mismatched — please select the matching language and read clearly for 10-12s.",
        previewAudioBase64: adhoc.audioBase64,
        usedClonedVoice: adhoc.usedClonedVoice,
      }, { headers: CORS });
    }

    // Goldy v4.2: Speak Any Text in User's Cloned Voice or Any of 259 Studio Voices
    if (action === "cloned_voice_speak") {
      const text = String(body.text || PREVIEW_BY_LANG[normalizeBaseLang(String(body.locale || "en-IN"))] || PREVIEW_BY_LANG["en-IN"]);
      const locale = String(body.locale || "en-IN");
      const voiceId = body.voiceId ? String(body.voiceId) : null;
      const refAudioBase64 = body.refAudioBase64 ? String(body.refAudioBase64) : null;
      const speakerId = body.speakerId ? String(body.speakerId) : null;
      const ttsModel = body.ttsModel ? String(body.ttsModel) : null;
      const pace = typeof body.pace === "number" ? body.pace : null;
      const out = await speakClonedOrBulbul(apiKey, text, locale, voiceId, refAudioBase64, speakerId, ttsModel, pace);
      return Response.json({ ok: Boolean(out.audioBase64), ...out }, { headers: CORS });
    }

    // Goldy v4.2: Saaras v4 Code-Mix STT (respects selected particular language!)
    if (action === "saaras_transcribe") {
      const audioBase64 = String(body.audioBase64 || "");
      if (audioBase64.length < 100) return Response.json({ ok: false, error: "Empty audio" }, { status: 400, headers: CORS });
      const strictLanguage = body.strictLanguage !== false;
      const rawLocale = String(body.locale || "en-IN");
      const langCode = (!strictLanguage || rawLocale.toLowerCase() === "auto" || rawLocale.toLowerCase() === "unknown")
        ? "unknown"
        : normalizeBaseLang(rawLocale);
      const fd = new FormData();
      fd.append("file", new Blob([b64ToBytes(audioBase64)], { type: "audio/wav" }), "cmd.wav");
      fd.append("model", "saaras:v4");
      fd.append("mode", "codemix");
      fd.append("language_code", langCode);
      const defaultKeyterms = [
        "Hey Goldy", "Ok Goldy", "Hello Goldy", "Goldy", "Goldy stop", "Start talking",
        "হে গোল্ডি", "গোল্ডি", "हे गोल्डी", "गोल्डी", "கோல்டி", "గోల్డీ", "ಗೋಲ್ಡಿ",
        "open YouTube", "open YouTube for me", "open WhatsApp", "open Chrome", "open Instagram", "open Spotify", "open Maps",
        "type for me", "write for me", "dictate for me", "press enter", "clear text", "paste",
        "scroll down", "scroll up", "go back", "go home", "take screenshot",
        "flashlight on", "flashlight off", "set alarm", "set timer", "battery percentage",
        "Wi-Fi settings", "Bluetooth", "Kindle", "Camera", "explain this sentence",
        "call Maa", "call Papa", "play on YouTube"
      ];
      const customKeyterms = Array.isArray(body.keyterms) ? body.keyterms.map(String).slice(0, 45) : defaultKeyterms;
      fd.append("keyterms", JSON.stringify(customKeyterms));
      const r = await fetch("https://api.sarvam.ai/speech-to-text", {
        method: "POST",
        headers: { "api-subscription-key": apiKey },
        body: fd,
      });
      const j = await r.json().catch(() => ({}));
      return Response.json({
        ok: r.ok,
        transcript: String(j.transcript || ""),
        detectedLocale: String(j.language_code || (langCode === "unknown" ? "en-IN" : langCode)),
        languageSent: langCode,
        confidence: Number(j.language_probability || 0),
        requestId: j.request_id ?? null,
      }, { headers: CORS });
    }

    // Goldy v4.0: Dictate Clean Voice Typing
    if (action === "dictate_clean") {
      const audioBase64 = String(body.audioBase64 || "");
      const rawLocale = String(body.locale || "en-IN");
      const dictateLang = rawLocale === "od-IN" ? "or-IN" : rawLocale;
      if (audioBase64.length < 100) return Response.json({ ok: false, error: "Empty audio" }, { status: 400, headers: CORS });
      const fd = new FormData();
      fd.append("file", new Blob([b64ToBytes(audioBase64)], { type: "audio/wav" }), "dictate.wav");
      fd.append("model", "dictate-v1");
      fd.append("language_code", dictateLang);
      fd.append("style", JSON.stringify({ preset: "clean", rules: "Fix punctuation, remove filler words, keep natural Indian tone." }));
      if (body.contextText) fd.append("context", JSON.stringify({ text: String(body.contextText).slice(0, 1000) }));
      const r = await fetch("https://api.sarvam.ai/v2/dictate", {
        method: "POST",
        headers: { "api-subscription-key": apiKey },
        body: fd,
      });
      const j = await r.json().catch(() => ({}));
      return Response.json({
        ok: r.ok,
        text: String(j.text || j.transcript || ""),
        transcript: String(j.transcript || ""),
      }, { headers: CORS });
    }

    // Goldy v4.0: Touchless Camera Product Identifier & Step-by-Step How-To Guide
    if (action === "camera_product_howto") {
      const dataUri = String(body.imageDataUri || "");
      const userQuestion = String(body.userQuestion || "What is this product and how do I use it?").slice(0, 400);
      const locale = String(body.locale || "en-IN");
      const voiceId = body.voiceId ? String(body.voiceId) : null;
      const refAudioBase64 = body.refAudioBase64 ? String(body.refAudioBase64) : null;
      if (!dataUri.startsWith("data:image/")) {
        return Response.json({ ok: false, error: "Expected inline image URI" }, { status: 400, headers: CORS });
      }
      const t0 = performance.now();
      const vr = await fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "gemma4",
          max_tokens: 900,
          temperature: 0.2,
          messages: [{
            role: "user",
            content: [
              {
                type: "text",
                text: `The user pointed their phone camera and asked: "${userQuestion}".
Identify what this product/object is, what it is used for, any safety/expiry caution visible, and 3 simple step-by-step "How to use it" instructions.
Respond warmly and clearly in locale ${locale} native script (max 120 words, plain clean bullets, zero jargon).`,
              },
              { type: "image_url", image_url: { url: dataUri } },
            ],
          }],
        }),
      });
      const latencyMs = Math.round(performance.now() - t0);
      if (!vr.ok) return Response.json({ ok: false, error: `Vision HTTP ${vr.status}` }, { status: vr.status, headers: CORS });
      const vj = await vr.json();
      const explanation = String(vj.choices?.[0]?.message?.content || "Could not clearly see the item. Please hold it steady in good light.");
      const spoken = await speakClonedOrBulbul(apiKey, explanation, locale, voiceId, refAudioBase64);
      return Response.json({
        ok: true,
        explanation,
        locale,
        latencyMs,
        audioBase64: spoken.audioBase64,
        usedClonedVoice: spoken.usedClonedVoice,
      }, { headers: CORS });
    }

    // Existing actions preserved
    if (action === "mispronunciation_resolve") {
      const word = String(body.word || "epitome");
      const attempted = String(body.attempted || "epi-tome");
      const sentence = String(body.sentence || `This book is the epitome of clear vernacular engineering.`);
      const motherTongue = String(body.motherTongue || "hi-IN");
      const prompt = `Word: "${word}" in sentence: "${sentence}". User pronounced it as "${attempted}". Explain in language code ${motherTongue} using native script. Return strict JSON: {"native_meaning":"...","native_syllable_guide":"...","everyday_example":"...","voice_coach_line":"..."}`;
      const llmRes = await fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({ model: "sarvam-105b-conversations", messages: [{ role: "user", content: prompt }], temperature: 0.2, max_tokens: 1024, response_format: { type: "json_object" } }),
      });
      const llmJson = llmRes.ok ? await llmRes.json() : {};
      const card = safeJson(String(llmJson?.choices?.[0]?.message?.content || "{}"));
      const voiceLine = String(card.voice_coach_line || card.native_meaning || word);
      const [tts, tr] = await Promise.all([ttsQuick(apiKey, voiceLine, motherTongue), dualScriptTranslate(apiKey, word, motherTongue)]);
      return Response.json({ word, attempted, motherTongue, card, mayura: tr, audioBase64: tts.audioBase64, requestId: llmJson.id ?? null }, { headers: CORS });
    }

    if (action === "karaoke_prepare") {
      const text = String(body.text || "I am shipping a vernacular AI product for India today.");
      const targetLang = String(body.locale || "hi-IN");
      const tr = await dualScriptTranslate(apiKey, text, targetLang);
      const spokenAudio = body.withAudio ? await ttsQuick(apiKey, tr.indicText, targetLang) : { audioBase64: null, requestId: null };
      return Response.json({ englishPrompt: text, indicScript: tr.indicText, romanPhonetic: tr.romanPhonetic, translationModel: tr.model, audioBase64: spokenAudio.audioBase64, requestId: tr.requestId }, { headers: CORS });
    }

    if (action === "cowork_execute") {
      const taskTitle = String(body.taskTitle || "Break down my daily checklist into 2-minute steps");
      const locale = String(body.locale || "hi-IN");
      const t0 = performance.now();
      const resp = await fetch("https://api.sarvam.ai/v2/responses", {
        method: "POST",
        headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-105b",
          reasoning: { effort: "low" },
          max_output_tokens: 1536,
          instructions: `Produce a crisp 4-step plan in ${locale} as JSON: {"summary":"...","steps":[{"step":1,"title":"...","duration":"2 min","owner":"user","artifact":"..."}]}`,
          input: taskTitle,
          text: { format: { type: "json_object" } },
        }),
      });
      const rJson = resp.ok ? await resp.json() : {};
      const outputText = rJson?.output?.find?.((o: Record<string, unknown>) => o.type === "message")?.content?.[0]?.text || rJson?.output_text || "{}";
      const parsed = safeJson(String(outputText));
      return Response.json({ ok: true, taskTitle, locale, latencyMs: Math.round(performance.now() - t0), summary: parsed.summary || "Plan ready", steps: Array.isArray(parsed.steps) ? parsed.steps : [] }, { headers: CORS });
    }

    if (action === "camera_vision") {
      const dataUri = String(body.imageDataUri || "");
      const mode = String(body.mode || "LIVE_SIGN_MENU_AR");
      const locale = String(body.locale || "hi-IN");
      if (!dataUri.startsWith("data:image/")) return Response.json({ error: "Expected inline data:image/* URI" }, { status: 400, headers: CORS });
      const t0 = performance.now();
      const vr = await fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "gemma4",
          max_tokens: 800,
          temperature: 0.2,
          messages: [{ role: "user", content: [{ type: "text", text: `Identify and explain clearly in locale ${locale}.` }, { type: "image_url", image_url: { url: dataUri } }] }],
        }),
      });
      const vj = await vr.json();
      const caption = vj.choices?.[0]?.message?.content || "No text detected";
      const tts = await ttsQuick(apiKey, caption, locale);
      return Response.json({ ok: true, mode, locale, caption, latencyMs: Math.round(performance.now() - t0), audioBase64: tts.audioBase64, model: "gemma4" }, { headers: CORS });
    }

    return Response.json({ error: `Unknown action: ${action}` }, { status: 400, headers: CORS });
  } catch (err) {
    return Response.json({ ok: false, error: err instanceof Error ? err.message : String(err) }, { status: 500, headers: CORS });
  }
});
