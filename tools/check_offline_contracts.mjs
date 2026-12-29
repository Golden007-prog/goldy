// Run only against inert inputs. No user account, network, or real browser session.
import assert from "node:assert/strict"
import { createHash } from "node:crypto"
import { readFileSync } from "node:fs"
import { runInNewContext } from "node:vm"

const html = readFileSync(new URL("../vercel-portal/public/auth/callback/index.html", import.meta.url), "utf8")
const scripts = Array.from(html.matchAll(/<script>([\s\S]+?)<\/script>/gi))
assert.equal(scripts.length, 1)
const config = JSON.parse(readFileSync(new URL("../vercel-portal/vercel.json", import.meta.url), "utf8"))
const callback = config.headers.find(rule => rule.source === "/auth/callback/:path*")
const policy = Object.fromEntries(callback.headers.map(({ key, value }) => [key, value]))
assert.equal(policy["Cache-Control"], "private, no-store")
assert.equal(policy["Referrer-Policy"], "no-referrer")
const digest = createHash("sha256").update(scripts[0][1].replaceAll("\r\n", "\n")).digest("base64")
assert.ok(policy["Content-Security-Policy"].includes("script-src 'sha256-" + digest + "'"))
assert.ok(policy["Content-Security-Policy"].includes("frame-ancestors 'none'"))

const home = "goldensankalp://auth/callback"
const callbackOrigin = "https://goldenskaraoke.in"
const code = "?code=abcdeFGHI_01234567890123-HS46W"
function checkCallback(search, hash, expected, {
  origin = callbackOrigin, pathname = "/auth/callback", blocked = false, isCallback = true,
} = {}) {
  const destinations = []
  const history = []
  const openBtn = { href: home }
  const status = {}
  runInNewContext(scripts[0][1], {
    URLSearchParams,
    window: {
      location: {
        search, hash, origin, pathname,
        replace(value) {
          destinations.push(value)
          if (blocked) throw new Error("Tap required")
        },
      },
      history: { replaceState: (state, title, path) => history.push([state, title, path]) },
    },
    document: { getElementById(id) { return { openBtn, status }[id] } },
  }, { timeout: 1000 })
  assert.deepEqual(history, isCallback ? [[null, "", pathname]] : [])
  assert.equal(openBtn.href, expected ? home + expected : home)
  assert.deepEqual(destinations, expected ? [home + expected] : [])
  assert.doesNotMatch(status.textContent ?? "", /abcdeFGHI|private|token|untrusted/i)
}

checkCallback(code, "", code)
checkCallback(code, "#", code, { pathname: "/auth/callback/", blocked: true })
checkCallback("?error=access_denied&error_description=private", "", "?error=access_denied")
checkCallback("", "#error=server_error&error_code=bad_oauth_callback&error_description=private", "?error=access_denied")
checkCallback(code, "", null, { origin: "https://untrusted.invalid", isCallback: false })
checkCallback(code, "", null, { pathname: "/auth/callback/other", isCallback: false })
for (const [search, hash] of [
  ["", ""], ["?code=", ""], ["?code=short", ""], ["?code=" + "x".repeat(257), ""],
  ["?code=synthetic%2Bvalue&state=sealed%3D", "#fixture"],
  ["?next=https%3A%2F%2Funtrusted.invalid%2F", "#//untrusted.invalid"],
  [code + "&code=another-auth-code", ""], [code + "&next=https://untrusted.invalid", ""],
  [code, "#access_token=private"], ["?access_token=private", ""],
  ["?error=access_denied&code=private", ""], ["?error=denied", "#refresh_token=private"],
  [code + "%0A", ""], [code + "/extra", ""], [code + "&error=denied", ""],
]) checkCallback(search, hash, null)

const calls = []
globalThis.fetch = async url => {
  calls.push(new URL(url))
  if (calls.length > 2) throw Error("Simulated outage")
  const rows = calls.length === 1
    ? [{ user_id: "test / &?", display_name: "<b>নাম</b> & text" }]
    : [{ ring_xp_json: { a: 101, b: 0 }, streak_days: 3 }]
  return { ok: true, json: async () => rows }
}
process.env.NEXT_PUBLIC_SUPABASE_URL = "https://offline.invalid"
process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY = "offline"
const source = readFileSync(new URL("../vercel-portal/api/og.js", import.meta.url))
const { default: handler } = await import("data:text/javascript;base64," + source.toString("base64"))
async function card(handle) {
  const headers = {}
  let body
  await handler({ query: { handle } }, {
    setHeader: (name, value) => { headers[name] = value },
    status: code => ({ send: value => { assert.equal(code, 200); body = value } }),
  })
  assert.match(headers["Content-Type"], /^image\/svg\+xml/)
  assert.match(body, /^<svg /)
  return body
}
await card("")
assert.equal(calls.length, 0)
const profile = await card("test a#/")
assert.equal(calls.length, 2)
assert.equal(calls[0].searchParams.get("handle"), "eq.testa")
assert.equal(calls[1].searchParams.get("user_id"), "eq.test / &?")
assert.match(profile, /নাম/)
assert.doesNotMatch(profile, /<b>|<\/b>|<script/)
assert.match(profile, /1\/8 rings closed · 3-day streak/)
assert.match(await card("fallback"), />fallback<\/text>/)
assert.equal(calls.length, 3)
assert.ok(calls.every(call => call.origin === "https://offline.invalid"))
