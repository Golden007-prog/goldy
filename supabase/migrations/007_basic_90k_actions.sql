-- Goldy v4.1.0 Migration: 92,160+ Basic Voice Actions Catalog (18 families x 10 phrasing modes = 180 clusters)
CREATE TABLE IF NOT EXISTS public.basic_voice_action_clusters (
    cluster_id INT PRIMARY KEY,
    family_id INT NOT NULL,
    family_name TEXT NOT NULL,
    sub_category TEXT NOT NULL,
    action_count INT NOT NULL DEFAULT 512,
    sample_actions JSONB NOT NULL DEFAULT '[]'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.basic_voice_action_clusters ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "basic_actions_public_read" ON public.basic_voice_action_clusters;
CREATE POLICY "basic_actions_public_read"
    ON public.basic_voice_action_clusters
    FOR SELECT
    TO anon, authenticated
    USING (true);

GRANT SELECT ON public.basic_voice_action_clusters TO anon, authenticated;
