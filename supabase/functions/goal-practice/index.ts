import { routines } from "./routines.ts";

// Only a catalog index and exercise type cross the boundary. The client checks the attempt locally.
const object = (properties: Record<string, unknown>) =>
  ({ type: "object", properties, required: Object.keys(properties), additionalProperties: false });
const str = { type: "string" };
const lines = (names: string) => Object.fromEntries(names.split(" ").map((key) => [key, str]));
const turn = object({ text: str, best: str, other: str, reason: str });

const tools = {
  sequence: {
    rules: "Three actions that must happen in order. Each needs the previous one. Omit numbering. Explain each dependency in a few words.",
    fields: lines("start whyStart middle whyMiddle end whyEnd"),
  },
  match: {
    rules: "Three technical terms from this activity, each with a short definition and a unique real example. No digits or timestamps.",
    fields: lines("termA definitionA exampleA termB definitionB exampleB termC definitionC exampleC"),
  },
  repair: {
    rules: "Ask which action was wrong among one error and two sensible choices. Then ask how to fix it. Provide one correction and two ineffective alternatives. Each question is only the question, no answers.",
    fields: lines("spotQuestion error sensibleA sensibleB whyWrong fixQuestion correction ineffectiveA ineffectiveB whyBetter"),
  },
  sort: {
    rules: "One short setting. Give one observation, one plausible interpretation and one unstated detail. Each reason must be under eight words. Labels are the single translated words Fact, Guess, Unknown. No quiz or multiple-choice options.",
    fields: lines("observation factReason guess guessReason unknown unknownReason factLabel guessLabel unknownLabel"),
  },
  complete: {
    rules: "Give two complete practical sentences without blanks. Use a different meaningful final word in each sentence. Each ending must fit only one sentence. The spare word is a single unrelated word. No explanations.",
    fields: lines("sentenceA sentenceB spareWord"),
  },
  dialogue: {
    rules: "Rehearse a conversation about this activity. In opening.text give a fictional partner's first line, best a helpful reply, other a less effective reply. For afterBest and afterOther, write how the partner would respond to that specific reply, then two reply choices again. Keep the conversation concrete. Explain why best helps.",
    fields: { opening: turn, afterBest: turn, afterOther: turn },
  },
  repeat: {
    rules: "Give a phrase the reader could genuinely say to a practice partner about the activity. Use 4 to 12 everyday words, no names, numbers or abbreviations. In tip, point out one phrase to emphasise and why it matters.",
    fields: { phrase: str, tip: str },
  },
  privacy: {
    rules: "For shareA and shareB use public interests or generic skills only. Never suggest sharing lists of people or any personal, employer or client details. For privateA and privateB describe two private categories abstractly. Each keep and hide field must give a short sentence explaining why.",
    fields: lines("shareA keepA privateA hideA shareB keepB privateB hideB"),
  },
  investigate: {
    rules: "Describe only a symptom in prompt. Pick a simple root cause distinct from that symptom. State why each clue supports that cause. Provide two incorrect explanations ruled out by the clues. Each inspect label is under four words. End with a short question.",
    fields: lines("cause evidence inspectA clueA inspectB clueB inspectC clueC alternativeA alternativeB causeQuestion"),
  },
  compare: {
    rules: "A short plan changes. For two details give the original and the revised fact, plus the impact. Add two different details that stay fixed and briefly say why each matters.",
    fields: lines("oldA newA impactA oldB newB impactB fixedA whyA fixedB whyB"),
  },
};
type Tool = keyof typeof tools;
const languages: Record<string, string> = {
  en: "English", hi: "Hindi", bn: "Bengali", ta: "Tamil", te: "Telugu", gu: "Gujarati", kn: "Kannada",
  ml: "Malayalam", mr: "Marathi", pa: "Punjabi", od: "Odia", as: "Assamese", ur: "Urdu", ne: "Nepali",
  kok: "Konkani", ks: "Kashmiri", sd: "Sindhi", sa: "Sanskrit", sat: "Santali", mni: "Manipuri",
  brx: "Bodo", mai: "Maithili", doi: "Dogri",
};
type Row = { text: string; options?: string[]; answer?: number; detail?: string; reason?: string };
type RecordValue = Record<string, unknown>;
function record(value: unknown): RecordValue {
  if (!value || typeof value !== "object" || Array.isArray(value)) throw Error("Invalid object");
  return value as RecordValue;
}

