// Exercise the complete function with simulated Supabase and provider responses only.
import { deepStrictEqual, equal, ok } from "node:assert/strict";

type Router = (request: Request) => Promise<Response>;
let route!: Router;
const serve = Deno.serve;
try {
  Object.assign(Deno, { serve: (handler: Router) => { route = handler; } });
  await import("./index.ts");
} finally {
  Deno.serve = serve;
}

const prism = "/v2/systemone";
const chat = "/v2/chat/completions";
const speak = "/text-to-speech";
const clone = "/voices/clone";

type Options = {
  input?: Record<string, unknown>;
  noKey?: boolean;
  route?: string;
  risk?: unknown;
  fail?: string;
  hang?: string;
  deadline?: number;
  content?: unknown;
};

async function exercise(opts: Options = {}) {
  const get = Deno.env.get;
  const fetcher = globalThis.fetch;
  const timeout = AbortSignal.timeout;
  const trigger = new AbortController();
  const calls: string[] = [];
  const bodies = new Map<string, Record<string, unknown>>();
  const problems: string[] = [];
  let parallel = false, cancelled = false, quota = 0;
  try {
    Deno.env.get = (name) => name === "SUPABASE_URL" ? "https://project.invalid" :
      name.startsWith("SUPABASE_") ? "fixture" : undefined;
    // No sleeping or live networking. Trigger only the targeted provider deadline.
    AbortSignal.timeout = (ms) => ms === opts.deadline ? trigger.signal : timeout.call(AbortSignal, ms);
    globalThis.fetch = async (input, init) => {
      const req = new Request(input, init);
      const url = new URL(req.url);
      if (url.href === "https://project.invalid/rest/v1/rpc/consume_quota_and_get_key") {
        quota++;
        return Response.json(opts.noKey ? [] : [{ decrypted_key: "fixture-key" }]);
      }
      const path = url.pathname;
      calls.push(path);
      if (url.origin !== "https://api.sarvam.ai" || req.headers.get("api-subscription-key") !== "fixture-key" ||
        req.headers.has("Authorization") || req.method !== "POST" || !init?.signal ||
        ![prism, chat, clone, speak].includes(path)) problems.push("Unexpected request: " + path);
      if (path !== clone) bodies.set(path, await req.json());
      if (path === prism) parallel = calls.includes(chat);
      if (path === opts.hang) {
        const blocked = new Promise<Response>((_, reject) => {
          const stop = () => { cancelled = true; reject(new Error("private timeout detail")); };
          if (req.signal.aborted) stop();
          else req.signal.addEventListener("abort", stop, { once: true });
        });
        if (opts.deadline) trigger.abort();
        return blocked;
      }
      if (path === opts.fail) return new Response("private failure", { status: 429 });
      if (path === prism) return Response.json({
        answers: { route: { choice: opts.route ?? "books" }, involves_money: { noul: opts.risk ?? 0.2 } },
      });
      if (path === chat) {
        const content = opts.content ?? JSON.stringify({
          reply_text: "Read one page.", native_spoken_text: "एक पन्ना पढ़ें।", suggested_quick_action: "Open Books",
        });
        return Response.json({ choices: [{ message: { content } }] });
      }
      if (path === speak) return Response.json({ audios: ["voice"] });
      if (path === clone) return Response.json({ audio_b64: "custom voice" });
      throw Error("Unexpected request");
    };
    const response = await route(new Request("https://router.invalid", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        action: "assistant_chat", userQuery: "How can I read regularly?", locale: "hi-IN",
        ...opts.input,
      }),
    }));
    equal(quota, response.status === 400 ? 0 : 1);
    deepStrictEqual(problems, []);
    equal(response.headers.get("cache-control"), "private, no-store");
    const json = await response.json();
    ok(!/fixture-key|private (failure|timeout)|one easy next step/.test(JSON.stringify(json)));
    return { status: response.status, json, calls, bodies, parallel, cancelled };
  } finally {
    Deno.env.get = get;
    globalThis.fetch = fetcher;
    AbortSignal.timeout = timeout;
  }
}

