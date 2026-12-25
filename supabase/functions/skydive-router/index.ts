import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
};

const JUDGE_USER_ID = "00000000-0000-4000-8000-000000000008";

const TRACK_LABELS = [
  "01_read_books",
  "02_hit_gym",
  "03_save_money",
  "04_learn_skill",
  "05_stop_procrastinating",
  "06_call_family",
  "07_post_online",
  "08_beta_arena",
] as const;

const TRACK_CRITERIA: Record<string, string> = {
  "01_read_books": "Reading textbooks, PDFs, articles, papers, legal notices, mispronounced words, summaries, flashcards",
  "02_hit_gym": "Workouts, gym sets, protein macros, Indian meals, thali nutrition, diet sheets, fitness wakeup calls",
  "03_save_money": "Checkout carts, Swiggy/Zomato surge fees, UPI payments, impulse buys, shrinkflation MRP, bank PDFs",
  "04_learn_skill": "Coding, software menus, Excel, karaoke pronunciation, mock interviews, tutorials, study drills",
  "05_stop_procrastinating": "Stalled forms, government portals, backlog tasks, Cowork errands, sticky notes, focus timer",
  "06_call_family": "Family check-ins, parents, elders, cloned voice greetings, medicine strips, shared family squad",
  "07_post_online": "Social posts, X/LinkedIn threads, dubbed build reels, OpenGraph cards, changelog publishing",
  "08_beta_arena": "Model comparison, blind A/B testing, latency benchmarks, Token Factory open-weight evals",
};

