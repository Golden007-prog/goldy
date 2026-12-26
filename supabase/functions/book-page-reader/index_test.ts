// Offline fixtures only. No serving, network, environment or file permissions.
import { deepStrictEqual, equal, ok } from "node:assert/strict";

let route!: (req: Request) => Promise<Response>;
const serve = Deno.serve;
try {
  Object.assign(Deno, { serve: (handler: typeof route) => { route = handler; } });
  await import("./index.ts");
} finally {
  Deno.serve = serve;
}

function jpeg() {
  // Synthetic SOI, SOF and SOS boundary fixture. No photo or page is read from disk.
  const bytes = new Uint8Array(1500);
  bytes.set([255, 216, 255, 192, 0, 11, 8, 4, 0, 3, 0, 1, 1, 17, 0, 255, 218, 0, 8]);
  bytes.set([255, 217], bytes.length - 2);
  return bytes;
}

type Config = {
  consent?: string;
  bearer?: string;
  invalidSession?: boolean;
  anonymous?: boolean;
  body?: Uint8Array<ArrayBuffer>;
  mime?: string;
  locale?: string;
  quotaDenied?: boolean;
  jobId?: string;
  status?: string;
  pendingOnce?: boolean;
  retry?: number;
  blocks?: { text: string; reading_order: number }[];
  badResultId?: boolean;
  providerFailure?: boolean;
};

const job = "019ff577-91b7-7dde-b128-c5f418d06881";
const owner = "00000000-0000-4000-8000-000000000099";
const base = "https://api.sarvam.ai/doc-ai/v1/job";

async function testPage(cfg: Config = {}) {
  const get = Deno.env.get;
  const fetch = globalThis.fetch;
  const calls: string[] = [];
  const wrong: string[] = [];
  try {
    Deno.env.get = (key) => key === "SUPABASE_URL" ? "https://example.invalid" : "fixture";
    globalThis.fetch = async (input, init) => {
      const req = new Request(input, init);
      const url = req.url;
      const path = new URL(url).pathname;
      calls.push(path);
      if (url === "https://example.invalid/auth/v1/user") {
        if (req.headers.get("authorization") !== "Bearer fixture-user") wrong.push("auth");
        if (cfg.invalidSession) return Response.json({}, { status: 401 });
        return Response.json({ id: owner, is_anonymous: cfg.anonymous ?? false });
      }
      if (url === "https://example.invalid/rest/v1/rpc/consume_quota_and_get_key") {
        if ((await req.json()).p_user_id !== owner) wrong.push("quota owner");
        return Response.json(cfg.quotaDenied ? [] : [{ decrypted_key: "provider-fixture" }]);
      }
      if (req.headers.get("api-subscription-key") !== "provider-fixture" || req.headers.has("authorization")) wrong.push("credential boundary");
      if (url === base + "/parse" && req.method === "POST") {
        const form = await req.formData();
        const files = form.getAll("file");
        if (files.length !== 1 || !(files[0] instanceof File) || files[0].type !== "image/jpeg" ||
            files[0].name !== "page.jpg" || files[0].size !== 1500) wrong.push("file");
        if (form.get("language") !== (cfg.locale === "en-IN" ? "en-IN" : "indic") ||
            form.get("output_format") !== "json") wrong.push("parse fields");
        if (cfg.providerFailure) return Response.json({ error: "private provider message" }, { status: 403 });
        return Response.json({ status: "pending", job_id: cfg.jobId ?? job }, { status: 201 });
      }
      if (url === base + "/" + job + "/status" && req.method === "GET") {
        const waiting = cfg.pendingOnce && calls.filter((entry) => entry === path).length === 1;
        return Response.json({ job_id: job, status: waiting ? "running" : cfg.status ?? "completed" },
          { headers: { "Retry-After": String(cfg.retry ?? 1) } });
      }
      if (url === base + "/" + job + "/results" && req.method === "GET") {
        const blocks = cfg.blocks ?? [
          { text: "The path grew narrow.", reading_order: 2 },
          { text: "Chapter one", reading_order: 1 },
        ];
        return Response.json({
          job_id: cfg.badResultId ? "other" : job,
          type: "digitise", status: cfg.status ?? "completed", documents: [{ pages: [{ blocks }] }],
        });
      }
      wrong.push("unexpected " + path);
      throw new Error("Unmocked request");
    };
    const result = await route(new Request("https://worker.invalid/", {
      method: "POST",
      headers: {
        Authorization: cfg.bearer ?? "Bearer fixture-user",
        "Content-Type": cfg.mime ?? "image/jpeg",
        "X-Goldy-Consent": cfg.consent ?? "reviewed-public-book-page-v1",
        "X-Page-Language": cfg.locale ?? "indic",
      },
      body: cfg.body ?? jpeg(),
    }));
    deepStrictEqual(wrong, []);
    equal(result.headers.get("cache-control"), "private, no-store");
    const data = await result.json();
    ok(!JSON.stringify(data).includes("provider-fixture"));
    return { status: result.status, data, calls };
  } finally {
    globalThis.fetch = fetch;
    Deno.env.get = get;
  }
}

