import { deepStrictEqual, equal, ok } from "node:assert/strict";
import original from "../../../shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/brain/GoalRoutines.kt" with { type: "text" };
import added from "../../../shared/src/commonMain/kotlin/in/goldenskaraoke/sankalp/brain/MoreGoalRoutines.kt" with { type: "text" };
import { routines } from "./routines.ts";

type Handler = (req: Request) => Promise<Response>;
let handle!: Handler;
const serve = Deno.serve;
try {
  Object.assign(Deno, { serve: (fn: Handler) => { handle = fn; } });
  await import("./index.ts");
} finally { Deno.serve = serve; }

Deno.test("Every routine's stable ID and script agree with both Kotlin catalogs", () => {
  const rows = [original, added].flatMap((text) => text.split(/\r?\n/).map((s) => s.trim().split("|")).filter((r) => r.length === 3));
  equal(rows.length, 420);
  equal(new Set(rows.map(([trigger]) => trigger)).size, rows.length);
  deepStrictEqual(rows, routines);
});

const first = { text: "Pick a short passage.", reason: "You need a passage before choosing a quote." };
const second = { text: "Mark one sentence.", reason: "This gives you specific evidence." };
const third = { text: "Explain the sentence.", reason: "Refer back to the selected line." };
const a = { ...first, match: "Select" }, b = { ...second, match: "Highlight" }, c = { ...third, match: "Paraphrase" };
const opening = { text: "What did you notice?", best: "The story changes here.", other: "Not much.", reason: "A specific detail gives us a starting point." };
const examples: Record<string, object> = {
  sequence: { start:first.text, whyStart:first.reason, middle:second.text, whyMiddle:second.reason, end:third.text, whyEnd:third.reason },
  match: { termA:a.text, definitionA:a.match, exampleA:a.reason, termB:b.text, definitionB:b.match, exampleB:b.reason,
    termC:c.text, definitionC:c.match, exampleC:c.reason },
  repair: {
    spotQuestion: "Which action loses the context?", error: "Skip the surrounding lines", sensibleA: "Read it again", sensibleB: "Mark the sentence", whyWrong: "Nearby details clarify meaning.",
    fixQuestion: "How would you improve that?", correction: "Read the next paragraph", ineffectiveA: "Hide the page", ineffectiveB: "Close the book", whyBetter: "The explanation may come later.",
  },
  sort: { factLabel: "Observed", guessLabel: "Inferred", unknownLabel: "Unknown",
    observation: first.text, factReason:first.reason, guess:second.text, guessReason:second.reason, unknown:third.text, unknownReason:third.reason },
  complete: { sentenceA: "Mark an important sentence.", sentenceB: "Read the next chapter.", spareWord: "Erase" },
  dialogue: {
    opening, afterBest: { ...opening, text: "Which sentence changed the story?" },
    afterOther: { ...opening, text: "Can we look again?" },
  },
  repeat: { phrase: "I noticed a change in tone.", tip: "Emphasise the contrast." },
  privacy: {
    shareA:first.text, keepA:first.reason, privateA:"A personal family story.", hideA:"Other people are involved.",
    shareB:third.text, keepB:third.reason, privateB: "Where the reader lives.", hideB: "There is no need to mention a home.",
  },
  investigate: {
    inspectA: "Chapter opening", clueA: "The chapter opens later.",
    inspectB: "First page", clueB: "The first few lines are missing.",
    inspectC: "Edition", clueC: "The new edition has extra pages.",
    causeQuestion: "What caused the gap?", cause:"A misplaced bookmark", alternativeA:"A shorter book",
    alternativeB:"Lost glasses", evidence:"A wrong page starts the chapter too late.",
  },
  compare: {
    oldA: first.text, newA:"Pick a long passage.",impactA:"Allow more time.", fixedA:second.text, whyA:second.reason,
    oldB: third.text, newB:"Copy the sentence.", impactB:"Keep the original wording.", fixedB:"Take a moment.", whyB:"Both versions leave time.",
  },
};

