export default async function handler(req, res) {
  const handle = String(req.query.handle || "judge").replace(/[^a-zA-Z0-9_-]/g, "").slice(0, 32) || "judge";
  const supaUrl = process.env.NEXT_PUBLIC_SUPABASE_URL || "https://rxtwlaxkkmbhjfrldchi.supabase.co";
  const supaKey = process.env.NEXT_PUBLIC_SUPABASE_ANON_KEY || "sb_publishable_ND42a39mEwWqzpevadPT2g_GOyWIy9p";

  let displayName = handle === "judge" ? "Sarvam Hackathon Judge" : handle;
  let closedCount = 0;
  let streakDays = 5;

  try {
    const profResp = await fetch(`${supaUrl}/rest/v1/auth_profiles?handle=eq.${encodeURIComponent(handle)}&select=user_id,display_name&limit=1`, {
      headers: { apikey: supaKey, Authorization: `Bearer ${supaKey}` }
    });
    const profs = profResp.ok ? await profResp.json() : [];
    const profile = Array.isArray(profs) ? profs[0] : null;
    if (profile?.display_name) displayName = profile.display_name;

    if (profile?.user_id) {
      const rResp = await fetch(`${supaUrl}/rest/v1/daily_rings?user_id=eq.${profile.user_id}&select=ring_xp_json,streak_days&order=ring_date.desc&limit=1`, {
        headers: { apikey: supaKey, Authorization: `Bearer ${supaKey}` }
      });
      const rows = rResp.ok ? await rResp.json() : [];
      const row = Array.isArray(rows) ? rows[0] : null;
      if (row?.streak_days) streakDays = row.streak_days;
      const xp = row?.ring_xp_json || {};
      closedCount = Object.values(xp).filter((v) => Number(v) >= 100).length;
    }
  } catch {
    // Serve safe defaults on transient errors
  }

  const safeName = String(displayName).replace(/[<>&"]/g, "");
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
    <rect width="1200" height="630" fill="#0B0F19"/>
    <rect x="48" y="48" width="1104" height="534" rx="16" fill="#111827" stroke="#1F2937" stroke-width="2"/>
    <text x="96" y="136" fill="#3186FF" font-family="system-ui, sans-serif" font-size="28" font-weight="700">GoldenSankalp 8x · Native Kotlin Android &amp; iOS</text>
    <text x="96" y="256" fill="#F8FAFC" font-family="system-ui, sans-serif" font-size="64" font-weight="700">${safeName}</text>
    <text x="96" y="346" fill="#10B981" font-family="system-ui, sans-serif" font-size="44" font-weight="700">${closedCount}/8 Rings Closed · ${streakDays}-Day Streak</text>
    <text x="96" y="446" fill="#94A3B8" font-family="system-ui, sans-serif" font-size="28">440 Vernacular Features · 22 Indian Languages · All 11 Sarvam AI APIs</text>
    <text x="96" y="520" fill="#64748B" font-family="system-ui, sans-serif" font-size="24">github.com/Golden007-prog/goldy · goldenskaraoke.in</text>
  </svg>`;

  res.setHeader("Content-Type", "image/svg+xml; charset=utf-8");
  res.setHeader("Cache-Control", "s-maxage=60, stale-while-revalidate=300");
  res.status(200).send(svg);
}
