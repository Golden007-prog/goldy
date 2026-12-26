import { routines } from "../goal-practice/routines.ts";
import { configuration, relay, signedSession } from "./relay.ts";

const status = (code: number) =>
  new Response(null, { status: code, headers: { "Cache-Control": "private, no-store" } });

export async function handle(req: Request): Promise<Response> {
  if (req.method !== "GET" || new URL(req.url).search || req.headers.has("origin")) return status(400);
  // Accept only a built-in routine number. Never inject an editable note or contact into an agent.
  const requested = req.headers.get("X-Goldy-Routine");
  if (requested !== null && (!/^(?:0|[1-9][0-9]{0,2})$/.test(requested) || Number(requested) >= routines.length)) return status(400);
  const routine = requested === null ? null : routines[Number(requested)];
  const activity = routine ? routine[1] + ". " + routine[2] : "a short everyday conversation";
  const bearer = req.headers.get("Authorization");
  if (!bearer || !/^Bearer [^\s,]+$/i.test(bearer)) return status(401);
  const upgrade = req.headers.get("Upgrade")?.toLowerCase();
  if (upgrade && (upgrade !== "websocket" || req.headers.get("X-Goldy-Consent") !== "verified-practice-v1")) {
    return status(400);
  }
  const agent = configuration((name) => Deno.env.get(name));
  const base = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!agent || !base || !key) return status(503);
  try {
    const auth = await fetch(base + "/auth/v1/user", {
      headers: { apikey: key, Authorization: bearer },
      redirect: "error", signal: AbortSignal.any([req.signal, AbortSignal.timeout(5_000)]),
    });
    if (!auth.ok) return status(401);
    const user = await auth.json();
    if (!user.id || user.is_anonymous !== false) return status(401);
    // A normal GET only checks availability. No quota, provider request or microphone.
    if (!upgrade) return status(204);

    const { socket, response } = Deno.upgradeWebSocket(req);
    relay(socket, async (signal) => {
      // One reservation per 60-second session. Never send the quota row's key to the agent.
      const quota = await fetch(base + "/rest/v1/rpc/consume_quota_and_get_key", {
        method: "POST", redirect: "error", signal,
        headers: { apikey: key, Authorization: "Bearer " + key, "Content-Type": "application/json" },
        body: JSON.stringify({ p_user_id: user.id, p_est_tokens: 2400 }),
      });
      if (!quota.ok) throw Error("Quota denied");
      const data = await quota.json();
      const row = Array.isArray(data) ? data[0] : data;
      if (row?.mode !== "live_api" || row.allowed === false) throw Error("Quota denied");
      const ticket = await signedSession(agent, signal);
      signal.throwIfAborted();
      return new WebSocket(ticket);
    }, activity);
    return response;
  } catch {
    return status(503);
  }
}

Deno.serve(handle);
