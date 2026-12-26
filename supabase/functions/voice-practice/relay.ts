/**
 * Wire format from @sarvam/voice-agents-sdk 0.0.42, socket-manager and voice-agent.
 * Keep signed URLs and full server messages private. The SDK logs both.
 * The pinned agent must be user-first, short-reply, and have no tools or transfers.
 */
export type Agent = { org: string; workspace: string; app: string; version: string; key: string };

export function configuration(get: (name: string) => string | undefined): Agent | null {
  const value = (name: string) => get("SARVAM_VOICE_AGENT_" + name)?.trim() ?? "";
  const org = value("ORG_ID"), workspace = value("WORKSPACE_ID"), app = value("APP_ID");
  const version = value("VERSION"), key = value("API_KEY");
  if (![org, workspace, app].every((id) => /^[a-zA-Z0-9_-]{1,100}$/.test(id))) return null;
  if (!/^[1-9]\d{0,8}$/.test(version) || !key) return null;
  return { org, workspace, app, version, key };
}

export async function signedSession(agent: Agent, signal: AbortSignal): Promise<string> {
  const url = "https://apps.sarvam.ai/api/app-runtime/orgs/" + agent.org + "/workspaces/" +
    agent.workspace + "/apps/" + agent.app + "/url?interaction_type=call&version=" + agent.version;
  const response = await fetch(url, {
    signal, redirect: "error", headers: { "X-API-Key": agent.key },
  });
  if (!response.ok) throw Error("Unavailable");
  const { url: signed, reference_id } = await response.json();
  if (!reference_id || typeof signed !== "string" || signed.length > 8192) throw Error("Invalid ticket");
  const target = new URL(signed);
  if (target.protocol !== "wss:" || !target.hostname.endsWith(".sarvam.ai") ||
    target.username || target.password || target.port || target.hash) throw Error("Invalid host");
  // Do not serialize the original query again. A signed token may contain encoded characters.
  return signed + (target.search ? "&" : "?") + "user_identifier=" + crypto.randomUUID() +
    "&user_identifier_type=custom&input_sample_rate=16000&output_sample_rate=16000&interaction_type=call";
}

function safe(text: unknown): text is string {
  if (typeof text !== "string" || text.length > 800 || !/\p{L}/u.test(text)) return false;
  const plain = text.normalize("NFKC").replace(/\p{Cf}/gu, "").toLowerCase();
  if ((plain.match(/\p{Nd}/gu) ?? []).length >= 4 || /:\/\/|__nav__/.test(plain)) return false;
  return !/\b(?:otp|cvv|pin|password|passcode|upi|checkout|pay|payment|place\s+order|stop|ruko)\b|ओटीपी|पासवर्ड|रुको|থামো|நிறுத்து|ఆపు|थांब|રોકો|ನಿಲ್ಲಿಸು|നിർത്തൂ|ਰੁਕੋ|ଅଟକ/u.test(plain);
}

/** Gate both transcripts before any audio leaves the relay. No command or tool channel exists. */
export class Turn {
  private heard = false;
  private caption = "";
  private audio = new Uint8Array(480_000); // at most 15s of mono PCM16
  private length = 0;
  private complete = false;

  accept(event: Record<string, unknown>): { text: string; pcm: Uint8Array } | null {
    if (event.type === "server.event.transcription") {
      if (!safe(event.content)) throw Error("Private");
      if (event.role === "user" && !this.heard) this.heard = true;
      else if (event.role === "bot" && this.heard && !this.caption) this.caption = event.content;
      else throw Error("Invalid turn");
    } else if (event.type === "server.media.audio_chunk") {
      if (!this.heard || this.complete || event.format !== "audio/wav" ||
        (event.sample_rate != null && event.sample_rate !== 16000) ||
        (event.status !== "pending" && event.status !== "completed") ||
        typeof event.audio_base64 !== "string") throw Error("Invalid audio");
      const raw = atob(event.audio_base64);
      if (raw.length % 2 || this.length + raw.length > this.audio.length) throw Error("Invalid size");
      for (let i = 0; i < raw.length; i++) this.audio[this.length++] = raw.charCodeAt(i);
      this.complete = event.status === "completed";
    } else if (event.type === "server.event.tool_call" || event.type === "server.event.user_interrupt") {
      throw Error("Unsupported event");
    }
    if (!this.caption || !this.complete || !this.length) return null;
    return { text: this.caption, pcm: this.audio.subarray(0, this.length) };
  }

