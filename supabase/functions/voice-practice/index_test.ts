import { routines } from "../goal-practice/routines.ts";
import { configuration, relay, signedSession, startPacket, Turn, validClip } from "./relay.ts";

let route!: (req: Request) => Promise<Response>;
const serve = Deno.serve;
try {
  Object.assign(Deno, { serve: (fn: typeof route) => { route = fn; } });
  await import("./index.ts");
} finally {
  Deno.serve = serve;
}

function assert(condition: unknown) {
  if (!condition) throw Error("Unexpected result");
}

function rejects(fn: () => unknown) {
  try { fn(); } catch { return; }
  throw Error("Expected rejection");
}

const config = { org: "company", workspace: "practice", app: "guide", version: "12", key: "test-key" };

Deno.test("A missing, mutable or invalid agent configuration stays disabled", () => {
  assert(!configuration(() => undefined));
  assert(!configuration(() => "latest"));
  assert(!configuration((name) => name.endsWith("VERSION") ? "4" : "../invalid"));
  assert(configuration((name) => name.endsWith("VERSION") ? "4" : "fixture")?.version === "4");
});

Deno.test("Disabled practice returns no data and never reaches any service", async () => {
  const get = Deno.env.get;
  const fetcher = globalThis.fetch;
  let calls = 0;
  try {
    Deno.env.get = (name) => name.startsWith("SARVAM_VOICE_AGENT_") ? undefined : "fixture";
    globalThis.fetch = () => { calls++; throw Error("Unexpected request"); };
    const request = new Request("https://project.invalid", { headers: { Authorization: "Bearer candidate" } });
    const response = await route(request);
    assert(response.status === 503 && response.body === null && calls === 0);
  } finally {
    Deno.env.get = get;
    globalThis.fetch = fetcher;
  }
});

Deno.test("No credentials, URL parameters, web origins or missing consent get through", async () => {
  const url = "https://project.invalid/functions/v1/voice-practice";
  assert((await route(new Request(url))).status === 401);
  assert((await route(new Request(url + "?user=victim"))).status === 400);
  assert((await route(new Request(url, { headers: { Origin: "https://other.invalid" } }))).status === 400);
  const headers = { Authorization: "Bearer trial", Upgrade: "websocket" };
  assert((await route(new Request(url, { headers }))).status === 400);
});

Deno.test("Availability validates accounts without quota or provider traffic", async () => {
  const get = Deno.env.get;
  const fetcher = globalThis.fetch;
  try {
    Deno.env.get = (name) => name.endsWith("_URL") ? "https://project.invalid" : name.endsWith("VERSION") ? "1" : "fixture";
    let anonymous = true;
    let calls = 0;
    globalThis.fetch = (url, init) => {
      calls++;
      assert(String(url) === "https://project.invalid/auth/v1/user");
      assert(new Headers(init?.headers).get("Authorization") === "Bearer candidate");
      return Promise.resolve(Response.json({ id: "user", is_anonymous: anonymous }));
    };
    const request = () => new Request("https://project.invalid", { headers: { Authorization: "Bearer candidate" } });
    assert((await route(request())).status === 401);
    anonymous = false;
    const response = await route(request());
    assert(response.status === 204 && response.body === null && calls === 2);
  } finally {
    Deno.env.get = get;
    globalThis.fetch = fetcher;
  }
});

Deno.test("Session pin, ephemeral pseudonym, key isolation and signed URL encoding", async () => {
  const fetcher = globalThis.fetch;
  try {
    globalThis.fetch = (url, init) => {
      assert(String(url) === "https://apps.sarvam.ai/api/app-runtime/orgs/company/workspaces/practice/apps/guide/url?interaction_type=call&version=12");
      assert(init?.redirect === "error");
      const headers = new Headers(init?.headers);
      assert(headers.get("X-API-Key") === "test-key" && !headers.get("Authorization"));
      return Promise.resolve(Response.json({ url: "wss://apps.sarvam.ai/voice?x=one%20two", reference_id: "trial" }));
    };
    const signal = new AbortController().signal;
    const url = await signedSession(config, signal);
    assert(url.includes("x=one%20two&user_identifier=") && !url.includes(config.key));
    assert(url.includes("input_sample_rate=16000&output_sample_rate=16000&interaction_type=call"));
    assert(url !== await signedSession(config, signal));
  } finally {
    globalThis.fetch = fetcher;
  }
});

