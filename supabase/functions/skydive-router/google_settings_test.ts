import { deepStrictEqual, equal, rejects } from "node:assert/strict";
import { googleSettings } from "../../check_google_auth.ts";

const project = "https://rxtwlaxkkmbhjfrldchi.supabase.co";
const source = 'const val SUPABASE_URL = "' + project + '"\nconst val SUPABASE_PUBLISHABLE_KEY = "sb_publishable_test"';

Deno.test("deployment preflight reads only public Google and signup availability", async () => {
  for (const google of [true, false]) {
    for (const disable_signup of [true, false]) {
      const result = await googleSettings(source, async (input, init) => {
        const req = new Request(input, init);
        equal(req.method, "GET");
        equal(req.url, project + "/auth/v1/settings");
        equal(req.headers.get("apikey"), "sb_publishable_test");
        equal(req.headers.get("authorization"), null);
        equal(req.redirect, "error");
        equal(req.body, null);
        return Response.json({ external: { google }, disable_signup, unrelated: "ignored" });
      });
      deepStrictEqual(result, { google, signup: !disable_signup });
    }
  }
});

Deno.test("deployment preflight sends no key on project or credential mismatch", async () => {
  let calls = 0;
  for (const input of [source.replace(project, project + ".invalid"), source.replace("sb_publishable_", "other_"), ""]) {
    await rejects(() => googleSettings(input, async () => {
      calls++;
      return Response.json({});
    }));
  }
  equal(calls, 0);
});

Deno.test("unavailable or malformed settings never imply public registration", async () => {
  for (const reply of [
    Response.json({ external: { google: true } }),
    Response.json({ external: { google: true }, disable_signup: "false" }),
    Response.json({ external: { google: true }, disable_signup: false }, { status: 403 }),
    new Response("not JSON"),
  ]) await rejects(() => googleSettings(source, async () => reply));
});
