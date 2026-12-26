export default async function handler(req, res) {
  const handle = String(req.query.handle || "judge").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 32) || "judge";
  const supaUrl = process.env.NEXT_PUBLIC_SUPABASE_URL;
  const supaKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY;

  let displayName = handle === "judge" ? "Goldy for Android and iPhone" : handle;
  let subtitle = "Track your day and plan ahead.";

  if (handle !== "judge" && supaUrl && supaKey) {
    try {
      const headers = { apikey: supaKey, Authorization: `Bearer ${supaKey}` };
      const profResp = await fetch(`${supaUrl}/rest/v1/auth_profiles?handle=eq.${encodeURIComponent(handle)}&select=user_id,display_name&limit=1`, { headers });
      const profs = profResp.ok ? await profResp.json() : [];
      const profile = Array.isArray(profs) ? profs[0] : null;
      if (profile?.display_name) displayName = profile.display_name;

      if (profile?.user_id) {
        const userId = encodeURIComponent(profile.user_id);
        const rResp = await fetch(`${supaUrl}/rest/v1/daily_rings?user_id=eq.${userId}&select=ring_xp_json,streak_days&order=ring_date.desc&limit=1`, { headers });
        const rows = rResp.ok ? await rResp.json() : [];
        const row = Array.isArray(rows) ? rows[0] : null;
        const xp = row?.ring_xp_json;
        const days = row?.streak_days;
        if (xp && typeof xp === "object" && !Array.isArray(xp) && Number.isSafeInteger(days) && days >= 0) {
          const closed = Object.values(xp).filter((v) => Number(v) >= 100).length;
          if (closed <= 8) subtitle = `${closed}/8 rings closed · ${days}-day streak`;
        }
      }
    } catch {
      // Show the app description when progress is unavailable.
    }
  }

  const clean = String(displayName).replace(/[<>&"\u0000-\u001f]/g, "").trim() || "Goldy";
  const letters = Array.from(clean);
  const safeName = letters.length > 28 ? letters.slice(0, 27).join("") + "…" : clean;

  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
    <rect width="1200" height="630" fill="#FFFFFF"/>
    <rect x="48" y="48" width="1104" height="534" rx="16" fill="#FAFAFA" stroke="#E4E4E7" stroke-width="2"/>
    <rect x="96" y="108" width="242" height="40" rx="8" fill="#09090B"/>
    <text x="217" y="135" text-anchor="middle" fill="#FFFFFF" font-family="Segoe UI, system-ui, sans-serif" font-size="20" font-weight="700">Goldy v5.0.0 · Build 8</text>
    <text x="96" y="232" fill="#09090B" font-family="Segoe UI, system-ui, sans-serif" font-size="56" font-weight="700">${safeName}</text>
    <text x="96" y="302" fill="#52525B" font-family="Segoe UI, system-ui, sans-serif" font-size="32" font-weight="700">${subtitle}</text>
    <text x="96" y="410" fill="#09090B" font-family="Segoe UI, system-ui, sans-serif" font-size="26" font-weight="600">32 offline planners · 524,288 presets for different quantities and rates</text>
    <text x="96" y="458" fill="#52525B" font-family="Segoe UI, system-ui, sans-serif" font-size="24">Log reading, workouts, water and savings. Find travel phrases in 12 languages.</text>
    <text x="96" y="532" fill="#52525B" font-family="Consolas, ui-monospace, monospace" font-size="22">github.com/Golden007-prog/goldy   |   goldenskaraoke.in</text>
  </svg>`;

  res.setHeader("Content-Type", "image/svg+xml; charset=utf-8");
  res.setHeader("Cache-Control", "s-maxage=60, stale-while-revalidate=300");
  res.status(200).send(svg);
}
