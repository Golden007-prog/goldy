-- Private, disposable PostgreSQL only. The Python runner inserts the checked-in migrations.
BEGIN;
SET LOCAL statement_timeout = '15s';
SET LOCAL plpgsql.check_asserts = on;
SET LOCAL client_min_messages = warning;
DO $guard$
BEGIN
  IF current_database() <> 'goldy_migration_fixture' OR current_setting('listen_addresses') <> '' THEN
    RAISE EXCEPTION 'Use the isolated contract runner';
  END IF;
END $guard$;
SELECT version();

-- 001 and 002 contain comments only. Supply the minimal names for 003, never live data or grants.
CREATE ROLE anon NOLOGIN NOINHERIT;
CREATE ROLE authenticated NOLOGIN NOINHERIT;
CREATE ROLE service_role NOLOGIN NOINHERIT;
CREATE SCHEMA auth;
CREATE TABLE auth.users (id uuid PRIMARY KEY);
CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql STABLE AS $$
  SELECT nullif(current_setting('request.jwt.claim.sub', true), '')::uuid
$$;
GRANT USAGE ON SCHEMA auth TO anon, authenticated;
INSERT INTO auth.users VALUES ('00000000-0000-4000-a000-000000000001'),
                              ('00000000-0000-4000-a000-000000000002'),
                              ('00000000-0000-4000-a000-000000000003');
DO $legacy$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['auth_profiles','daily_rings','beta_arena_evals','pronunciation_deck',
    'cowork_runs','skydive_sessions','safety_audit_logs','pg_cron_voice_jobs','storage_media_reels',
    'device_sessions','_vault_bootstrap_nonces','edge_prompt_cache']
  LOOP
    EXECUTE format('CREATE TABLE public.%I (placeholder integer)', t);
  END LOOP;
END $legacy$;
CREATE VIEW public.v_beta_arena_leaderboard AS SELECT 0 AS placeholder;
CREATE VIEW public.v_arena_summary AS SELECT 0 AS placeholder;
GRANT ALL ON public._vault_bootstrap_nonces, public.edge_prompt_cache TO anon, authenticated;

-- APPLY CHECKED-IN SQL HERE

DO $grants$
DECLARE role_name text;
BEGIN
  FOREACH role_name IN ARRAY ARRAY['anon','authenticated'] LOOP
    ASSERT NOT has_table_privilege(role_name, 'public._vault_bootstrap_nonces', 'SELECT,INSERT,UPDATE,DELETE,TRUNCATE');
    ASSERT NOT has_table_privilege(role_name, 'public.edge_prompt_cache', 'SELECT,INSERT,UPDATE,DELETE,TRUNCATE');
  END LOOP;
END $grants$;
SELECT '003 revocations passed on placeholder relations';

-- Use real RLS enforcement. The two roles have no superuser, inheritance or bypass privileges.
DO $owners$
DECLARE
  a uuid := '00000000-0000-4000-a000-000000000001';
  b uuid := '00000000-0000-4000-a000-000000000002';
  other uuid := '00000000-0000-4000-a000-000000000003';
  t text;
  cols text;
  vals text;
  insert_row text;
  n integer;
  checked integer := 0;