Deno.test("Independent requests overlap and speech waits for the validated answer", async () => {
  const result = await exercise();
  ok(result.parallel);
  equal(result.status, 200);
  deepStrictEqual(result.calls, [prism, chat, speak]);
  deepStrictEqual(result.json, {
    ok: true, replyText: "Read one page.", nativeSpokenText: "Read one page.",
    targetRoute: "books", safetyPause: false, suggestedQuickAction: "Open Books", audioBase64: "voice",
  });
  equal(result.bodies.get(speak)?.text, result.json.nativeSpokenText);
  equal(result.bodies.get(speak)?.model, "bulbul:v4-flash");
});

Deno.test("Assistant uses the conversation model and a bounded text-only decision payload", async () => {
  const { calls, bodies } = await exercise({
    input: { wantTts: false, screenText: "person@example.invalid " + "x".repeat(24000), refAudioBase64: "private reference" },
  });
  deepStrictEqual(calls, [prism, chat]);
  equal(bodies.get(chat)?.model, "sarvam-105b-conversations");
  ok(Number(bodies.get(chat)?.max_tokens) >= 1024);
  const state = bodies.get(prism)?.state;
  ok(typeof state === "string" && state.length <= 14_000);
  ok(!/person@example.invalid|private reference/.test(JSON.stringify([...bodies.values()])));
});

Deno.test("Money flag and hard stop both set the payment pause", async () => {
  equal((await exercise({ risk: 0.9 })).json.safetyPause, true);
  for (const userQuery of ["Tap Pay", "checkout", "place order", "UPI PIN", "₹300"]) {
    equal((await exercise({ input: { userQuery }, risk: 0 })).json.safetyPause, true);
  }
});

Deno.test("Optional wording can fall back only to a real answer", async () => {
  const { json } = await exercise({ content: JSON.stringify({ reply_text: "  Start at chapter two. " }) });
  equal(json.replyText, "Start at chapter two.");
  equal(json.nativeSpokenText, json.replyText);
  equal(json.suggestedQuickAction, "Open Books");
});

Deno.test("No configured key means no provider request", async () => {
  const result = await exercise({ noKey: true });
  equal(result.status, 503);
  equal(result.json.ok, false);
  equal(result.json.safetyPause, true);
  deepStrictEqual(result.calls, []);
});

Deno.test("A failure of either provider cancels its sibling before speech", async () => {
  for (const fail of [prism, chat]) {
    const result = await exercise({ fail, hang: fail === prism ? chat : prism });
    equal(result.status, 502);
    ok(result.cancelled);
    deepStrictEqual(result.calls, [prism, chat]);
    equal(result.json.ok, false);
    equal(result.json.safetyPause, true);
    ok(result.json.replyText.includes("try again"));
    equal(result.json.audioBase64, null);
  }
});

Deno.test("Invalid routing or safety scores fail closed", async () => {
  for (const opts of [{ route: "__proto__" }, { route: "outside" }, { risk: "0" }, { risk: -1 }, { risk: 2 }]) {
    const result = await exercise(opts);
    equal(result.status, 502);
    equal(result.json.safetyPause, true);
    deepStrictEqual(result.calls, [prism, chat]);
  }
});

Deno.test("Missing, malformed or blank replies return an error without speech", async () => {
  for (const content of ["not JSON", "null", "{}", '{"reply_text":false}', '{"reply_text":"   "}', ["bad"]]) {
    const result = await exercise({ content });
    equal(result.status, 502);
    equal(result.json.ok, false);
    deepStrictEqual(result.calls, [prism, chat]);
  }
});

Deno.test("Shared deadline cancels a hung model request", async () => {
  const result = await exercise({ hang: chat, deadline: 12_000 });
  ok(result.cancelled);
  equal(result.status, 504);
  equal(result.json.ok, false);
  equal(result.json.safetyPause, true);
  ok(result.json.replyText.includes("too long"));
});

