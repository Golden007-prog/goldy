// Run offline after caching dependencies with deno test --cached-only --no-lock voice_clone_test.ts.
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

const owner = "00000000-0000-4000-8000-000000000099";
const sample = btoa("sample".repeat(50));
const voice = btoa("preview".repeat(50));
type Fixture = {
  authorization?: string;
  anonymous?: boolean;
  authFailure?: boolean;
  sample?: string;
  createStatus?: number;
  createFailure?: boolean;
  previewFailure?: boolean;
  emptyPreview?: boolean;
};

async function enroll(fixture: Fixture = {}) {
  const get = Deno.env.get;
  const fetch = globalThis.fetch;
  const calls: string[] = [];
  const unexpected: string[] = [];
  try {
    Deno.env.get = (key) => key === "SUPABASE_URL" ? "https://project.invalid" : "fixture";
    globalThis.fetch = async (input, init) => {
      const req = new Request(input, init);
      const url = new URL(req.url);
      if (url.href === "https://project.invalid/auth/v1/user" && req.method === "GET") {
        calls.push("getUser");
        if (req.headers.get("authorization") !== "Bearer test-session") unexpected.push("auth token");
        if (fixture.authFailure) return Response.json({ message: "Invalid session" }, { status: 401 });
        return Response.json({ id: owner, is_anonymous: fixture.anonymous ?? false });
      }
      if (url.href === "https://project.invalid/rest/v1/rpc/consume_quota_and_get_key" && req.method === "POST") {
        calls.push("quota");
        if ((await req.json()).p_user_id !== owner) unexpected.push("incorrect account");
        return Response.json([{ decrypted_key: "fixture" }]);
      }
      if (url.href === "https://api.sarvam.ai/voices/create" && req.method === "POST") {
        calls.push("create");
        if (fixture.createFailure) throw new Error("private network detail");
        const status = fixture.createStatus ?? 200;
        return Response.json(
          status === 200
            ? { data: { voice_id: "svc-fixture" } }
            : { voice_id: "untrusted-error-id", reference_text: "private detail" },
          { status },
        );
      }
      if (url.href === "https://api.sarvam.ai/voices/clone" && req.method === "POST") {
        const data = await req.formData();
        if (data.get("voice_id") === "svc-fixture" && !data.has("ref_audio")) calls.push("saved preview");
        else if (data.has("ref_audio") && !data.has("voice_id")) calls.push("reference preview");
        else unexpected.push("invalid preview input");
        if (fixture.previewFailure) return Response.json({}, { status: 503 });
        return Response.json({ data: { audio_b64: fixture.emptyPreview ? "" : voice } });
      }
      // Includes any attempt to enumerate or delete voices, retry against another host, or substitute generic TTS.
      unexpected.push(req.method + " " + url.pathname);
      throw new Error("Unexpected provider request");
    };
    const response = await route(new Request("https://worker.invalid", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: fixture.authorization ?? "Bearer test-session",
      },
      body: JSON.stringify({
        action: "create_voice_clone", language: "bn-IN", audioBase64: fixture.sample ?? sample,
        userId: "ignored-body-id", voiceId: "ignored-body-voice",
      }),
    }));
    deepStrictEqual(unexpected, []);
    equal(response.headers.get("cache-control"), "no-store");
    const json = await response.json();
    ok(!JSON.stringify(json).includes("private"));
    return { status: response.status, json, calls };
  } finally {
    globalThis.fetch = fetch;
    Deno.env.get = get;
  }
}

Deno.test("missing credentials are rejected before quota or voice requests", async () => {
  const result = await enroll({ authorization: "" });
  equal(result.status, 401);
  deepStrictEqual(result.calls, []);
});

Deno.test("expired sessions do not start enrollment", async () => {
  const result = await enroll({ authFailure: true });
  equal(result.status, 401);
  deepStrictEqual(result.calls, ["getUser"]);
});

Deno.test("anonymous users cannot create persistent voices", async () => {
  const result = await enroll({ anonymous: true });
  equal(result.status, 401);
  deepStrictEqual(result.calls, ["getUser"]);
});

Deno.test("short and malformed samples never reach the provider", async () => {
  for (const invalid of ["bad", "!".repeat(300)]) {
    const result = await enroll({ sample: invalid });
    equal(result.status, 400);
    equal(result.json.ok, false);
    deepStrictEqual(result.calls, ["getUser", "quota"]);
  }
});

Deno.test("a 403 cannot list, delete, re-upload or claim a saved voice", async () => {
  const result = await enroll({ createStatus: 403 });
  deepStrictEqual(result.calls, ["getUser", "quota", "create"]);
  equal(result.json.createStatus, 403);
  equal(result.json.ok, false);
  equal(result.json.voiceId, "");
  equal(result.json.usedClonedVoice, false);
  ok(result.json.note.includes("built-in voice"));
});

Deno.test("a 401 cannot trigger any follow-up voice request", async () => {
  const result = await enroll({ createStatus: 401 });
  equal(result.json.ok, false);
  deepStrictEqual(result.calls, ["getUser", "quota", "create"]);
});

Deno.test("a connection failure never retries creation or exposes errors", async () => {
  const result = await enroll({ createFailure: true });
  equal(result.json.ok, false);
  equal(result.json.useRefAudioFallback, false);
  deepStrictEqual(result.calls, ["getUser", "quota", "create"]);
});

Deno.test("reference-only preview does not reuse a voice ID from a failed save", async () => {
  const result = await enroll({ createStatus: 422 });
  deepStrictEqual(result.calls, ["getUser", "quota", "create", "reference preview"]);
  equal(result.json.voiceId, "adhoc_ref_audio");
  equal(result.json.useRefAudioFallback, true);
  equal(result.json.previewAudioBase64, voice);
});

Deno.test("a failed reference preview never substitutes another voice", async () => {
  const result = await enroll({ createStatus: 422, previewFailure: true });
  equal(result.json.ok, false);
  equal(result.json.voiceId, "");
  equal(result.json.previewAudioBase64, null);
  equal(result.json.usedClonedVoice, false);
});

Deno.test("a saved voice stays saved when the preview is unavailable", async () => {
  const result = await enroll({ emptyPreview: true });
  equal(result.json.ok, true);
  equal(result.json.voiceId, "svc-fixture");
  equal(result.json.usedClonedVoice, false);
  equal(result.json.previewAudioBase64, null);
});

Deno.test("an authenticated owner can create and preview their own voice", async () => {
  const result = await enroll();
  deepStrictEqual(result.calls, ["getUser", "quota", "create", "saved preview"]);
  equal(result.status, 200);
  equal(result.json.ok, true);
  equal(result.json.useRefAudioFallback, false);
  equal(result.json.voiceId, "svc-fixture");
  equal(result.json.previewAudioBase64, voice);
  equal(result.json.usedClonedVoice, true);
});
