// Run with deno test --cached-only --frozen --node-modules-dir=none google_session_test.ts after caching dependencies.
// No env, network or serving permissions are needed.
import { deepStrictEqual, equal, ok } from "node:assert/strict";
import { createHash } from "node:crypto";
import { exportJWK, generateKeyPair, SignJWT } from "npm:jose@6.2.17";

type Router = (request: Request) => Promise<Response>;

// Capture the actual Edge Function entry point without binding a port.
let route!: Router;
const serve = Deno.serve;
try {
  Object.assign(Deno, { serve: (handler: Router) => { route = handler; } });
  await import("./index.ts");
} finally {
  Deno.serve = serve;
}

const audience = "goldy-test.apps.googleusercontent.com";
const email = "owner@example.invalid";
const userId = "00000000-0000-4000-8000-000000000099";
const pair = await generateKeyPair("RS256");
const publicKey = { ...await exportJWK(pair.publicKey), kid: "fixture", alg: "RS256" };

async function token(overrides: Record<string, unknown> = {}, key = pair.privateKey) {
  const now = Math.floor(Date.now() / 1000);
  return await new SignJWT({
    sub: "test-account", aud: audience, iss: "https://accounts.google.com",
    email, email_verified: true, name: "Owner", iat: now, exp: now + 3600,
    ...overrides,
  }).setProtectedHeader({ alg: "RS256", kid: "fixture" }).sign(key);
}

type Fixture = {
  audience?: string;
  publishableKeys?: string;
  noAnon?: boolean;
  expectApiKey?: string;
  userId?: string;
  anonymous?: boolean;
  refreshToken?: string;
  authFailure?: boolean;
  profileFailure?: boolean;
  userEmail?: string;
  profile?: { user_id: string; full_name: string };
};

async function request(body: Record<string, unknown>, fixture: Fixture = {}) {
  const env = new Map([
    ["SUPABASE_URL", "https://project.invalid"],
    ["SUPABASE_ANON_KEY", "fixture"],
    ["GCP_WEB_CLIENT_ID", fixture.audience ?? audience],
  ]);
  if (fixture.noAnon) env.delete("SUPABASE_ANON_KEY");
  if (fixture.publishableKeys) env.set("SUPABASE_PUBLISHABLE_KEYS", fixture.publishableKeys);
  const get = Deno.env.get;
  const fetch = globalThis.fetch;
  let exchanges = 0;
  let lookups = 0;
  const unexpected: string[] = [];
  try {
    Deno.env.get = (key) => {
      if (key === "SUPABASE_SERVICE_ROLE_KEY") unexpected.push("service role");
      return env.get(key);
    };
    globalThis.fetch = async (input, init) => {
      const req = new Request(input, init);
      const url = new URL(req.url);
      if (url.href === "https://www.googleapis.com/oauth2/v3/certs" && req.method === "GET") {
        return Response.json({ keys: [publicKey] });
      }
      if (url.origin === "https://project.invalid" && req.headers.get("apikey") !== (fixture.expectApiKey ?? "fixture")) {
        unexpected.push("public key");
      }
      if (url.href === "https://project.invalid/auth/v1/token?grant_type=id_token" && req.method === "POST") {
        exchanges++;
        const sent = await req.json();
        if (sent.provider !== "google" || sent.id_token !== body.idToken || sent.nonce !== body.nonce) unexpected.push("exchange");
        if (fixture.authFailure) return Response.json({ message: "provider detail" }, { status: 400 });
        return Response.json({
          access_token: "fixture-access", refresh_token: fixture.refreshToken ?? "fixture-refresh",
          token_type: "bearer", expires_in: 3600,
          user: { id: fixture.userId ?? userId, email: fixture.userEmail ?? email, is_anonymous: fixture.anonymous ?? false },
        });
      }
      if (url.origin === "https://project.invalid" && url.pathname === "/rest/v1/user_onboarding_profiles") {
        lookups++;
        if (req.headers.get("authorization") !== "Bearer fixture-access" ||
            url.searchParams.get("user_id") !== "eq." + (fixture.userId ?? userId)) unexpected.push("profile scope");
        if (fixture.profileFailure) return Response.json({ message: "private row" }, { status: 403 });
        return Response.json(fixture.profile ? [fixture.profile] : []);
      }
      unexpected.push(url.pathname);
      throw new Error("Unmocked request");
    };
    const response = await route(new Request("https://router.invalid", {
      method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
    }));
    equal(response.headers.get("cache-control"), "no-store");
    deepStrictEqual(unexpected, []);
    return { status: response.status, json: await response.json(), exchanges, lookups };
  } finally {
    globalThis.fetch = fetch;
    Deno.env.get = get;
  }
}