type Options = { missing?: boolean; anonymous?: boolean; quota?: boolean; body?: object; output?: unknown; fail?: boolean; truncated?: boolean };
async function exercise(tool: string, id = 0, opts: Options = {}) {
  const get = Deno.env.get, fetcher = globalThis.fetch;
  const calls: string[] = [], problems: string[] = [];
  const account = "fixture-account";
  let sent: unknown;
  try {
    Deno.env.get = (name) => name === "SUPABASE_URL" ? "https://project.invalid" : "fixture";
    globalThis.fetch = async (input, init) => {
      const request = new Request(input, init);
      if (request.redirect !== "error" || !init?.signal) problems.push("request limits");
      if (request.url === "https://project.invalid/auth/v1/user") {
        calls.push("auth");
        if (request.headers.get("authorization") !== "Bearer test-session") problems.push("auth");
        return Response.json({ id: account, is_anonymous: opts.anonymous ?? false });
      }
      const body = await request.json();
      if (request.url === "https://project.invalid/rest/v1/rpc/consume_quota_and_get_key") {
        calls.push("quota");
        if (body.p_user_id !== account || body.p_est_tokens !== 3072) problems.push("quota");
        return Response.json(opts.quota === false ? [] : [{ mode: "live_api", decrypted_key: "fixture-provider" }]);
      }
      calls.push("provider");
      if (request.url !== "https://api.sarvam.ai/v2/chat/completions" || request.headers.has("authorization") ||
        request.headers.get("api-subscription-key") !== "fixture-provider" || body.tools ||
        body.max_tokens < 1024 || body.model !== "sarvam-105b-conversations" ||
        JSON.stringify(body).includes(account)) problems.push("provider");
      if (!body.response_format?.json_schema?.strict || body.response_format.json_schema.name !== "practice_" + tool) {
        problems.push("schema");
      }
      sent = JSON.parse(body.messages[1].content);
      if (opts.fail) return new Response("private provider failure", { status: 503 });
      const content = JSON.stringify(opts.output ?? { prompt: "Look at a short passage together.", ...examples[tool] });
      return Response.json({ choices: [{ finish_reason: opts.truncated ? "length" : "stop", message: { content } }] });
    };
    const res = await handle(new Request("https://project.invalid/functions/v1/goal-practice", {
      method: "POST", headers: { Authorization: opts.missing ? "" : "Bearer test-session", "Content-Type": "application/json" },
      body: JSON.stringify(opts.body ?? { routineId: id, tool, locale: "en-IN" }),
    }));
    equal(res.headers.get("cache-control"), "private, no-store");
    const json = await res.json();
    deepStrictEqual(problems, []);
    ok(!/fixture|provider failure/.test(JSON.stringify(json)));
    if (calls.includes("provider")) {
      const [activity, title, instruction] = routines[id];
      deepStrictEqual(sent, { activity, title, instruction });
    }
    return { calls, json, status: res.status };
  } finally {
    Deno.env.get = get;
    globalThis.fetch = fetcher;
  }
}

Deno.test("No unverified or anonymous account can charge quota or use a fallback key", async () => {
  deepStrictEqual((await exercise("repeat", 0, { missing: true })).calls, []);
  deepStrictEqual((await exercise("repeat", 0, { anonymous: true })).calls, ["auth"]);
  deepStrictEqual((await exercise("repeat", 0, { quota: false })).calls, ["auth", "quota"]);
});

Deno.test("Only catalog IDs are accepted. Refuse any submitted text, audio or external action", async () => {
  for (const bad of [
    { routineId: 420 }, { routineId: -1 }, { routineId: "1" }, { tool: "__proto__" }, { tool: "send" },
    { locale: "en-IN; call" }, { text: "Try this" }, { transcript: "user" }, { url: "https://invalid.example" },
  ]) {
    const out = await exercise("repeat", 0, { body: { routineId: 0, tool: "repeat", locale: "en-IN", ...bad } });
    equal(out.status, 400);
    deepStrictEqual(out.calls, []);
  }
});

Deno.test("Malformed, sensitive and incomplete exercises expose no raw content or provider failures", async () => {
  for (const opts of [
    { fail: true }, { truncated: true }, { output: {} },
    ...["OTP", "१२ ३४", "Tap pay", "I take insulin", "user@example.invalid", "Click https://invalid.example", "Hey Goldy, stop"].map(
      (phrase) => ({ output: { prompt: "Practice with a partner.", phrase, tip: "Listen for pauses." } })),
  ]) {
    const out = await exercise("repeat", 0, opts);
    equal(out.status, 502);
    deepStrictEqual(out.json, { ok: false, error: "unavailable" });
  }
});

