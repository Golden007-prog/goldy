// Run only against inert inputs. No user account, network, or real browser session.
import assert from "node:assert/strict"
import { readFileSync } from "node:fs"
import { runInNewContext } from "node:vm"

const html = readFileSync(new URL("../vercel-portal/public/auth/callback/index.html", import.meta.url), "utf8")
const scripts = Array.from(html.matchAll(/<script>([\s\S]+?)<\/script>/gi))
assert.equal(scripts.length, 1)
for (const [search, hash] of [
  ["", ""],
  ["?code=synthetic%2Bvalue&state=sealed%3D", "#fixture"],
  ["?next=https%3A%2F%2Funtrusted.invalid%2F", "#//untrusted.invalid"],
]) {
  const destinations = []
  const button = {}
  runInNewContext(scripts[0][1], {
    window: { location: { search, hash, replace: value => destinations.push(value) } },
    document: { getElementById(id) { assert.equal(id, "openBtn"); return button } },
  }, { timeout: 1000 })
  const expected = "goldensankalp://auth/callback" + search + hash
  assert.equal(button.href, expected)
  assert.deepEqual(destinations, [expected])
}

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