BEGIN
  FOR t IN SELECT c.table_name FROM information_schema.columns c
           WHERE c.table_schema = 'public' AND c.column_name = 'user_id' ORDER BY c.table_name
  LOOP
    checked := checked + 1;
    -- Fill mandatory fields with inert text and integers. All defaulted columns use their real defaults.
    SELECT string_agg(format(', %I', column_name), '' ORDER BY ordinal_position),
           string_agg(CASE data_type WHEN 'text' THEN ', ''fixture''' WHEN 'integer' THEN ', 1'
                      ELSE ', NULL' END, '' ORDER BY ordinal_position)
      INTO cols, vals
      FROM information_schema.columns
      WHERE table_schema = 'public' AND table_name = t AND column_name <> 'user_id'
        AND is_nullable = 'NO' AND column_default IS NULL;
    insert_row := format('INSERT INTO public.%I (user_id%s) VALUES ($1%s)', t, cols, vals);
    SET LOCAL ROLE authenticated;
    ASSERT row_security_active(format('public.%I', t)::regclass), 'RLS disabled on ' || t;
    ASSERT NOT has_table_privilege(t, 'TRUNCATE'), 'Unexpected truncate grant on ' || t;
    PERFORM set_config('request.jwt.claim.sub', a::text, true);
    EXECUTE insert_row USING a;
    EXECUTE format('UPDATE public.%I SET user_id = user_id WHERE user_id = $1', t) USING a;
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 1, 'Owner update failed on ' || t;
    BEGIN
      EXECUTE insert_row USING other;
      RAISE EXCEPTION 'Foreign insert succeeded on %', t;
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    BEGIN
      EXECUTE format('UPDATE public.%I SET user_id = $1', t) USING other;
      RAISE EXCEPTION 'Owner reassignment succeeded on %', t;
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    PERFORM set_config('request.jwt.claim.sub', b::text, true);
    EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
    ASSERT n = 0, 'Foreign read succeeded on ' || t;
    EXECUTE insert_row USING b;
    EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
    ASSERT n = 1, 'Owner read failed on ' || t;
    EXECUTE format('UPDATE public.%I SET user_id = $1 WHERE user_id = $2', t) USING b, a;
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 0, 'Foreign update succeeded on ' || t;
    EXECUTE format('DELETE FROM public.%I WHERE user_id = $1', t) USING a;
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 0, 'Foreign delete succeeded on ' || t;
    EXECUTE format('DELETE FROM public.%I', t);
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 1, 'Owner delete failed on ' || t;

    RESET ROLE;
    SET LOCAL ROLE anon;
    PERFORM set_config('request.jwt.claim.sub', '', true);
    ASSERT auth.uid() IS NULL;
    EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
    ASSERT n = 0, 'Anonymous read succeeded on ' || t;
    ASSERT NOT has_table_privilege(t, 'TRUNCATE'), 'Anonymous truncate grant on ' || t;
    EXECUTE format('UPDATE public.%I SET user_id = $1', t) USING other;
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 0, 'Anonymous update succeeded on ' || t;
    EXECUTE format('DELETE FROM public.%I', t);
    GET DIAGNOSTICS n = ROW_COUNT;
    ASSERT n = 0, 'Anonymous delete succeeded on ' || t;
    BEGIN
      EXECUTE insert_row USING other;
      RAISE EXCEPTION 'Anonymous write succeeded on %', t;
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;
    RESET ROLE;
    EXECUTE format('SELECT count(*) FROM public.%I WHERE user_id = $1', t) INTO n USING a;
    ASSERT n = 1, 'Original row was lost on ' || t;
  END LOOP;
  ASSERT checked = 11, 'Unexpected owner table coverage';
  DELETE FROM auth.users WHERE id = a;
  FOR t IN SELECT c.table_name FROM information_schema.columns c
           WHERE c.table_schema = 'public' AND c.column_name = 'user_id'
  LOOP
    EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
    ASSERT n = 0, 'Cascade failed on ' || t;
  END LOOP;
END $owners$;
SELECT '11 owner tables passed both identity and anonymous checks';

INSERT INTO workflow_registry (workflow_id,track_num,title,trigger_kind,target_context,sarvam_pipeline,ux_behavior,ui_archetype)
  VALUES ('fixture',1,'sample','sample','sample','sample','sample','sample');
INSERT INTO skydive_idea_clusters (cluster_id,domain,persona) VALUES (1,'sample','sample');
INSERT INTO touchless_scenario_clusters (cluster_id,touchless_domain,context_persona) VALUES (1,'sample','sample');
INSERT INTO basic_voice_action_clusters (cluster_id,family_id,family_name,sub_category) VALUES (1,1,'sample','sample');
INSERT INTO omni_feature_clusters (cluster_id,domain_id,domain_name,cluster_name) VALUES (1,1,'sample','sample');
DO $catalogs$
DECLARE role_name text; t text; n integer;
BEGIN
  FOREACH role_name IN ARRAY ARRAY['anon','authenticated'] LOOP
    EXECUTE format('SET LOCAL ROLE %I', role_name);
    FOREACH t IN ARRAY ARRAY['workflow_registry','skydive_idea_clusters','touchless_scenario_clusters',
                             'basic_voice_action_clusters','omni_feature_clusters'] LOOP
      ASSERT row_security_active(t::regclass), 'Missing catalog RLS on ' || t;
      EXECUTE format('SELECT count(*) FROM public.%I', t) INTO n;
      ASSERT n = 1, 'Missing catalog read on ' || t;
      ASSERT NOT has_table_privilege(t, 'INSERT,UPDATE,DELETE,TRUNCATE'), 'Unexpected write grant on ' || t;
      BEGIN
        EXECUTE format('DELETE FROM public.%I', t);
        RAISE EXCEPTION 'Catalog delete allowed on %', t;
      EXCEPTION WHEN insufficient_privilege THEN NULL;
      END;
    END LOOP;
    RESET ROLE;
  END LOOP;
END $catalogs$;
SELECT '5 catalogs passed read-only checks for both API roles';
ROLLBACK;