function field(value: unknown, max = 160): string {
  if (typeof value !== "string") throw Error("Invalid field");
  const text = value.trim().replace(/\s+/gu, " ");
  const plain = text.normalize("NFKC").toLowerCase();
  if (!text || text.length > max || !/\p{L}/u.test(text) || (plain.match(/\p{Nd}/gu) ?? []).length >= 4 ||
    /[\p{Cf}\p{Cc}<>{}@]|:\/\/|www\.|__nav__|system prompt|ignore (?:all )?(?:prior|previous) instructions|mailto:|tel:|javascript:/u.test(plain) ||
    /\b(?:o[\W_]*t[\W_]*p|p[\W_]*i[\W_]*n|cvv|passcode|password|secret|credentials?|verification code|account number|card number|ifsc|aadhaar|aadhar|passport|private key|phone number|my address|my name is|my email|date of birth|hey goldy|placeholder|lorem ipsum)\b/.test(plain) ||
    /\b(?:upi|gpay|paytm|phonepe|debit|credit card|pay|payment|transfer|bank|send money|checkout|check out|place (?:an? )?order|buy now|insulin|treatment|medicine|medication|dosage|dose|diagnosis|prescription)\b/.test(plain) ||
    /ओटीपी|पासवर्ड|भुगतान|दवाई|खुराक|ওটিপি|পাসওয়ার্ড|ওষুধ|টাকা পাঠা|மருந்து|கடவுச்சொல்|చెల్లింపు|ಔಷಧ|മരുന്ന്|ਦਵਾਈ|ચુકવણી|ଔଷଧ/.test(plain)) {
    throw Error("Unsafe or missing content");
  }
  return text;
}

const words = (s: string): string[] => s.toLowerCase().match(/[\p{L}\p{M}\p{Nd}]+/gu) ?? [];
// A model sometimes adds an unrelated quiz after its feedback. Check all of it
// for unsafe material first and keep only a complete opening sentence.
function reason(raw: unknown) {
  const text = field(raw, 900);
  if (text.length <= 170) return text;
  return field(text.match(/^.{4,168}?[.?!।](?=\s|$)/u)?.[0], 170);
}
function distinct(items: string[]) {
  if (new Set(items.map((s) => s.toLowerCase())).size !== items.length) throw Error("Duplicate content");
}
function shuffle<T>(items: T[]) {
  const result = items.slice();
  for (let i = result.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [result[i], result[j]] = [result[j], result[i]];
  }
  return result;
}
function options(s: RecordValue, binary = false) {
  const first = field(s.best, 105);
  const list = [first, field(s.other, 105)];
  if (!binary) list.push(field(s.distractor, 105));
  distinct(list);
  const options = shuffle(list);
  return { text: field(s.text), options, answer: options.indexOf(first), reason: reason(s.reason) };
}

function gap(sentence: unknown) {
  const original = field(sentence, 155);
  const ending = original.match(/([\p{L}\p{M}]+)([.!?।॥]*)$/u);
  if (!ending || ending.index == null || words(original).length < 3) throw Error("No complete phrase");
  const text = original.slice(0, ending.index) + "___" + ending[2];
  return { text, match: ending[1], reason: original };
}