const rejected = { ok: false, error: "Could not sign in. Please try again." };
const action = "google_auth_session";
const rawNonce = "0123456789abcdef".repeat(4);
const hashedNonce = createHash("sha256").update(rawNonce, "utf8").digest("hex");

// Supply a correct challenge when testing every other rejection condition.
async function bound(overrides: Record<string, unknown> = {}, key = pair.privateKey) {
  return { action, idToken: await token({ nonce: hashedNonce, ...overrides }, key), nonce: rawNonce };
}

async function refused(body: Record<string, unknown>, fixture: Fixture = {}, exchanges = 0, lookups = 0) {
  deepStrictEqual(await request(body, fixture), { status: 401, json: rejected, exchanges, lookups });
}

Deno.test("email-only registration cannot create a session", async () => {
  await refused({ action: "google_email_instant_session", email, idToken: await token() });
});

Deno.test("an access token or a malformed ID token is not a Google sign-in", async () => {
  for (const idToken of [undefined, null, 99, {}, "invalid", "a".repeat(16_385)]) {
    await refused({ action, idToken, googleAccessToken: "fixture", email, nonce: rawNonce });
  }
});

Deno.test("audience configuration is mandatory", async () => {
  await refused(await bound(), { audience: " " });
});

Deno.test("audience must be the one configured web client", async () => {
  for (const aud of ["other", [audience, "other"], undefined]) {
    await refused({ ...await bound({ aud }), audience });
  }
});

Deno.test("issuer must be Google", async () => {
  await refused(await bound({ iss: "https://issuer.invalid" }));
});

Deno.test("Google signs the SHA-256 hex challenge and Supabase receives the raw nonce", async () => {
  const result = await request({ action, idToken: await token({ nonce: hashedNonce }), nonce: rawNonce });
  equal(result.status, 200);
  equal(result.exchanges, 1);
  equal(result.lookups, 1);
  ok(result.json.ok);
  equal(result.json.nonce, undefined);
});

Deno.test("a signed nonce cannot be discarded to select the legacy flow", async () => {
  await refused({ action, idToken: await token({ nonce: hashedNonce }) });
  await refused({ action, idToken: await token({ nonce: null }) });
});

Deno.test("a supplied raw nonce requires a matching signed claim", async () => {
  await refused({ action, idToken: await token(), nonce: rawNonce });
  for (const nonce of [rawNonce, "0".repeat(64), hashedNonce.toUpperCase(), 10, null]) {
    await refused({ action, idToken: await token({ nonce }), nonce: rawNonce });
  }
});

Deno.test("malformed raw nonces fail before session exchange", async () => {
  const idToken = await token({ nonce: hashedNonce });
  for (const nonce of [null, 1234, [], "", "a".repeat(63), "a".repeat(65), "z".repeat(64), rawNonce + " "]) {
    await refused({ action, idToken, nonce });
  }
});

Deno.test("a matching nonce does not replace audience validation", async () => {
  await refused({ action, idToken: await token({ nonce: hashedNonce, aud: "other" }), nonce: rawNonce });
});