Deno.test("A vendor response cannot redirect a session to an arbitrary WebSocket", async () => {
  const fetcher = globalThis.fetch;
  try {
    for (const url of ["ws://apps.sarvam.ai", "wss://apps.sarvam.ai.invalid", "wss://user@apps.sarvam.ai", "wss://apps.sarvam.ai:9000"]) {
      globalThis.fetch = () => Promise.resolve(Response.json({ url, reference_id: "fixture" }));
      await signedSession(config, new AbortController().signal).then(() => { throw Error("Invalid host accepted"); }, () => {});
    }
  } finally {
    globalThis.fetch = fetcher;
  }
});

const user = { type: "server.event.transcription", role: "user", content: "Can we practise an interview?" };
const bot = { type: "server.event.transcription", role: "bot", content: "Tell me about yourself." };
const audio = { type: "server.media.audio_chunk", status: "completed", format: "audio/wav", audio_base64: "AQI=" };

Deno.test("Spoken Stop, private details and payment phrases block both directions", () => {
  for (const content of ["Goldy stop!", "रुको", "OTP code", "1\u200d2-3 4", "१२३४", "Tap pay now", "enter your pin"]) {
    const turn = new Turn();
    rejects(() => turn.accept({ ...user, content }));
    turn.accept(user);
    rejects(() => turn.accept({ ...bot, content }));
  }
});

Deno.test("The phone gets no audio before both transcripts have passed checks", () => {
  const turn = new Turn();
  rejects(() => turn.accept(audio));
  assert(!turn.accept(user));
  assert(!turn.accept({ ...audio, status: "pending" }));
  assert(!turn.accept(audio));
  const result = turn.accept(bot);
  assert(result?.text === bot.content && result?.pcm.length === 4 && result.pcm[1] === 2);
  turn.clear();
  assert(result?.pcm.every((b) => b === 0));
});

Deno.test("Oversize clips, unverified frame types, tools and invalid formats never play", () => {
  for (const n of [0, 15998, 16001, 288002]) assert(!validClip(new ArrayBuffer(n)));
  assert(!validClip("record") && validClip(new ArrayBuffer(16_000)));
  const turn = new Turn();
  turn.accept(user);
  rejects(() => turn.accept({ type: "server.event.tool_call" }));
  rejects(() => turn.accept({ ...audio, format: "mp3" }));
  rejects(() => turn.accept({ ...audio, sample_rate: 8000 }));
  rejects(() => turn.accept({ ...audio, audio_base64: "Aw==" }));
  rejects(() => turn.accept({ ...audio, audio_base64: "A".repeat(640004) }));
});

class Pipe {
  sent: (string | Uint8Array)[] = [];
  readyState: number = WebSocket.OPEN;
  bufferedAmount = 0;
  onopen?: () => void;
  onclose?: () => void;
  onmessage?: (event: { data: unknown }) => void | Promise<void>;
  send(value: string | Uint8Array) { this.sent.push(value); }
  close() { this.readyState = WebSocket.CLOSED; }
  socket() { return this as unknown as WebSocket; }
  event(data: unknown) { return this.onmessage?.({ data: JSON.stringify(data) }); }
}