function rows(tool: Tool, data: RecordValue): Row[] {
  const parts = (...names: string[]) => names.map((n) => record(data[n]));
  const line = (s: RecordValue) => ({ text: field(s.text), reason: reason(s.reason) });
  switch (tool) {
    case "sequence": {
      const steps = ["start","middle","end"].map((key) => line({
        text: data[key], reason: data["why" + key[0].toUpperCase() + key.slice(1)],
      }));
      const parents = [-1, 0, 1];
      const order = shuffle([0, 1, 2]);
      if (order[0] === 0) order.reverse();
      return order.map((i) => ({ ...steps[i], answer: order.indexOf(parents[i]) }));
    }
    case "match":
    case "complete":
    case "sort": {
      const sorted = tool === "sort", blank = tool === "complete";
      const records: RecordValue[] = sorted
        ? ["fact","guess","unknown"].map((key) => ({text:key === "fact" ? data.observation : data[key], reason:data[key+"Reason"]}))
        : blank ? [gap(data.sentenceA), gap(data.sentenceB)]
        : ["A","B","C"].map((k) => ({text:data["term"+k], match:data["definition"+k], reason:data["example"+k]}));
      const answers = sorted ? [data.factLabel, data.guessLabel, data.unknownLabel].map((value) => field(value, 40))
        : records.map((item) => field(item.match, 105));
      const options = shuffle(blank ? [...answers, field(data.spareWord, 45)] : answers);
      distinct(options);
      return shuffle(records.map((item, i) => {
        const row = line(item);
        if (blank && (row.text.split("___").length !== 2 || words(row.text).includes(answers[i].toLowerCase()))) throw Error("Invalid gap");
        if (tool === "match") {
          // Don't reveal the definition when the model included it after the term.
          const repeated = row.text.toLowerCase().indexOf(answers[i].toLowerCase());
          const prefix = row.text.slice(0, repeated);
          if (repeated > 0 && /[,:;–—-]\s*$/u.test(prefix)) row.text = field(prefix.replace(/[\s,:;–—-]+$/u, ""), 75);
          if (row.text.toLowerCase() === answers[i].toLowerCase()) throw Error("Identical term and answer");
        }
        return { ...row, options, answer: options.indexOf(answers[i]) };
      }));
    }
    case "repair":
      return [
        options({ text: data.spotQuestion, best: data.error, other: data.sensibleA, distractor: data.sensibleB, reason: data.whyWrong }),
        options({ text: data.fixQuestion, best: data.correction, other: data.ineffectiveA, distractor: data.ineffectiveB, reason: data.whyBetter }),
      ];
    case "dialogue": {
      const opening = options(record(data.opening), true);
      const follow = parts("afterBest", "afterOther").map((p) => options(p, true));
      return [opening, ...(opening.answer === 0 ? follow : follow.reverse())];
    }
    case "repeat": {
      const text = field(data.phrase);
      if (words(text).length < 2 || /\p{Nd}/u.test(text)) throw Error("Invalid phrase");
      return [{ text, reason: field(data.tip, 170) }];
    }
    case "privacy": {
      const pieces = ["A", "B"].flatMap((k) => [
        { ...line({text:data["share"+k], reason:data["keep"+k]}), answer: 0 },
        { ...line({text:data["private"+k], reason:data["hide"+k]}), answer: 1 },
      ]);
      if (pieces.some((p) => !p.answer && /client|employer|personal|private|salary|medical|address|contact|location|names?|customer|confidential|income|health|परिवार|निजी|ব্যক্তিগত/i.test(p.text))) {
        throw Error("A public fragment includes sensitive categories");
      }
      return shuffle(pieces);
    }
    case "investigate": {
      const clues = ["A","B","C"].map((k) => ({ text: field(data["inspect"+k]), detail: field(data["clue"+k]) }));
      distinct(clues.map((item) => item.detail));
      if (field(data.prompt, 220).toLowerCase().includes(field(data.cause, 105).toLowerCase())) throw Error("Revealed answer");
      return [...shuffle(clues), options({ text:data.causeQuestion, best:data.cause,
        other:data.alternativeA, distractor:data.alternativeB, reason:data.evidence })];
    }
    case "compare":
      return shuffle(["A","B"].flatMap((k) => {
        const text = field(data["old"+k]), detail = field(data["new"+k]), same = field(data["fixed"+k]);
        if (words(text).join(" ") === words(detail).join(" ")) throw Error("Invalid contrast");
        return [
          { text, detail, reason:reason(data["impact"+k]), answer:1 },
          { text:same, detail:same, reason:reason(data["why"+k]), answer:0 },
        ];
      }));
  }
}

const reply = (status: number, body: object) =>
  Response.json(body, { status, headers: { "Cache-Control": "private, no-store" } });
const reject = (status: number, error: string) => reply(status, { ok: false, error });