  clear() {
    this.audio.fill(0, 0, this.length);
    this.caption = "";
  }
}

export function validClip(data: unknown): data is ArrayBuffer {
  return data instanceof ArrayBuffer && data.byteLength >= 16_000 && data.byteLength <= 288_000 &&
    data.byteLength % 2 === 0;
}

const packet = (type: string, fields: Record<string, unknown> = {}) =>
  JSON.stringify({ type, origin: "client", timestamp: Date.now() / 1000, ...fields });

export function startPacket(activity: string) {
  return packet("client.action.interaction_start", { agent_variables: { activity } });
}

export function relay(phone: WebSocket, connect: (signal: AbortSignal) => Promise<WebSocket>,
                      activity = "a short everyday conversation") {
  phone.binaryType = "arraybuffer";
  const abort = new AbortController();
  let upstream: WebSocket | undefined;
  let turn: Turn | undefined;
  let clip: Uint8Array | undefined;
  let connected = false;
  let count = 0;
  let timer: ReturnType<typeof setInterval> | undefined;
  const expires = setTimeout(end, 60_000);

  function clear() {
    clearInterval(timer);
    turn?.clear();
    turn = undefined;
    clip?.fill(0);
    clip = undefined;
  }

  function end() {
    if (abort.signal.aborted) return;
    abort.abort();
    clearTimeout(expires);
    clear();
    if (phone.readyState === WebSocket.OPEN) phone.send("stop");
    phone.close();
    upstream?.close();
  }

  function stream() {
    let offset = 0;
    const frame = new Uint8Array(640);
    // 20ms frames, then 1.2s of silence for end-of-speech detection. No ambient audio.
    timer = setInterval(() => {
      if (!clip || !upstream || upstream.readyState !== WebSocket.OPEN || upstream.bufferedAmount > 128_000) {
        end();
        return;
      }
      frame.fill(0);
      frame.set(clip.subarray(offset, offset + frame.length));
      upstream.send(packet("client.media.audio_chunk", {
        audio_base64: btoa(String.fromCharCode(...frame)), format: "audio/wav", sample_rate: 16000,
      }));
      offset += frame.length;
      if (offset >= clip.length + 38_400) clearInterval(timer);
    }, 20);
  }

  function receive({ data }: MessageEvent) {
    try {
      if (!upstream || typeof data !== "string" || data.length > 660_000) return end();
      const event = JSON.parse(data);
      switch (event.type) {
        case "server.action.interaction_connected":
          if (connected || !turn) return end();
          connected = true;
          stream();
          return;
        case "server.system.ping":
          if (!Number.isSafeInteger(event.event_id)) return end();
          upstream.send(packet("client.system.pong", { event_id: event.event_id }));
          return;
        case "server.action.interaction_end":
        case "server.event.tool_call":
          return end();
        case "server.media.audio_chunk":
        case "server.event.transcription":
        case "server.event.user_interrupt": {
          if (!connected || !turn || phone.readyState !== WebSocket.OPEN) return end();
          const reply = turn.accept(event);
          if (reply) {
            phone.send("reply:" + reply.text);
            phone.send(reply.pcm.slice());
            clear();
          }
        }
      }
    } catch { end(); }
  }

  phone.onopen = () => phone.send("ready");
  phone.onclose = phone.onerror = end;
  phone.onmessage = async ({ data }) => {
    if (turn || !validClip(data) || ++count > 8 || abort.signal.aborted) return end();
    turn = new Turn();
    clip = new Uint8Array(data);
    if (connected) return stream();
    try {
      upstream = await connect(AbortSignal.any([abort.signal, AbortSignal.timeout(8_000)]));
      if (abort.signal.aborted) return upstream.close();
      upstream.onopen = () => upstream?.send(startPacket(activity));
      upstream.onmessage = receive;
      upstream.onerror = upstream.onclose = end;
    } catch { end(); }
  };
}