Deno.test("Only live quota for the authenticated account unlocks a ticket, with no credential leakage", async () => {
  const get = Deno.env.get;
  const fetcher = globalThis.fetch;
  const upgrade = Deno.upgradeWebSocket;
  try {
    Deno.env.get = (name) => name.endsWith("_URL") ? "https://project.invalid" :
      name.endsWith("VERSION") ? "1" : name.endsWith("ROLE_KEY") ? "service" : "fixture";
    for (const mode of ["offline", "live_api"]) {
      const phone = new Pipe();
      Object.assign(Deno, { upgradeWebSocket: () => ({ socket: phone.socket(), response: new Response() }) });
      let reservations = 0, tickets = 0;
      const errors: string[] = [];
      globalThis.fetch = async (input, init) => {
        const req = new Request(input, init);
        if (req.url === "https://project.invalid/auth/v1/user") {
          return Response.json({ id: "verified-user", is_anonymous: false });
        }
        if (req.url === "https://project.invalid/rest/v1/rpc/consume_quota_and_get_key") {
          reservations++;
          const body = await req.json();
          if (body.p_user_id !== "verified-user" || body.p_est_tokens !== 2400 ||
            req.headers.get("Authorization") !== "Bearer service") errors.push("reservation");
          return Response.json([{ mode, decrypted_key: "never-forward" }]);
        }
        tickets++;
        if (!req.url.startsWith("https://apps.sarvam.ai/") || req.headers.get("X-API-Key") !== "fixture" ||
          req.headers.has("Authorization") || req.headers.has("apikey")) errors.push("ticket");
        return Response.json({ error: "private failure" }, { status: 403 });
      };
      const request = new Request("https://project.invalid", {
        headers: { Upgrade: "websocket", Authorization: "Bearer user", "X-Goldy-Consent": "verified-practice-v1" },
      });
      await route(request);
      phone.onopen?.();
      assert(reservations === 0);
      await phone.onmessage?.({ data: new ArrayBuffer(16000) });
      assert(reservations === 1 && tickets === (mode === "live_api" ? 1 : 0));
      assert(!errors.length && phone.sent.join(" ") === "ready stop");
    }
  } finally {
    Deno.env.get = get;
    globalThis.fetch = fetcher;
    Deno.upgradeWebSocket = upgrade;
  }
});

Deno.test("Two turns share one provider socket, respond to ping and close on disconnect", async () => {
  const phone = new Pipe(), upstream = new Pipe();
  let sessions = 0;
  relay(phone.socket(), () => { sessions++; return Promise.resolve(upstream.socket()); });
  try {
    phone.onopen?.();
    assert(phone.sent[0] === "ready" && sessions === 0);
    await phone.onmessage?.({ data: new ArrayBuffer(16_000) });
    upstream.onopen?.();
    upstream.event({ type: "server.action.interaction_connected" });
    upstream.event({ type: "server.system.ping", event_id: 23 });
    await new Promise((resolve) => setTimeout(resolve, 55));
    const events = upstream.sent.map((line) => JSON.parse(String(line)));
    assert(events[0].type === "client.action.interaction_start");
    assert(events[1].type === "client.system.pong" && events[1].event_id === 23);
    assert(events[2].type === "client.media.audio_chunk" && atob(events[2].audio_base64).length === 640);
    for (let i = 0; i < 2; i++) {
      if (i > 0) await phone.onmessage?.({ data: new ArrayBuffer(16_000) });
      upstream.event(user);
      upstream.event(bot);
      upstream.event(audio);
      assert(phone.sent[1 + 2 * i] === "reply:" + bot.content);
      assert((phone.sent[2 + 2 * i] as Uint8Array)[1] === 2);
    }
    assert(sessions === 1);
  } finally {
    phone.onclose?.();
  }
  assert(upstream.readyState === WebSocket.CLOSED);
});

Deno.test("Invalid submissions close before reserving quota or signing tickets", async () => {
  const phone = new Pipe();
  let called = false;
  relay(phone.socket(), () => { called = true; throw Error("Rejected"); });
  await phone.onmessage?.({ data: "activate-call" });
  assert(!called && phone.readyState === WebSocket.CLOSED);
});

Deno.test("The relay enforces a one-minute server deadline", () => {
  const phone = new Pipe();
  const timeout = globalThis.setTimeout;
  let expire: (() => void) | undefined;
  try {
    Object.assign(globalThis, { setTimeout: (fn: () => void, delay: number) => {
      if (delay === 60_000) expire = fn;
      return undefined;
    } });
    relay(phone.socket(), () => { throw Error("Unexpected session"); });
  } finally {
    globalThis.setTimeout = timeout;
  }
  expire?.();
  assert(phone.readyState === WebSocket.CLOSED);
});

Deno.test("Voice Agents initialise from 420 distinct server-owned contexts", () => {
  const contexts = new Set<string>();
  for (const [,title,body] of routines) {
    const packet = JSON.parse(startPacket(title + ". " + body));
    assert(packet.type === "client.action.interaction_start");
    assert(Object.keys(packet.agent_variables).join() === "activity");
    assert(packet.agent_variables.activity === title + ". " + body);
    contexts.add(packet.agent_variables.activity);
  }
  assert(contexts.size === 420);
});
