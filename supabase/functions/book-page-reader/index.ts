import "jsr:@supabase/functions-js@2/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const MAX_PHOTO = 1_500_000;
const JOBS = "https://api.sarvam.ai/doc-ai/v1/job";
const respond = (status: number, body: Record<string, unknown>) =>
  Response.json(body, { status, headers: { "Cache-Control": "private, no-store" } });

async function bounded(source: Request | Response, maximum: number, signal: AbortSignal): Promise<Uint8Array<ArrayBuffer>> {
  signal.throwIfAborted();
  const reader = source.body?.getReader();
  if (!reader) throw new Error("Empty body");
  const abort = () => { reader.cancel().catch(() => {}); };
  signal.addEventListener("abort", abort, { once: true });
  const bytes = new Uint8Array(maximum);
  let count = 0;
  try {
    if (Number(source.headers.get("Content-Length")) > maximum) throw new Error("Too large");
    while (true) {
      const { value, done } = await reader.read();
      signal.throwIfAborted();
      if (done) return bytes.subarray(0, count);
      if (value.length > maximum - count) throw new Error("Too large");
      bytes.set(value, count);
      count += value.length;
    }
  } finally {
    signal.removeEventListener("abort", abort);
    await reader.cancel().catch(() => {});
  }
}

// The phone re-encodes the reviewed bitmap as one JPEG, without EXIF or GPS data.
function validPhoto(b: Uint8Array): boolean {
  if (b.length < 1024 || b[0] !== 255 || b[1] !== 216 || b.at(-2) !== 255 || b.at(-1) !== 217) return false;
  let dimensions = false;
  for (let i = 2; i + 9 < b.length;) {
    if (b[i] !== 255) return false;
    const marker = b[i + 1];
    const length = b[i + 2] * 256 + b[i + 3];
    if (length < 2 || i + 2 + length >= b.length || marker === 225) return false;
    if (marker === 192 || marker === 194) {
      const height = b[i + 5] * 256 + b[i + 6];
      const width = b[i + 7] * 256 + b[i + 8];
      if (length < 11 || Math.min(width, height) < 200 || Math.max(width, height) > 2048) return false;
      dimensions = true;
    }
    if (marker === 218) return dimensions;
    i += 2 + length;
  }
  return false;
}

function readBlocks(data: Record<string, unknown>): string {
  if (data.type !== "digitise" || !Array.isArray(data.documents) || data.documents.length !== 1) return "";
  const pages = data.documents[0]?.pages;
  if (!Array.isArray(pages) || pages.length !== 1) return "";
  const blocks = pages[0]?.blocks;
  if (!Array.isArray(blocks) || blocks.length > 512) return "";
  return blocks.filter((b) => typeof b?.text === "string")
    .sort((a, b) => Number(a.reading_order) - Number(b.reading_order))
    .map((b) => b.text.replace(/<[^<>]{1,300}>/g, " ").trim()).filter(Boolean).join("\n\n");
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return respond(405, { error: "method" });
  if (req.headers.get("X-Goldy-Consent") !== "reviewed-public-book-page-v1") return respond(400, { error: "review" });
  if (req.headers.get("Content-Type") !== "image/jpeg") return respond(415, { error: "jpeg" });
  const bearer = req.headers.get("Authorization")?.match(/^Bearer (\S+)$/i)?.[1];
  if (!bearer) return respond(401, { error: "sign_in" });
  const signal = AbortSignal.any([req.signal, AbortSignal.timeout(40_000)]);
  try {
    const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { fetch: (input, init) => fetch(input, { ...init, signal, redirect: "error" }) },
    });
    const { data: { user }, error } = await admin.auth.getUser(bearer);
    if (error || !user?.id || user.is_anonymous) return respond(401, { error: "sign_in" });
    const photo = await bounded(req, MAX_PHOTO, signal).catch(() => null);
    signal.throwIfAborted();
    if (!photo || !validPhoto(photo)) return respond(400, { error: "photo" });
    const quota = await admin.rpc("consume_quota_and_get_key", { p_user_id: user.id, p_est_tokens: 1200 });
    const row = Array.isArray(quota.data) ? quota.data[0] : quota.data;
    if (quota.error || !row) return respond(503, { error: "unavailable" });
    const key = row.decrypted_key || Deno.env.get("SARVAM_MASTER_API_KEY");
    if (!key) return respond(503, { error: "unavailable" });

    // https://docs.sarvam.ai/api-reference/doc-ai/job/parse
    const run = async (path: string, max: number, form?: FormData) => {
      const response = await fetch(JOBS + path, {
        method: form ? "POST" : "GET", body: form, signal, redirect: "error",
        headers: { "api-subscription-key": key },
      });
      if (!response.ok) throw new Error("Unavailable");
      const json = JSON.parse(new TextDecoder().decode(await bounded(response, max, signal)));
      return { json, retry: Number(response.headers.get("Retry-After")) || 2 };
    };
    const form = new FormData();
    form.append("file", new Blob([photo], { type: "image/jpeg" }), "page.jpg");
    form.append("language", req.headers.get("X-Page-Language") === "en-IN" ? "en-IN" : "indic");
    form.append("output_format", "json");
    const { json } = await run("/parse", 8_192, form);
    const id = json.job_id;
    if (typeof id !== "string" || !/^[A-Za-z0-9_-]{8,100}$/.test(id)) throw new Error("Invalid job");
    // Only poll the current submission. Never accept client-supplied job IDs or result URLs.
    for (let i = 0; i < 18; i++) {
      const { json: status, retry } = await run("/" + id + "/status", 32_768);
      if (status.job_id !== id) throw new Error("Unexpected job");
      if (status.status === "completed" || status.status === "partially_completed") {
        const { json: result } = await run("/" + id + "/results", 512_000);
        if (result.job_id !== id || !["completed", "partially_completed"].includes(result.status)) {
          throw new Error("Incomplete");
        }
        const text = readBlocks(result);
        if (!text) return respond(422, { error: "unreadable" });
        if (/\b(?:aadhaar|aadhar|passport|national id|pan card|bank account|credit card|debit card|otp|cvv|upi|ifsc)\b|(?:\p{Nd}[\s-]*){12,}/iu.test(text)) {
          return respond(422, { error: "private" });
        }
        return respond(200, {
          text: text.slice(0, 12_000),
          partial: result.status !== "completed" || text.length > 12_000,
        });
      }
      if (!["pending", "running"].includes(status.status)) return respond(422, { error: "unreadable" });
      if (retry > 10) break;
      await new Promise<void>((resolve) => {
        const timer = setTimeout(() => {
          signal.removeEventListener("abort", abort);
          resolve();
        }, Math.max(1, retry) * 1000);
        const abort = () => { clearTimeout(timer); resolve(); };
        signal.addEventListener("abort", abort, { once: true });
      });
      signal.throwIfAborted();
    }
    return respond(504, { error: "timeout" });
  } catch {
    return respond(signal.aborted ? 504 : 503, { error: signal.aborted ? "timeout" : "unavailable" });
  }
});
