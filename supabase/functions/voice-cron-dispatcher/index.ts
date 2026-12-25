import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const CORS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });

  const nowUtc = new Date();
  const istMs = nowUtc.getTime() + 5.5 * 60 * 60 * 1000;
  const istHour = new Date(istMs).getUTCHours();

  // Enforce Indian Standard Time quiet hours (22:00 - 06:00 IST)
  if (istHour >= 22 || istHour < 6) {
    return Response.json(
      { ok: true, skipped: true, istHour, reason: "IST quiet hours active (22:00-06:00)" },
      { headers: CORS },
    );
  }

  const supaAdmin = createClient(
    Deno.env.get("SUPABASE_URL")!,
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  );

  const { data: jobs, error } = await supaAdmin
    .from("pg_cron_voice_jobs")
    .select("job_id, user_id, ring_id, job_kind, voice_locale, cron_ist")
    .eq("is_enabled", true)
    .limit(50);

  if (error || !jobs?.length) {
    return Response.json({ ok: true, dispatched: 0, istHour }, { headers: CORS });
  }

  const results = [];
  for (const job of jobs) {
    await supaAdmin
      .from("pg_cron_voice_jobs")
      .update({ last_dispatched_at: nowUtc.toISOString() })
      .eq("job_id", job.job_id);
    results.push({ job_id: job.job_id, kind: job.job_kind, locale: job.voice_locale, status: "ready" });
  }

  return Response.json({ ok: true, dispatched: results.length, istHour, results }, { headers: CORS });
});
