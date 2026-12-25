grant usage on schema public to anon, authenticated, service_role;
grant all privileges on all tables in schema public to service_role;
grant all privileges on all sequences in schema public to service_role;
grant select on public.auth_profiles, public.daily_rings, public.beta_arena_evals,
  public.v_beta_arena_leaderboard, public.v_arena_summary,
  public.pronunciation_deck, public.cowork_runs, public.skydive_sessions,
  public.safety_audit_logs, public.pg_cron_voice_jobs, public.storage_media_reels
  to anon, authenticated;
grant insert, update, delete on public.auth_profiles, public.device_sessions,
  public.daily_rings, public.skydive_sessions, public.pg_cron_voice_jobs,
  public.storage_media_reels, public.pronunciation_deck, public.cowork_runs
  to authenticated;
revoke all on public._vault_bootstrap_nonces, public.edge_prompt_cache from anon, authenticated;