Deno.test("a signature from a different test key fails validation", async () => {
  const other = await generateKeyPair("RS256");
  await refused(await bound({}, other.privateKey));
});

Deno.test("expired or missing timestamps are rejected", async () => {
  for (const claims of [{ exp: 1 }, { exp: undefined }, { iat: undefined }, { iat: 4_000_000_000 }]) {
    await refused(await bound(claims));
  }
});

Deno.test("a verified email and a stable subject are required", async () => {
  for (const claims of [
    { email_verified: false }, { email_verified: "true" }, { email_verified: undefined },
    { email: undefined }, { email: "invalid" }, { sub: "" }, { sub: undefined },
  ]) {
    await refused({ ...await bound(claims), email });
  }
});

Deno.test("provider errors do not expose internal details", async () => {
  await refused(await bound(), { authFailure: true }, 1);
});

Deno.test("the session must match the verified email", async () => {
  await refused(await bound(), { userEmail: "other@example.invalid" }, 1);
});

Deno.test("profile lookup must succeed and belong to the session", async () => {
  await refused(await bound(), { profileFailure: true }, 1, 1);
  await refused(await bound(), { profile: { user_id: "other", full_name: "Other" } }, 1, 1);
});

Deno.test("new native user receives a verified session without a profile", async () => {
  const result = await request({ ...await bound(), fullName: "Ignored", email: "other@example.invalid" });
  deepStrictEqual(result, {
    status: 200, exchanges: 1, lookups: 1,
    json: {
      ok: true, userId, email, access_token: "fixture-access", refresh_token: "fixture-refresh",
      fullName: "Owner", avatarUrl: "", existingProfile: null,
    },
  });
});

Deno.test("returning native user retains the signed-in onboarding profile", async () => {
  const profile = { user_id: userId, full_name: "Saved name" };
  const result = await request(await bound({ iss: "accounts.google.com" }), { profile });
  equal(result.status, 200);
  ok(result.json.ok);
  equal(result.json.fullName, profile.full_name);
  deepStrictEqual(result.json.existingProfile, profile);
});

Deno.test("omitting both nonce fields cannot opt out of the Android challenge", async () => {
  await refused({ action, idToken: await token() });
});

Deno.test("signed accounts outside the original domain can onboard without sharing profiles", async () => {
  const second = "00000000-0000-4000-8000-000000000100";
  const userEmail = "Another+Student@School.Example";
  const result = await request(await bound({ sub: "different-subject", email: userEmail }), { userEmail, userId: second });
  equal(result.status, 200);
  equal(result.json.email, userEmail.toLowerCase());
  equal(result.json.userId, second);
  equal(result.json.existingProfile, null);
  equal(result.lookups, 1);
  await refused(await bound({ sub: "different-subject", email: userEmail }), {
    userId: second, userEmail, profile: { user_id: userId, full_name: "Another account" },
  }, 1, 1);
});

Deno.test("Google can use the default publishable key even after legacy anon is disabled", async () => {
  const key = "sb_publishable_example";
  const result = await request(await bound(), {
    publishableKeys: JSON.stringify({ default: key }), expectApiKey: key, noAnon: true,
  });
  equal(result.status, 200);
  equal(result.exchanges, 1);
  equal(result.lookups, 1);
});

Deno.test("malformed key config never elevates login or selects an arbitrary project key", async () => {
  for (const publishableKeys of ["{}", "malformed", '{"default":"not-public"}', '{"other":"sb_publishable_other"}']) {
    await refused(await bound(), { noAnon: true, publishableKeys });
    equal((await request(await bound(), { publishableKeys })).status, 200);
  }
});

Deno.test("a provider session must have a real identity and nonempty refresh credentials", async () => {
  await refused(await bound(), { anonymous: true }, 1);
  await refused(await bound(), { refreshToken: "  " }, 1);
  await refused(await bound(), { userId: " " }, 1);
});