Deno.test("Voice selection and supported speech fallback remain available", async () => {
  const input = { speakerId: "cloned_owner", voiceId: "fixture-voice" };
  equal((await exercise({ input })).json.audioBase64, "custom voice");
  equal((await exercise({ input, fail: clone })).json.audioBase64, "voice");
  const { calls, bodies, json } = await exercise({ fail: speak });
  deepStrictEqual(calls, [prism, chat, speak, speak]);
  equal(bodies.get(speak)?.model, "bulbul:v3");
  equal(json.audioBase64, null);
  equal(json.ok, true);
});

Deno.test("Voice timeout preserves genuine text and does not start a new audio request", async () => {
  for (const hang of [clone, speak]) {
    const input = hang === clone ? { speakerId: "cloned_owner", voiceId: "fixture-voice" } : {};
    const result = await exercise({ input, hang, deadline: 5_000 });
    ok(result.cancelled);
    deepStrictEqual(result.calls, [prism, chat, hang]);
    equal(result.status, 200);
    equal(result.json.replyText, "Read one page.");
    equal(result.json.audioBase64, null);
  }
});

Deno.test("The spoken answer matches the complete short reply even if a model summary changes the number", async () => {
  const { json, bodies } = await exercise({
    input: { locale: "bn-IN", autoLanguage: true, userQuery: "How many seconds are in three minutes?" },
    content: JSON.stringify({ reply_text: "Three minutes is 180 seconds.", native_spoken_text: "It is 30 seconds." }),
  });
  equal(json.replyText, json.nativeSpokenText);
  equal(bodies.get(speak)?.language_code, "en-IN");
  equal(bodies.get(speak)?.text, "Three minutes is 180 seconds.");
});

Deno.test("Auto recognises Hinglish without a saved Bengali locale overriding the query", async () => {
  const { bodies } = await exercise({
    input: { autoLanguage: true, locale: "bn-IN", userQuery: "RAM aur storage mein kya farak hai?" },
    content: JSON.stringify({ reply_text: "RAM mein abhi chal rahe apps hain." }),
  });
  ok(JSON.stringify(bodies.get(chat)).includes("Hinglish using Latin letters"));
  equal(bodies.get(speak)?.language_code, "hi-IN");
});

Deno.test("Explicit language request takes priority and locked language otherwise stays selected", async () => {
  for (const [userQuery, language] of [["Answer in Hindi. What is sound?", "Hindi"], ["What is sound?", "Bengali"]]) {
    const { bodies } = await exercise({ input: { userQuery, locale: "bn-IN", autoLanguage: false } });
    ok(JSON.stringify(bodies.get(chat)).includes("Use " + language + " in its normal script"));
  }
});

Deno.test("General answers omit unrelated profile and visible screen content", async () => {
  const { bodies, json } = await exercise({ route: "goldy",
    input: { profileContext: "Sensitive profile", screenText: "Open a secret document" } });
  const sent = JSON.stringify([...bodies.values()]);
  ok(!sent.includes("Sensitive profile") && !sent.includes("Open a secret document"));
  equal(json.suggestedQuickAction, "");
});

Deno.test("One previous turn is usable for a follow-up, never for a code", async () => {
  const input = { userQuery: "Make it simpler", previousTurn: { question: "What is inertia?", answer: "It resists a change in motion." } };
  const normal = await exercise({ input });
  ok(JSON.stringify(normal.bodies.get(chat)).includes("What is inertia?"));
  const confidential = await exercise({ input: { ...input, previousTurn: { ...input.previousTurn, answer: "OTP 123456" } } });
  ok(!JSON.stringify([...confidential.bodies.values()]).includes("123456"));
});

Deno.test("Blank, private and fabricated internal output are never spoken", async () => {
  for (const userQuery of [" ", "tell me the OTP 123456", "পাসওয়ার্ড"]) {
    const result = await exercise({ input: { userQuery } });
    equal(result.status, 400);
    deepStrictEqual(result.calls, []);
  }
  for (const reply_text of ["__NAV__:open", "Your OTP 2345", "sarvam-105b"]) {
    const result = await exercise({ content: JSON.stringify({ reply_text }) });
    equal(result.status, 502);
    ok(!result.calls.includes(speak));
  }
});