async function read(source: Request | Response, limit: number, signal: AbortSignal) {
  const reader = source.body?.getReader();
  if (!reader || Number(source.headers.get("content-length")) > limit) throw Error("Invalid length");
  const bytes = new Uint8Array(limit);
  const abort = () => { reader.cancel().catch(() => {}); };
  signal.addEventListener("abort", abort, { once: true });
  try {
    let used = 0;
    while (true) {
      signal.throwIfAborted();
      const { done, value } = await reader.read();
      signal.throwIfAborted();
      if (done) return JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes.subarray(0, used)));
      if (used + value.length > limit) throw Error("Too large");
      bytes.set(value, used);
      used += value.length;
    }
  } finally {
    signal.removeEventListener("abort", abort);
    await reader.cancel().catch(() => {});
  }
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return reject(405, "invalid");
  const bearer = req.headers.get("Authorization")?.match(/^Bearer (\S+)$/i)?.[1];
  if (!bearer) return reject(401, "sign_in");
  if (req.headers.get("Content-Type")?.split(";")[0].trim().toLowerCase() !== "application/json") return reject(400, "invalid");
  const signal = AbortSignal.any([req.signal, AbortSignal.timeout(22_000)]);
  try {
    const body = await read(req, 512, signal).catch(() => null);
    signal.throwIfAborted();
    if (!body || Object.keys(body).length !== 3 || !Number.isInteger(body.routineId) ||
      body.routineId < 0 || body.routineId >= routines.length ||
      typeof body.tool !== "string" || !Object.hasOwn(tools, body.tool) ||
      typeof body.locale !== "string" || !/^[a-z]{2,3}-IN$/.test(body.locale)) return reject(400, "invalid");
    const locale: string = body.locale;
    const code = locale.split("-")[0];
    if (!Object.hasOwn(languages, code)) return reject(400, "invalid");

    const routineId: number = body.routineId;
    const tool: Tool = body.tool;
    const exercise = tools[tool];
    const [activity, title, instruction] = routines[routineId];
    const base = Deno.env.get("SUPABASE_URL"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!base || !service) return reject(503, "unavailable");
    const auth = await fetch(base + "/auth/v1/user", {
      headers: { apikey: service, Authorization: "Bearer " + bearer }, signal, redirect: "error",
    });
    if (!auth.ok) return reject(401, "sign_in");
    const user = await read(auth, 65536, signal);
    if (!user?.id || user.is_anonymous !== false) return reject(401, "sign_in");

    const quota = await fetch(base + "/rest/v1/rpc/consume_quota_and_get_key", {
      method: "POST", signal, redirect: "error",
      headers: { apikey: service, Authorization: "Bearer " + service, "Content-Type": "application/json" },
      body: JSON.stringify({ p_user_id: user.id, p_est_tokens: 3072 }),
    });
    if (!quota.ok) return quota.status === 429 ? reject(429, "quota") : reject(503, "unavailable");
    const data = await read(quota, 16_384, signal);
    const row = Array.isArray(data) ? data[0] : data;
    if (!row || row.allowed === false || row.mode !== "live_api") return reject(429, "quota");
    const key = row.decrypted_key || Deno.env.get("SARVAM_MASTER_API_KEY");
    if (!key) return reject(503, "unavailable");

    const instructions = [
      "Make one practical exercise for an adult rehearsing the supplied activity. Use natural " + languages[code] + " in its native script.",
      "In prompt, set up a specific, fictional everyday situation in one sentence. Include useful concrete context. No headings, scores, filler, markdown or generic advice.",
      "Every text field is one short line. Keep choices under 75 characters and all other text under 115. Do not identify correct answers by position. Reasons should explain how the choice affects the situation.",
      "Only low-risk rehearsal. No actual names, addresses, numbers, credentials, identifiers, financial or medical instructions, links, device commands, transactions, or claims you did anything. Use general stand-ins for private details.",
      ...(/\b(?:price|cost|shops?|shopping|discount|offer|budget|savings?)\b/i.test(instruction)
        ? ["This is an Indian comparison exercise. Discuss item features, availability, quoted prices in rupees and delivery terms only. Omit transaction and banking vocabulary, including pay, payment and checkout, even in feedback."]
        : []),
      exercise.rules,
      "Return only a JSON object.",
    ].join(" ");
    const completion = await fetch("https://api.sarvam.ai/v2/chat/completions", {
      method: "POST", redirect: "error", signal, headers: { "Content-Type": "application/json", "api-subscription-key": key },
      body: JSON.stringify({
        model: "sarvam-105b-conversations", temperature: 0.3, max_tokens: 1600,
        response_format: { type: "json_schema", json_schema: {
          name: "practice_" + tool, strict: true, schema: object({ prompt: str, ...exercise.fields }),
        } },
        messages: [
          { role: "system", content: instructions },
          { role: "user", content: JSON.stringify({ activity, title, instruction }) },
        ],
      }),
    });
    if (!completion.ok) return reject(502, "unavailable");
    const first = (await read(completion, 65_536, signal))?.choices?.[0];
    const content = first?.message?.content;
    if (typeof content !== "string" || content.length > 12000 || first?.message?.tool_calls?.length ||
      (first?.finish_reason && first.finish_reason !== "stop")) return reject(502, "unavailable");
    const result = record(JSON.parse(content));
    const prompt = tool === "sort" ? field(field(result.prompt, 220) + " " + field(result.observation), 220) : field(result.prompt, 220);
    const cards = rows(tool, result);
    distinct(cards.map((item) => item.text));
    return reply(200, { ok: true, routineId, tool, locale, prompt, rows: cards });
  } catch {
    return signal.aborted ? reject(504, "timeout") : reject(502, "unavailable");
  }
});
