import { deepStrictEqual, equal, ok } from "node:assert/strict";

let router!: (req: Request) => Promise<Response>;
const original = Deno.serve;
try {
  Object.assign(Deno, { serve: (handler: typeof router) => { router = handler; } });
  await import("./index.ts");
} finally {
  Deno.serve = original;
}

const valid = JSON.stringify({ summary: "Editing", steps: [
  { title: "Pick a short clip", duration: "5 min" },
  { title: "Import into an editor" },
  { title: "Trim the first cut" },
  { title: "Export and review" },
] });
const placeholder = JSON.stringify({ summary: "...", steps: [{ title: "...", duration: "2 min" }] });

async function plan(primary: string | null, recovery = "", locale = "bn-IN") {
  const env = Deno.env.get;
  const fetch = globalThis.fetch;
  const calls: string[] = [];
  try {
    Deno.env.get = (key) => key === "SUPABASE_URL" ? "https://project.invalid" : "fixture";
    globalThis.fetch = async (input, init) => {
      const req = new Request(input, init);
      const url = new URL(req.url);
      if (url.origin === "https://project.invalid") return Response.json([{ decrypted_key: "fixture" }]);
      equal(url.origin, "https://api.sarvam.ai");
      calls.push(url.pathname);
      const body = await req.json();
      if (url.pathname === "/v2/responses") {
        ok(body.input.includes("Learn video editing in a week"));
        ok(body.input.includes(locale));
        ok(!body.instructions.includes("..."));
        if (primary === null) return Response.json({}, { status: 403 });
        return Response.json({ output_text: primary });
      }
      equal(url.pathname, "/v2/chat/completions");
      ok(body.max_tokens >= 1024);
      return Response.json({ choices: [{ message: { content: recovery } }] });
    };
    const response = await router(new Request("https://project.invalid", {
      method: "POST",
      body: JSON.stringify({ action: "cowork_execute", taskTitle: "Learn video editing in a week", locale }),
    }));
    return { calls, data: await response.json(), status: response.status };
  } finally {
    globalThis.fetch = fetch;
    Deno.env.get = env;
  }
}
Deno.test("planner passes an actionable result with no second request", async () => {
  const result = await plan(valid);
  deepStrictEqual(result.calls, ["/v2/responses"]);
  equal(result.data.steps.length, 4);
  equal(result.data.steps[0].title, "Pick a short clip");
});
Deno.test("observed placeholder triggers a single recovery", async () => {
  const result = await plan(placeholder, valid);
  deepStrictEqual(result.calls, ["/v2/responses", "/v2/chat/completions"]);
  equal(result.data.steps[2].title, "Trim the first cut");
});
Deno.test("refuses two unusable drafts", async () => {
  const result = await plan(placeholder, placeholder);
  equal(result.status, 502);
  equal(result.data.ok, false);
});
Deno.test("never retries authorization failure", async () => {
  const result = await plan(null);
  equal(result.status, 502);
  equal(result.calls.length, 1);
});
Deno.test("unique safe actions are required", async () => {
  for (const draft of [valid.replace("Export and review", "Pick a short clip"), valid.replace("Trim the first cut", "Enter PIN 1234")]) {
    equal((await plan(draft, draft)).data.ok, false);
  }
});
