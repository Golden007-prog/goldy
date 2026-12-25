-- Migration 004: Goldy Skydive v2.0 — 1,040 Ambient Background Workflow Registry
-- 8 equal tracks x 130 workflows = 1,040 unique workflows (W-0001 to W-1040)

CREATE TABLE IF NOT EXISTS public.workflow_registry (
  workflow_id TEXT PRIMARY KEY,
  track_num SMALLINT NOT NULL CHECK (track_num BETWEEN 1 AND 8),
  title TEXT NOT NULL,
  trigger_kind TEXT NOT NULL,
  target_context TEXT NOT NULL,
  sarvam_pipeline TEXT NOT NULL,
  ux_behavior TEXT NOT NULL,
  ui_archetype TEXT NOT NULL,
  requires_prism_noul_90 BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_workflow_registry_track ON public.workflow_registry (track_num);
CREATE INDEX IF NOT EXISTS idx_workflow_registry_trigger ON public.workflow_registry (trigger_kind);

ALTER TABLE public.workflow_registry ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "workflow_registry_public_read" ON public.workflow_registry;
CREATE POLICY "workflow_registry_public_read"
  ON public.workflow_registry
  FOR SELECT
  TO anon, authenticated
  USING (true);

GRANT SELECT ON public.workflow_registry TO anon, authenticated, service_role;
GRANT INSERT, UPDATE, DELETE ON public.workflow_registry TO service_role;