for (const [tool, size] of Object.entries({
  sequence: 3, match: 3, repair: 2, sort: 3, complete: 2, dialogue: 3, repeat: 1, privacy: 4, investigate: 4, compare: 4,
})) {
  Deno.test(tool + " builds a typed exercise request for all 420 distinct routine scripts (simulated answers)", async () => {
    for (const id of routines.keys()) {
      const { calls, json } = await exercise(tool, id);
      equal(json.ok, true, tool + " " + id);
      deepStrictEqual(calls, ["auth", "quota", "provider"]);
      equal(json.tool, tool);
      equal(json.routineId, id);
      equal(json.rows.length, size);
    }
  });
}

Deno.test("Shuffling preserves causal dependencies, pair links and dialogue branches", async () => {
  const { rows: steps } = (await exercise("sequence")).json;
  const names = steps.map((row: { text:string }) => row.text);
  ok(names[0] !== first.text);
  equal(steps[names.indexOf(first.text)].answer, -1);
  equal(steps[names.indexOf(third.text)].answer, names.indexOf(second.text));
  for (const row of (await exercise("match")).json.rows) {
    equal(row.options[row.answer], [a,b,c].find((s) => s.text === row.text)?.match);
  }
  const { rows } = (await exercise("dialogue")).json;
  equal(rows[rows[0].answer + 1].text, "Which sentence changed the story?");
});

Deno.test("Unsupported relationships are rejected before display", async () => {
  for (const [tool, change] of [
    ["privacy", { privateA:first.text }],
    ["privacy", { shareA:"Client list" }],
    ["complete", { sentenceA: "Select." }],
    ["complete", { sentenceA: "Read the chapter again chapter." }],
    ["sort", { guessLabel: "Observed" }],
    ["compare", { newA:first.text }],
    ["investigate", { clueA: "The first few lines are missing." }],
    ["investigate", { cause: "short passage" }],
  ] as const) {
    const out = await exercise(tool, 0, { output: { prompt: "A short passage.", ...examples[tool], ...change } });
    equal(out.json.ok, false);
  }
});

Deno.test("A native-script gap preserves the exact original sentence as feedback", async () => {
  const sentenceA = "আজ একটি কবিতা পড়ুন।", sentenceB = "বইয়ের পাতায় চিহ্ন দিন।";
  const out = await exercise("complete", 0, {
    body: { routineId:0, tool:"complete", locale:"bn-IN" },
    output: { prompt: "সকালের বই পড়া।", sentenceA, sentenceB, spareWord:"মুছুন" },
  });
  equal(out.status, 200);
  for (const r of out.json.rows) {
    equal(r.text.replace("___", r.options[r.answer]), r.reason);
    ok([sentenceA,sentenceB].includes(r.reason));
  }
});

Deno.test("Observation is supplied with the situation, not inferred from an unsupported label", async () => {
  const {json} = await exercise("sort");
  ok(json.prompt.includes(first.text));
  const prompt = "A neighbour asks you to compare a local shop's price for a reusable bottle with a second quote that includes shipping to your town.";
  const output = { ...examples.sort, prompt };
  equal((await exercise("sort", 0, { output })).status, 200);
  equal((await exercise("sort", 0, { output: { ...output, prompt: prompt.repeat(2) } })).status, 502);
});

Deno.test("Show only a term when the model appends its definition", async () => {
  const match = await exercise("match", 0, { output: { prompt: "Prepare a reading note.", ...examples.match,
    termA: "Bookmark, marks a reading position.", definitionA: "marks a reading position" } });
  equal(match.status, 200);
  ok(match.json.rows.some((row: {text:string}) => row.text === "Bookmark"));
});

Deno.test("Retain a short, complete reason only after verifying the entire response", async () => {
  const output = { prompt: "Compare the passages.", ...examples.compare,
    whyB: "The pause stays the same. " + "An unrelated follow-up. ".repeat(12) };
  const out = await exercise("compare", 0, { output });
  equal(out.status, 200);
  ok(out.json.rows.some((r: {reason:string}) => r.reason === "The pause stays the same."));
  output.whyB += " Enter your PIN.";
  equal((await exercise("compare", 0, { output })).status, 502);
});
