-- Goldy v5.0.0 Migration: 524,288 Omni-Features Catalog (32 Domains x 16 Clusters = 512 Clusters)
CREATE TABLE IF NOT EXISTS public.omni_feature_clusters (
    cluster_id INT PRIMARY KEY,
    domain_id INT NOT NULL,
    domain_name TEXT NOT NULL,
    cluster_name TEXT NOT NULL,
    execution_tier TEXT NOT NULL DEFAULT 'local_instant',
    feature_count INT NOT NULL DEFAULT 1024,
    sample_triggers JSONB NOT NULL DEFAULT '[]'::jsonb,
    gap_closed TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE public.omni_feature_clusters ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "omni_features_public_read" ON public.omni_feature_clusters;
CREATE POLICY "omni_features_public_read"
    ON public.omni_feature_clusters
    FOR SELECT
    TO anon, authenticated
    USING (true);

GRANT SELECT ON public.omni_feature_clusters TO anon, authenticated;
