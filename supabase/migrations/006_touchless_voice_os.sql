-- Goldy v4.0 Touchless Voice Biometrics, Cloned Voice & 40,000+ Scenarios Schema
CREATE TABLE IF NOT EXISTS public.user_voice_clones (
  user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  sarvam_voice_id TEXT NOT NULL DEFAULT '',
  voice_name TEXT NOT NULL DEFAULT 'My Cloned Voice',
  native_locale TEXT NOT NULL DEFAULT 'hi-IN',
  owner_voiceprint_json TEXT NOT NULL DEFAULT '',
  call_autopilot_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  call_default_mode TEXT NOT NULL DEFAULT 'give_minute',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.user_voice_clones ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "voice_clones_owner_all" ON public.user_voice_clones;
CREATE POLICY "voice_clones_owner_all" ON public.user_voice_clones
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_voice_clones TO anon, authenticated, service_role;

CREATE TABLE IF NOT EXISTS public.touchless_scenario_clusters (
  cluster_id INT PRIMARY KEY,
  touchless_domain TEXT NOT NULL,
  context_persona TEXT NOT NULL,
  scenario_count INT NOT NULL DEFAULT 200,
  flagship_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  sample_scenarios JSONB NOT NULL DEFAULT '[]'::jsonb
);
ALTER TABLE public.touchless_scenario_clusters ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "touchless_clusters_read_all" ON public.touchless_scenario_clusters;
CREATE POLICY "touchless_clusters_read_all" ON public.touchless_scenario_clusters
  FOR SELECT USING (true);
GRANT SELECT ON public.touchless_scenario_clusters TO anon, authenticated, service_role;
GRANT INSERT, UPDATE, DELETE ON public.touchless_scenario_clusters TO service_role;