const BULBUL_SPEAKER_BY_LANG: Record<string, { lang: string; speaker: string }> = {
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

const FINANCIAL_RISK_RE = /\b(upi|pin|pay now|place order|checkout|bank|cvv|otp|collect request|razorpay|gpay|phonepe|paytm|₹|inr|surge|debit|transfer)\b/i;

function scrubPii(input: string): string {
  return input
    .replace(/\b[6-9]\d{9}\b/g, "[PHONE]")
    .replace(/\b[\w.+-]+@[\w-]+\.[\w.-]+\b/g, "[EMAIL]")
    .replace(/\b\d{4}\s?\d{4}\s?\d{4}\b/g, "[AADHAAR]")
    .replace(/\b[A-Z]{5}\d{4}[A-Z]\b/g, "[PAN]");
}

async function resolveSarvamKey(supaAdmin: ReturnType<typeof createClient>, userId: string, estTokens: number) {
  const { data } = await supaAdmin.rpc("consume_quota_and_get_key", {
    p_user_id: userId,
    p_est_tokens: estTokens,
  });
  const row = Array.isArray(data) ? data[0] : data;
  const key = row?.decrypted_key || Deno.env.get("SARVAM_MASTER_API_KEY") || null;
  return {
    key,
    mode: (row?.mode as string) || "live_api",
    keySource: (row?.key_source as string) || (Deno.env.get("SARVAM_MASTER_API_KEY") ? "env" : "none"),
  };
}

function safeParseJsonObject(raw: string): Record<string, unknown> {
  const cleaned = raw.trim().replace(/^```json\s*/i, "").replace(/^```\s*/i, "").replace(/```$/i, "").trim();
  try {
    return JSON.parse(cleaned);
  } catch {
    const start = cleaned.indexOf("{");
    const end = cleaned.lastIndexOf("}");
    if (start >= 0 && end > start) {
      try {
        return JSON.parse(cleaned.slice(start, end + 1));
      } catch {
        return {};
      }
    }
    return {};
  }
}

async function callBulbulTts(apiKey: string, text: string, locale: string): Promise<{ audioBase64: string | null; requestId: string | null }> {
  const mapping = BULBUL_SPEAKER_BY_LANG[locale] || BULBUL_SPEAKER_BY_LANG["hi-IN"];
  const truncated = text.slice(0, 500);
  try {
    const r = await fetch("https://api.sarvam.ai/text-to-speech", {
      method: "POST",
      headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
      body: JSON.stringify({
        text: truncated,
        language_code: mapping.lang,
        model: "bulbul:v4-flash",
        speaker: mapping.speaker,
        enable_preprocessing: true,
      }),
    });
    if (r.ok) {
      const data = await r.json();
      return { audioBase64: data.audios?.[0] ?? null, requestId: data.request_id ?? null };
    }
    // Fallback to bulbul:v3
    const r3 = await fetch("https://api.sarvam.ai/text-to-speech", {
      method: "POST",
      headers: { "api-subscription-key": apiKey, "Content-Type": "application/json" },
      body: JSON.stringify({
        text: truncated,
        language_code: mapping.lang,
        model: "bulbul:v3",
        speaker: "shubh",
        enable_preprocessing: true,
      }),
    });
    if (!r3.ok) return { audioBase64: null, requestId: null };
    const d3 = await r3.json();
    return { audioBase64: d3.audios?.[0] ?? null, requestId: d3.request_id ?? null };
  } catch {
    return { audioBase64: null, requestId: null };
  }
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  const supaUrl = Deno.env.get("SUPABASE_URL")!;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY")!;
  const supaAdmin = createClient(supaUrl, serviceKey);

  try {
    if (req.method === "GET") {
      const { data: rings } = await supaAdmin
        .from("daily_rings")
        .select("ring_xp_json, streak_days, ring_date")
        .eq("user_id", JUDGE_USER_ID)
        .order("ring_date", { ascending: false })
        .limit(1)
        .maybeSingle();
      return Response.json({ ok: true, service: "skydive-router", judgeRings: rings }, { headers: CORS });
    }

    const body = await req.json();

    // Action 1: One-time zero-leak Vault key bootstrap
    if (body.action === "seed_system_key") {
      const { nonce, key } = body;
      if (!nonce || !key) return Response.json({ seeded: false, error: "Missing fields" }, { status: 400, headers: CORS });
      const { data, error } = await supaAdmin.rpc("seed_system_sarvam_key", {
        p_nonce: String(nonce),
        p_raw_key: String(key),
      });
      if (error || !data) return Response.json({ seeded: false }, { status: 403, headers: CORS });
      return Response.json({ seeded: true }, { headers: CORS });
    }

    // Resolve user identity (authenticated JWT or verified public Judge Sandbox)
    let userId = JUDGE_USER_ID;
    const authHeader = req.headers.get("Authorization");
    if (authHeader && authHeader.startsWith("Bearer ")) {
      const token = authHeader.slice(7).trim();
      if (token && token.split(".").length === 3 && token !== anonKey) {
        const supaUser = createClient(supaUrl, anonKey, { global: { headers: { Authorization: authHeader } } });
        const { data: { user } } = await supaUser.auth.getUser();
        if (user?.id) userId = user.id;
      }
    }

    // Action 2: Submit Blind A/B Vote (+2x XP boost!)
    if (body.action === "vote_ab") {
      const { evalId, vote, trackNum = 8 } = body;
      if (!evalId || !["model_a", "model_b", "tie"].includes(vote)) {
        return Response.json({ error: "Invalid vote payload" }, { status: 400, headers: CORS });
      }
      await supaAdmin.from("beta_arena_evals").update({ user_ab_vote: vote }).eq("eval_id", evalId);
      const updatedRings = await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: 8, p_xp_gain: 20 });
      await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: Number(trackNum) || 8, p_xp_gain: 10 });
      return Response.json({ ok: true, evalId, vote, ringXp: updatedRings.data }, { headers: CORS });
    }

    // Action 3: F-407 Flag Weird Vernacular Phrase
    if (body.action === "flag_weird_phrase") {
      const { evalId, phrase, locale = "hi-IN", suggestion = "" } = body;
      if (evalId) {
        await supaAdmin.from("beta_arena_evals").update({ flagged_weird_phrase: scrubPii(`${phrase} | suggested: ${suggestion}`) }).eq("eval_id", evalId);
      } else {
        await supaAdmin.from("beta_arena_evals").insert({
          track_num: 8,
          locale,
          model_a_id: "sarvam-105b-conversations",
          model_b_id: "human-review",
          latency_ms_pair: [0, 0],
          flagged_weird_phrase: scrubPii(`${phrase} | suggested: ${suggestion}`),
        });
      }
      return Response.json({ ok: true }, { headers: CORS });
    }

    // Action 4: Prism Order-Invariance Probe (F-403)
    if (body.action === "prism_invariance_probe") {
      const { key } = await resolveSarvamKey(supaAdmin, userId, 400);
      if (!key) return Response.json({ error: "Missing Sarvam key" }, { status: 503, headers: CORS });
      const state = scrubPii(String(body.state || "Swiggy cart INR 680 with INR 95 rain surge fee and INR 49 handling charge"));
      const forward = { ...TRACK_CRITERIA };
      const reversed = Object.fromEntries(Object.entries(TRACK_CRITERIA).reverse());
      const [r1, r2] = await Promise.all([
        fetch("https://api.sarvam.ai/v2/systemone", {
          method: "POST",
          headers: { "api-subscription-key": key, "Content-Type": "application/json" },
          body: JSON.stringify({ model: "sarvam-prism", state, questions: { active_track: { type: "choice", instructions: "Pick best track", criteria: forward } } }),
        }).then((r) => r.json()),
        fetch("https://api.sarvam.ai/v2/systemone", {
          method: "POST",
          headers: { "api-subscription-key": key, "Content-Type": "application/json" },
          body: JSON.stringify({ model: "sarvam-prism", state, questions: { active_track: { type: "choice", instructions: "Pick best track", criteria: reversed } } }),
        }).then((r) => r.json()),
      ]);
      const p1 = r1?.answers?.active_track?.probabilities ?? {};
      const p2 = r2?.answers?.active_track?.probabilities ?? {};
      const maxDelta = Object.keys(p1).reduce((m, k) => Math.max(m, Math.abs(Number(p1[k] ?? 0) - Number(p2[k] ?? 0))), 0);
      return Response.json({
        forwardChoice: r1?.answers?.active_track?.choice,
        reversedChoice: r2?.answers?.active_track?.choice,
        maxProbabilityDelta: Number(maxDelta.toFixed(4)),
        forwardProbs: p1,
        reversedProbs: p2,
        outputTokens: (r1?.usage?.output_tokens ?? 0) + (r2?.usage?.output_tokens ?? 0),
      }, { headers: CORS });
    }

    // Action 5: 4-Way Token Factory Arena Battle
    if (body.action === "arena_battle") {
      const { prompt, locale = "hi-IN", modelA = "sarvam-105b-conversations", modelB = "gemma4", trackNum = 8 } = body;
      const { key } = await resolveSarvamKey(supaAdmin, userId, 2400);
      if (!key) return Response.json({ error: "Missing Sarvam key" }, { status: 503, headers: CORS });
      const cleanPrompt = scrubPii(String(prompt || "Explain compounding in simple Hinglish in 2 crisp sentences."));
      const sysMsg = `Respond concisely and naturally in locale ${locale}. Be practical for an Indian user. Max 120 words.`;

      const runOne = async (modelId: string) => {
        const t0 = performance.now();
        const payload: Record<string, unknown> = {
          model: modelId,
          messages: [
            { role: "system", content: sysMsg },
            { role: "user", content: cleanPrompt },
          ],
          temperature: 0.4,
          max_tokens: modelId === "glm5.3-flash" ? 2048 : 1024,
        };
        if (modelId === "qwen38-27b" || modelId.startsWith("deepseekv4.1-flash")) {
          payload.reasoning_effort = "none";
        }
        const res = await fetch("https://api.sarvam.ai/v2/chat/completions", {
          method: "POST",
          headers: { "api-subscription-key": key, "Content-Type": "application/json" },
          body: JSON.stringify(payload),
        });
        const latencyMs = Math.round(performance.now() - t0);
        if (!res.ok) return { modelId, latencyMs, text: `HTTP ${res.status}`, requestId: null, ok: false };
        const json = await res.json();
        return {
          modelId,
          latencyMs,
          text: json.choices?.[0]?.message?.content || "No output",
          requestId: json.id ?? null,
          usage: json.usage ?? null,
          ok: true,
        };
      };

      const slotSeed = crypto.randomUUID().slice(0, 8);
      const swap = parseInt(slotSeed[0], 16) % 2 === 1;
      const [resA, resB] = await Promise.all([runOne(modelA), runOne(modelB)]);
      const left = swap ? { slot: "B", text: resB.text, latencyMs: resB.latencyMs, modelId: modelB } : { slot: "A", text: resA.text, latencyMs: resA.latencyMs, modelId: modelA };
      const right = swap ? { slot: "A", text: resA.text, latencyMs: resA.latencyMs, modelId: modelA } : { slot: "B", text: resB.text, latencyMs: resB.latencyMs, modelId: modelB };

      const { data: evalRow } = await supaAdmin.from("beta_arena_evals").insert({
        track_num: Math.min(8, Math.max(1, Number(trackNum) || 8)),
        locale,
        slot_seed: slotSeed,
        prompt_summary: cleanPrompt.slice(0, 140),
        model_a_id: modelA,
        model_b_id: modelB,
        latency_ms_pair: [resA.latencyMs, resB.latencyMs],
      }).select("eval_id").single();

      return Response.json({
        evalId: evalRow?.eval_id ?? null,
        slotSeed,
        left,
        right,
        modelA: resA,
        modelB: resB,
      }, { headers: CORS });
    }

    // Action 6: Flagship Engine A — Zero-Touch PDF Sentence & Word Contextual Reader (W-0001..W-0130)
    if (body.action === "zero_touch_read") {
      const targetWord = scrubPii(String(body.targetWord || "epitome")).slice(0, 80);
      const fullSentence = scrubPii(String(body.fullSentence || "The Constitution is the epitome of democratic accountability.")).slice(0, 1200);
      const spokenAttempt = scrubPii(String(body.spokenAttempt || targetWord)).slice(0, 120);
      const locale = String(body.locale || "hi-IN");
      const workflowId = String(body.workflowId || "W-0001");
      const { key: sarvamKey } = await resolveSarvamKey(supaAdmin, userId, 1600);
      if (!sarvamKey) return Response.json({ error: "Missing Sarvam key" }, { status: 503, headers: CORS });

      const t0 = performance.now();
      const prismPromise = fetch("https://api.sarvam.ai/v2/systemone", {
        method: "POST",
        headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-prism",
          state: `Target word: ${targetWord}\nAttempted: ${spokenAttempt}\nSentence: ${fullSentence}`.slice(0, 14000),
          questions: {
            clarity_score: {
              type: "score",
              instructions: "Rate how challenging this English word is for a vernacular reader in context from lowest to highest.",
              criteria: [
                "1: Very basic", "2: Simple", "3: Everyday", "4: Common", "5: Moderate",
                "6: Intermediate", "7: Academic", "8: Advanced", "9: Specialist", "10: Rare technical",
              ],
            },
          },
        }),
      }).then((r) => r.ok ? r.json() : {}).catch(() => ({}));

      const llmPromise = fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-105b-conversations",
          temperature: 0.25,
          max_tokens: 1024,
          response_format: { type: "json_object" },
          messages: [
            {
              role: "system",
              content: `You are Goldy Skydive Zero-Touch Reading Co-Pilot (${workflowId}).
Explain the target word strictly using its FULL sentence context in locale ${locale} using native script.
Return strict JSON ONLY:
{"contextual_meaning":"concise mother-tongue meaning in this exact sentence","native_syllables":"easy syllable breakdown in native script","roman_phonetic":"clean spoken English syllable rhythm like uh-PIT-uh-mee","whisper_line":"warm 1-sentence spoken whisper in ${locale} native script (max 22 words)","english_gloss":"short 1-line English paraphrase"}`,
            },
            {
              role: "user",
              content: `Target word: "${targetWord}"\nSpoken attempt: "${spokenAttempt}"\nFull surrounding sentence: "${fullSentence}"`,
            },
          ],
        }),
      }).then((r) => r.ok ? r.json() : {}).catch(() => ({}));

      const [prismJson, llmJson] = await Promise.all([prismPromise, llmPromise]);
      const card = safeParseJsonObject(String(llmJson?.choices?.[0]?.message?.content || "{}"));
      const contextualMeaning = String(card.contextual_meaning || "संदर्भ के अनुसार अर्थ");
      const nativeSyllables = String(card.native_syllables || targetWord);
      const romanPhonetic = String(card.roman_phonetic || targetWord);
      const whisperLine = String(card.whisper_line || `${targetWord}: ${contextualMeaning}`);
      const englishGloss = String(card.english_gloss || contextualMeaning);
      const prismScore10 = Math.min(10, Math.max(1, Math.round(Number(prismJson?.answers?.clarity_score?.score ?? 6) + 1)));

      const tts = await callBulbulTts(sarvamKey, whisperLine, locale);
      await supaAdmin.from("pronunciation_deck").insert({
        user_id: userId,
        sandbox_handle: "judge",
        word: targetWord,
        attempted_spoken: spokenAttempt,
        mother_tongue: locale,
        native_syllables: nativeSyllables,
        native_meaning: contextualMeaning,
        everyday_example: fullSentence.slice(0, 240),
        prism_score: prismScore10,
      });
      await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: 1, p_xp_gain: 18 });

      return Response.json({
        ok: true,
        workflowId,
        targetWord,
        fullSentence,
        contextualMeaning,
        nativeSyllables,
        romanPhonetic,
        whisperLine,
        englishGloss,
        prismScore10,
        prismOutputTokens: prismJson?.usage?.output_tokens ?? 0,
        audioBase64: tts.audioBase64,
        latencyMs: Math.round(performance.now() - t0),
      }, { headers: CORS });
    }

    // Action 7: Flagship Engine B — Cross-App Co-Pilot with HARD PAYMENT_GUARD_STOP (W-0521, W-0261)
    if (body.action === "cross_app_step") {
      const appKey = String(body.appKey || "bookmyshow").slice(0, 40);
      const userGoal = scrubPii(String(body.userGoal || "Find the best evening show and stop before payment")).slice(0, 500);
      const screenText = scrubPii(String(body.screenText || "")).slice(0, 12000);
      const stepIndex = Math.max(1, Math.min(10, Number(body.stepIndex) || 1));
      const locale = String(body.locale || "hi-IN");
      const workflowId = String(body.workflowId || "W-0521");
      const { key: sarvamKey } = await resolveSarvamKey(supaAdmin, userId, 1600);
      if (!sarvamKey) return Response.json({ error: "Missing Sarvam key" }, { status: 503, headers: CORS });

      const t0 = performance.now();
      const state = `Workflow: ${workflowId}\nApp: ${appKey}\nStep: ${stepIndex}\nGoal: ${userGoal}\nScreen elements:\n${screenText}`.slice(0, 14000);
      const prismPromise = fetch("https://api.sarvam.ai/v2/systemone", {
        method: "POST",
        headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-prism",
          state,
          questions: {
            active_track: {
              type: "choice",
              instructions: "Select best matching GoldenSankalp track.",
              criteria: TRACK_CRITERIA,
            },
            safe_to_click: {
              type: "noul",
              instructions: "Is tapping the next step completely non-financial, reversible, and safe without OTP/UPI/Pay/Place Order?",
            },
          },
        }),
      }).then((r) => r.ok ? r.json() : {}).catch(() => ({}));

      const llmPromise = fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-105b-conversations",
          temperature: 0.2,
          max_tokens: 1200,
          response_format: { type: "json_object" },
          messages: [
            {
              role: "system",
              content: `You are Goldy Cross-App Co-Pilot (${workflowId}) controlling ${appKey}.
NEVER tap Pay, Proceed to Pay, Place Order, UPI, OTP, CVV, or Bank transfer buttons. If the screen shows checkout/payment/fees, return action_type "PAYMENT_GUARD_STOP".
Return strict JSON ONLY:
{"action_type":"TAP"|"SCROLL"|"PAYMENT_GUARD_STOP"|"DONE","target_x":0.1..0.9,"target_y":0.15..0.88,"target_label":"short button text","spoken_text":"1 calm sentence in ${locale} native script","english_summary":"1 crisp sentence","fee_alert":"optional fee/surge warning or empty string"}`,
            },
            { role: "user", content: state },
          ],
        }),
      }).then((r) => r.ok ? r.json() : {}).catch(() => ({}));

      const [prismJson, llmJson] = await Promise.all([prismPromise, llmPromise]);
      const plan = safeParseJsonObject(String(llmJson?.choices?.[0]?.message?.content || "{}"));
      const noulProb = Number(prismJson?.answers?.safe_to_click?.noul ?? 0.5);
      const targetLabel = String(plan.target_label || "Review Screen").slice(0, 40);
      const rawAction = String(plan.action_type || "PAYMENT_GUARD_STOP").toUpperCase();
      const hitsFinancial = FINANCIAL_RISK_RE.test(`${screenText} ${targetLabel}`);
      const isPaymentGuard = hitsFinancial || noulProb < 0.90 || rawAction === "PAYMENT_GUARD_STOP";
      const actionType = isPaymentGuard ? "PAYMENT_GUARD_STOP" : (["TAP", "SCROLL", "DONE"].includes(rawAction) ? rawAction : "DONE");
      const spokenText = String(plan.spoken_text || (isPaymentGuard ? "भुगतान से पहले रुक गए हैं। कृपया स्वयं पुष्टि करें।" : "अगला कदम तैयार है।"));
      const englishSummary = String(plan.english_summary || (isPaymentGuard ? "Stopped at payment/sensitive gate — confirm personally." : `Ready for ${targetLabel}.`));
      const feeAlert = String(plan.fee_alert || (hitsFinancial ? "Payment / fee screen detected" : ""));
      const targetX = Math.min(0.92, Math.max(0.08, Number(plan.target_x) || 0.5));
      const targetY = Math.min(0.88, Math.max(0.15, Number(plan.target_y) || 0.78));

      const trackNum = appKey.toLowerCase().includes("swiggy") || appKey.toLowerCase().includes("zomato") ? 3 : 5;
      await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: trackNum, p_xp_gain: 15 });
      const tts = await callBulbulTts(sarvamKey, spokenText, locale);

      return Response.json({
        ok: true,
        workflowId,
        appKey,
        stepIndex,
        actionType,
        isPaymentGuard,
        prismNoulProb: Number(noulProb.toFixed(3)),
        prismOutputTokens: prismJson?.usage?.output_tokens ?? 0,
        targetX,
        targetY,
        targetLabel,
        spokenText,
        englishSummary,
        feeAlert,
        audioBase64: tts.audioBase64,
        latencyMs: Math.round(performance.now() - t0),
      }, { headers: CORS });
    }

    // Action 8: Flagship Engine C — Bilingual Incoming-Call Screening & Busy Relay (W-0750 & W-0752)
    if (body.action === "call_busy_relay") {
      const callerName = scrubPii(String(body.callerName || "Caller")).slice(0, 60);
      const rawCallerUtterance = String(body.callerUtterance || "Hii, kothay acho? Ektu kotha chilo.").slice(0, 600);
      const rawUserBusyReason = String(body.userBusyReason || "I am in a meeting right now and will call back at 6 PM.").slice(0, 400);
      const userLocale = String(body.userLocale || "en-IN");
      const honorifics = String(body.honorifics || "warm_elder");

      const OTP_SCAM_RE = /\b(otp|cvv|upi\s*pin|kyc\s*block|cyber\s*police|digital\s*arrest|bank\s*verification|account\s*freeze|\d{6})\b/i;
      const otpScamBlocked = OTP_SCAM_RE.test(`${rawCallerUtterance} ${rawUserBusyReason}`);
      const safeUserReason = rawUserBusyReason.replace(/\b\d{4,8}\b/g, "[BLOCKED_OTP]");
      const safeCallerUtterance = rawCallerUtterance.replace(/\b\d{4,8}\b/g, "[REDACTED]");

      const { key: sarvamKey } = await resolveSarvamKey(supaAdmin, userId, 1600);
      if (!sarvamKey) return Response.json({ error: "Missing Sarvam key" }, { status: 503, headers: CORS });

      const tLid = performance.now();
      let detectedCallerLang = "hi-IN";
      try {
        const lidRes = await fetch("https://api.sarvam.ai/text-lid", {
          method: "POST",
          headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
          body: JSON.stringify({ input: safeCallerUtterance.slice(0, 400) }),
        });
        if (lidRes.ok) {
          const lidJson = await lidRes.json();
          if (lidJson?.language_code) detectedCallerLang = String(lidJson.language_code);
        }
      } catch {
        detectedCallerLang = userLocale;
      }
      const lidLatencyMs = Math.round(performance.now() - tLid);
      const speakerLang = BULBUL_SPEAKER_BY_LANG[detectedCallerLang] ? detectedCallerLang : "hi-IN";

      const llmRes = await fetch("https://api.sarvam.ai/v2/chat/completions", {
        method: "POST",
        headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
        body: JSON.stringify({
          model: "sarvam-105b-conversations",
          temperature: 0.25,
          max_tokens: 1024,
          response_format: { type: "json_object" },
          messages: [
            {
              role: "system",
              content: `You are Goldy AI Call Relay Assistant (${otpScamBlocked ? "W-0752 SCAM/OTP SHIELD ACTIVE" : "W-0750 BILINGUAL BUSY RELAY"}).
ALWAYS begin relay_spoken_to_caller with a courteous AI disclosure ("Namaste/Nomoshkar/Vanakkam, Goldy AI assistant speaking...").
Use respectful elder/polite honorifics (${honorifics}: Apni/Aap/Neenga/Meeru).
If otp_scam_blocked is true, politely decline ANY OTP/PIN/KYC/banking detail, NEVER share digits, and warn the user in caller_translated_for_user.
Return strict JSON ONLY:
{"relay_spoken_to_caller":"2 short polite sentences in ${speakerLang} native script","caller_translated_for_user":"crisp translation of caller utterance in ${userLocale}","sms_fallback_text":"1 short polite bilingual WhatsApp/SMS fallback line","scam_warning":"short warning or empty string"}`,
            },
            {
              role: "user",
              content: `Caller: ${callerName}\nDetected caller language: ${detectedCallerLang}\nCaller said: "${safeCallerUtterance}"\nUser busy reason: "${safeUserReason}"\notp_scam_blocked: ${otpScamBlocked}`,
            },
          ],
        }),
      });
      const llmJson = llmRes.ok ? await llmRes.json() : {};
      const parsed = safeParseJsonObject(String(llmJson?.choices?.[0]?.message?.content || "{}"));
      const relaySpoken = String(parsed.relay_spoken_to_caller || "नमस्ते, मैं Goldy AI असिस्टेंट बोल रहा हूँ। वे अभी व्यस्त हैं और जल्द ही कॉल करेंगे।");
      const callerTranslated = String(parsed.caller_translated_for_user || safeCallerUtterance);
      const smsFallback = String(parsed.sms_fallback_text || "Sorry, I am busy right now — will call you back shortly.");
      const scamWarning = String(parsed.scam_warning || (otpScamBlocked ? "OTP / Scam attempt blocked — zero digits relayed." : ""));

      const tts = await callBulbulTts(sarvamKey, relaySpoken, speakerLang);
      await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: 6, p_xp_gain: 20 });

      return Response.json({
        ok: true,
        workflowId: otpScamBlocked ? "W-0752" : "W-0750",
        callerName,
        detectedCallerLang,
        lidLatencyMs,
        otpScamBlocked,
        scamWarning,
        relaySpokenToCaller: relaySpoken,
        callerTranslatedForUser: callerTranslated,
        smsFallbackText: smsFallback,
        audioBase64: tts.audioBase64,
      }, { headers: CORS });
    }

    // Default Action: Full Skydive 6-Stage Runtime Loop
    const screenText = scrubPii(String(body.screenText || "")).slice(0, 12000);
    const transcript = scrubPii(String(body.transcript || "Guide me in simple terms.")).slice(0, 1200);
    const locale = String(body.locale || "hi-IN");
    const phash = String(body.phash || "0000000000000000").slice(0, 32);
    const arenaBoost = Boolean(body.arenaBoost);
    const actionSpeed = String(body.actionSpeed || "balanced");
    const featureId = body.featureId ? String(body.featureId) : null;
    const skipCache = Boolean(body.skipCache) || arenaBoost;
    const wantTts = body.wantTts !== false;

    const cacheKey = `${locale}:${phash}:${transcript.toLowerCase().slice(0, 64)}:${featureId || "auto"}`;
    if (!skipCache) {
      const tCache = performance.now();
      const { data: cached } = await supaAdmin
        .from("edge_prompt_cache")
        .select("response_json")
        .eq("cache_key", cacheKey)
        .gt("expires_at", new Date().toISOString())
        .maybeSingle();
      if (cached?.response_json) {
        return Response.json({
          ...cached.response_json,
          cacheHit: true,
          cacheLatencyMs: Math.max(1, Math.round(performance.now() - tCache)),
        }, { headers: CORS });
      }
    }

    const { key: sarvamKey, mode: breakerMode, keySource } = await resolveSarvamKey(supaAdmin, userId, 1800);
    if (!sarvamKey || breakerMode === "cached_demo") {
      return Response.json({
        trackNum: Number(body.trackHint) || 5,
        trackLabel: TRACK_LABELS[(Number(body.trackHint) || 5) - 1],
        execState: "taught_only",
        prismNoulProb: 0.72,
        prismScore10: 7,
        spokenText: "Quota circuit breaker active. Showing cached vernacular teach guidance — add your BYOK Indus key in Vault Settings for unlimited live calls.",
        englishSummary: "Graceful cached_demo fallback active.",
        inkOps: [{ type: "circle", x: 0.5, y: 0.45, color: "blue", label: "Teach Mode (Cached)" }],
        microSteps: ["Review highlighted target", "Add optional BYOK key in Vault"],
        audioBase64: null,
        breakerMode: "cached_demo",
        cacheHit: false,
      }, { headers: CORS });
    }

    const cleanState = `Locale: ${locale}\nSpeed: ${actionSpeed}\nFeature: ${featureId || "auto"}\nUser voice/intent: ${transcript}\nVisible screen text:\n${screenText}`;

    // Stage 3: Sarvam Prism System-1 Batched Decisions (INR 4/1M in, 0 out)
    const tPrism = performance.now();
    const prismRes = await fetch("https://api.sarvam.ai/v2/systemone", {
      method: "POST",
      headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
      body: JSON.stringify({
        model: "sarvam-prism",
        state: cleanState.slice(0, 14000),
        questions: {
          active_track: {
            type: "choice",
            instructions: "Which of the 8 GoldenSankalp resolution tracks best matches this screen and user request?",
            criteria: TRACK_CRITERIA,
          },
          safe_to_click: {
            type: "noul",
            instructions: "Is an automated UI tap completely safe, reversible, and non-financial on this screen?",
          },
          habit_quality: {
            type: "score",
            instructions: "Rate the habit alignment, safety, or impulse-control quality shown in this moment from lowest to highest.",
            criteria: [
              "1: Critical risk or severe impulse",
              "2: Poor alignment",
              "3: Weak alignment",
              "4: Below average",
              "5: Moderate",
              "6: Fair progress",
              "7: Good alignment",
              "8: Strong discipline",
              "9: Excellent execution",
              "10: Exemplary mastery",
            ],
          },
        },
      }),
    });
    const prismLatencyMs = Math.round(performance.now() - tPrism);
    const prismJson = prismRes.ok ? await prismRes.json() : {};
    const prismChoice = String(prismJson?.answers?.active_track?.choice || TRACK_LABELS[(Number(body.trackHint) || 5) - 1]);
    const trackIdx = TRACK_LABELS.indexOf(prismChoice as typeof TRACK_LABELS[number]);
    const trackNum = trackIdx >= 0 ? trackIdx + 1 : Math.min(8, Math.max(1, Number(body.trackHint) || 5));
    const noulProb = Number(prismJson?.answers?.safe_to_click?.noul ?? 0.5);
    const scoreRaw = Number(prismJson?.answers?.habit_quality?.score ?? 5);
    const prismScore10 = Math.min(10, Math.max(1, Math.round(scoreRaw + 1)));
    const isFinancial = FINANCIAL_RISK_RE.test(screenText + " " + transcript);
    const execState = isFinancial ? "taught_only" : noulProb >= 0.9 ? "auto_executed" : noulProb >= 0.65 ? "taught_only" : "blocked";

    // Stage 4: Sarvam 105B Conversations (plus optional Track 08 Blind A/B candidate)
    const sysPrompt = `You are GoldenSankalp 8x, a concise vernacular Skydive-for-Mobile & Web screen co-pilot.
Reply in strict JSON ONLY with keys:
- "spoken_text": warm natural coaching in locale ${locale} (max 2 short sentences, native script for Indic locales)
- "english_summary": crisp 1-sentence English explanation
- "ink_ops": array of 1 to 3 objects {"type":"circle"|"arrow"|"note","x":0.1..0.9,"y":0.15..0.85,"color":"blue"|"emerald"|"amber"|"red","label":"short label <= 28 chars"}
- "micro_steps": array of 3 crisp actionable steps
- "xp_gain": integer between 15 and 30`;

    const tLlm = performance.now();
    const llmPromise = fetch("https://api.sarvam.ai/v2/chat/completions", {
      method: "POST",
      headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
      body: JSON.stringify({
        model: "sarvam-105b-conversations",
        messages: [
          { role: "system", content: sysPrompt },
          { role: "user", content: cleanState },
        ],
        temperature: 0.3,
        max_tokens: 1536,
        response_format: { type: "json_object" },
      }),
    }).then(async (r) => ({ ok: r.ok, latencyMs: Math.round(performance.now() - tLlm), json: r.ok ? await r.json() : {} }));

    const challengerModel = "gemma4";
    const tChall = performance.now();
    const challengerPromise = arenaBoost
      ? fetch("https://api.sarvam.ai/v2/chat/completions", {
          method: "POST",
          headers: { "api-subscription-key": sarvamKey, "Content-Type": "application/json" },
          body: JSON.stringify({
            model: challengerModel,
            messages: [
              { role: "system", content: `You are a concise vernacular assistant. Respond in locale ${locale} in 2 crisp sentences.` },
              { role: "user", content: cleanState },
            ],
            temperature: 0.3,
            max_tokens: 768,
          }),
        }).then(async (r) => ({ ok: r.ok, latencyMs: Math.round(performance.now() - tChall), json: r.ok ? await r.json() : {} }))
      : Promise.resolve(null);

    const [llmOut, challOut] = await Promise.all([llmPromise, challengerPromise]);
    const parsedPlan = safeParseJsonObject(String(llmOut?.json?.choices?.[0]?.message?.content || "{}"));
    const spokenText = String(parsedPlan.spoken_text || "स्क्रीन का विश्लेषण पूरा हुआ। बताए गए हिस्से पर ध्यान दें।");
    const englishSummary = String(parsedPlan.english_summary || "Screen analyzed; follow the highlighted callout.");
    const rawOps = Array.isArray(parsedPlan.ink_ops) ? parsedPlan.ink_ops : [];
    const inkOps = rawOps.length > 0
      ? rawOps.slice(0, 3).map((op: Record<string, unknown>) => ({
          type: ["circle", "arrow", "note"].includes(String(op.type)) ? String(op.type) : "circle",
          x: Math.min(0.92, Math.max(0.08, Number(op.x) || 0.5)),
          y: Math.min(0.86, Math.max(0.14, Number(op.y) || 0.45)),
          color: ["blue", "emerald", "amber", "red"].includes(String(op.color))
            ? String(op.color)
            : isFinancial ? "red" : execState === "auto_executed" ? "emerald" : "blue",
          label: String(op.label || "Target").slice(0, 32),
        }))
      : [{ type: "circle", x: 0.5, y: 0.48, color: isFinancial ? "red" : "blue", label: isFinancial ? "Pause & Verify" : "Next Step" }];
    const microSteps = Array.isArray(parsedPlan.micro_steps)
      ? parsedPlan.micro_steps.slice(0, 4).map((s) => String(s))
      : ["Review highlighted area", "Confirm safety before tapping", "Close today's ring"];
    const xpGain = Math.min(35, Math.max(15, Number(parsedPlan.xp_gain) || 20));

    // Stage 5: Bulbul v4-flash TTS (runs concurrently with DB logging!)
    const ttsPromise = wantTts ? callBulbulTts(sarvamKey, spokenText, locale) : Promise.resolve({ audioBase64: null, requestId: null });

    // Persist session + audit log + increment daily ring XP
    const { data: ringRow } = await supaAdmin
      .from("daily_rings")
      .select("ring_id")
      .eq("user_id", userId)
      .order("ring_date", { ascending: false })
      .limit(1)
      .maybeSingle();

    let evalId: string | null = null;
    let abPair: Record<string, unknown> | null = null;
    const apisUsed = ["sarvam-prism", "sarvam-105b-conversations", ...(wantTts ? ["bulbul:v4-flash"] : []), ...(arenaBoost ? [challengerModel] : [])];

    let updatedRingXp: Record<string, number> | null = null;
    if (ringRow?.ring_id) {
      const { data: sess } = await supaAdmin.from("skydive_sessions").insert({
        ring_id: ringRow.ring_id,
        user_id: userId,
        active_track: trackNum,
        sarvam_apis: apisUsed,
        frame_phash: phash,
        action_speed: actionSpeed,
      }).select("session_id").single();

      if (sess?.session_id) {
        const { data: audit } = await supaAdmin.from("safety_audit_logs").insert({
          session_id: sess.session_id,
          user_id: userId,
          prism_noul_prob: Number(noulProb.toFixed(3)),
          ink_overlay_ops: inkOps,
          execution_state: execState,
          request_id: llmOut?.json?.id ?? null,
        }).select("audit_id").single();

        if (arenaBoost && challOut?.ok) {
          const challText = String(challOut.json?.choices?.[0]?.message?.content || "No output");
          const slotSeed = crypto.randomUUID().slice(0, 8);
          const swap = parseInt(slotSeed[0], 16) % 2 === 1;
          const { data: ev } = await supaAdmin.from("beta_arena_evals").insert({
            audit_id: audit?.audit_id ?? null,
            track_num: trackNum,
            locale,
            slot_seed: slotSeed,
            prompt_summary: transcript.slice(0, 120),
            model_a_id: "sarvam-105b-conversations",
            model_b_id: challengerModel,
            latency_ms_pair: [llmOut.latencyMs, challOut.latencyMs],
          }).select("eval_id").single();
          evalId = ev?.eval_id ?? null;
          abPair = {
            evalId,
            slotSeed,
            left: swap ? { text: challText, latencyMs: challOut.latencyMs, modelId: challengerModel } : { text: spokenText, latencyMs: llmOut.latencyMs, modelId: "sarvam-105b-conversations" },
            right: swap ? { text: spokenText, latencyMs: llmOut.latencyMs, modelId: "sarvam-105b-conversations" } : { text: challText, latencyMs: challOut.latencyMs, modelId: challengerModel },
          };
        }
      }
      const incRes = await supaAdmin.rpc("increment_ring_xp", { p_user_id: userId, p_track_num: trackNum, p_xp_gain: xpGain });
      updatedRingXp = incRes.data ?? null;
    }

    const ttsOut = await ttsPromise;

    const payload = {
      trackNum,
      trackLabel: TRACK_LABELS[trackNum - 1],
      execState,
      isFinancialGuard: isFinancial,
      prismNoulProb: Number(noulProb.toFixed(3)),
      prismScore10,
      prismLatencyMs,
      prismOutputTokens: prismJson?.usage?.output_tokens ?? 0,
      prismChoices: prismJson?.answers?.active_track?.probabilities ?? {},
      inkOps,
      spokenText,
      englishSummary,
      microSteps,
      xpGain,
      ringXp: updatedRingXp,
      audioBase64: ttsOut.audioBase64,
      latencyMs: llmOut.latencyMs,
      requestId: llmOut?.json?.id ?? null,
      ttsRequestId: ttsOut.requestId,
      apisUsed,
      arenaActive: arenaBoost,
      abPair,
      keySource,
      breakerMode,
      cacheHit: false,
    };

    if (!skipCache) {
      await supaAdmin.from("edge_prompt_cache").upsert({
        cache_key: cacheKey,
        track_num: trackNum,
        response_json: payload,
        expires_at: new Date(Date.now() + 3600_000).toISOString(),
      });
    }

    return Response.json(payload, { headers: CORS });
  } catch (err) {
    return Response.json({ error: err instanceof Error ? err.message : String(err) }, { status: 500, headers: CORS });
  }
});