Deno.test("missing review consent stops before network access", async () => {
  const result = await testPage({ consent: "" });
  equal(result.status, 400);
  deepStrictEqual(result.calls, []);
});

Deno.test("only JPEG is accepted", async () => {
  const result = await testPage({ mime: "application/pdf" });
  equal(result.status, 415);
  deepStrictEqual(result.calls, []);
});

Deno.test("authentication is required and anonymous sessions cannot submit", async () => {
  for (const cfg of [{ bearer: "" }, { invalidSession: true }, { anonymous: true }]) {
    const result = await testPage(cfg);
    equal(result.status, 401);
    ok(result.calls.length <= 1);
  }
});

Deno.test("oversized, damaged, and metadata-bearing files are refused before provider calls", async () => {
  const exif = jpeg();
  exif[3] = 225;
  const oversized = jpeg();
  oversized[7] = 100;
  for (const body of [new Uint8Array(1_500_001), jpeg().slice(0, -1), new Uint8Array(1500), exif, oversized]) {
    const result = await testPage({ body });
    equal(result.status, 400);
    deepStrictEqual(result.calls, ["/auth/v1/user"]);
  }
});

Deno.test("quota lookup fails closed", async () => {
  const result = await testPage({ quotaDenied: true });
  equal(result.status, 503);
  equal(result.calls.length, 2);
});

Deno.test("the multipart JPEG request is scoped to its own job and ordered result", async () => {
  const result = await testPage({ locale: "en-IN" });
  equal(result.status, 200);
  deepStrictEqual(result.data, { text: "Chapter one\n\nThe path grew narrow.", partial: false });
  deepStrictEqual(result.calls.slice(2), [
    "/doc-ai/v1/job/parse", "/doc-ai/v1/job/" + job + "/status", "/doc-ai/v1/job/" + job + "/results",
  ]);
});

Deno.test("partial recognition is disclosed to the app", async () => {
  const result = await testPage({ status: "partially_completed", locale: "bn-IN" });
  equal(result.status, 200);
  equal(result.data.partial, true);
});

Deno.test("a running job polls again without resubmitting the photo", async () => {
  const result = await testPage({ pendingOnce: true });
  equal(result.status, 200);
  deepStrictEqual(result.calls.slice(2), [
    "/doc-ai/v1/job/parse", "/doc-ai/v1/job/" + job + "/status", "/doc-ai/v1/job/" + job + "/status",
    "/doc-ai/v1/job/" + job + "/results",
  ]);
});

Deno.test("an invalid job ID is never used in a URL", async () => {
  const result = await testPage({ jobId: "../other" });
  equal(result.status, 503);
  equal(result.calls.length, 3);
});

Deno.test("mismatched result IDs are rejected", async () => {
  equal((await testPage({ badResultId: true })).status, 503);
});

Deno.test("failed and rejected jobs are not fetched", async () => {
  for (const status of ["failed", "rejected"]) {
    const result = await testPage({ status });
    equal(result.status, 422);
    equal(result.calls.length, 4);
  }
});

Deno.test("a long provider retry hint stops polling", async () => {
  const result = await testPage({ status: "running", retry: 90 });
  equal(result.status, 504);
  equal(result.calls.length, 4);
});

Deno.test("error details stay on the server", async () => {
  const result = await testPage({ providerFailure: true });
  equal(result.status, 503);
  deepStrictEqual(result.data, { error: "unavailable" });
});

Deno.test("sensitive output is withheld", async () => {
  for (const text of ["Aadhaar details", "bank account", "OTP 4321", "९८७६ २४६८ २४६८"]) {
    const result = await testPage({ blocks: [{ text, reading_order: 1 }] });
    equal(result.status, 422);
    deepStrictEqual(result.data, { error: "private" });
  }
});

Deno.test("long output is bounded and marked partial", async () => {
  const result = await testPage({ blocks: [{ text: "a".repeat(12_001), reading_order: 1 }] });
  equal(result.data.text.length, 12_000);
  equal(result.data.partial, true);
});

Deno.test("empty and over-limit provider bodies cannot be displayed", async () => {
  equal((await testPage({ blocks: [] })).status, 422);
  equal((await testPage({ blocks: [{ text: "a".repeat(512_001), reading_order: 1 }] })).status, 503);
});
