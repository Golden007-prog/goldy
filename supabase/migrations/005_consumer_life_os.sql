-- Goldy v3.0 Consumer Life OS Migration (005_consumer_life_os.sql)
-- Adds personalized onboarding profiles, books, adaptive forgiving gym + upcoming events,
-- smart money impulse guard + offline/online offer reminders, curated skill roadmaps,
-- focus/screentime + role-model next actions, family circle + WhatsApp greeting scheduler,
-- Buffer-style social content queue, and 10,800+ Bixby/Skydive idea clusters.

-- 1. User Onboarding Profiles
CREATE TABLE IF NOT EXISTS public.user_onboarding_profiles (
  user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  email TEXT DEFAULT '',
  full_name TEXT NOT NULL,
  gender TEXT NOT NULL DEFAULT 'Prefer not to say',
  birth_date TEXT NOT NULL DEFAULT '2000-01-01',
  age_years INT DEFAULT 26,
  preferred_locale TEXT NOT NULL DEFAULT 'en-IN',
  role_ambition TEXT NOT NULL DEFAULT 'Working Professional',
  schedule_style TEXT NOT NULL DEFAULT 'flexible',
  wake_time TEXT NOT NULL DEFAULT '07:00',
  sleep_time TEXT NOT NULL DEFAULT '23:00',
  hands_free_mode TEXT NOT NULL DEFAULT 'everyday',
  monthly_savings_goal_inr INT NOT NULL DEFAULT 5000,
  workout_days_target INT NOT NULL DEFAULT 4,
  onboarding_completed BOOLEAN NOT NULL DEFAULT TRUE,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.user_onboarding_profiles ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "profiles_owner_all" ON public.user_onboarding_profiles;
CREATE POLICY "profiles_owner_all" ON public.user_onboarding_profiles
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_onboarding_profiles TO anon, authenticated, service_role;

-- 2. Books & Reading Memory
CREATE TABLE IF NOT EXISTS public.user_books (
  book_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  title TEXT NOT NULL,
  author TEXT NOT NULL DEFAULT '',
  current_page INT NOT NULL DEFAULT 0,
  total_pages INT NOT NULL DEFAULT 250,
  key_takeaway TEXT NOT NULL DEFAULT '',
  reminder_time TEXT NOT NULL DEFAULT '21:30',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.user_books ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "books_owner_all" ON public.user_books;
CREATE POLICY "books_owner_all" ON public.user_books
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.user_books TO anon, authenticated, service_role;

-- 3. Adaptive Forgiving Gym State & Upcoming Life Events
CREATE TABLE IF NOT EXISTS public.gym_flexible_state (
  user_id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
  current_split_index INT NOT NULL DEFAULT 0,
  completed_this_week INT NOT NULL DEFAULT 0,
  weekly_target INT NOT NULL DEFAULT 4,
  last_workout_label TEXT NOT NULL DEFAULT '',
  missed_days_adapted INT NOT NULL DEFAULT 0,
  preferred_duration_min INT NOT NULL DEFAULT 35,
  ai_adapted_plan TEXT NOT NULL DEFAULT '',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.gym_flexible_state ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "gym_state_owner_all" ON public.gym_flexible_state;
CREATE POLICY "gym_state_owner_all" ON public.gym_flexible_state
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.gym_flexible_state TO anon, authenticated, service_role;

CREATE TABLE IF NOT EXISTS public.upcoming_life_events (
  event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  title TEXT NOT NULL,
  event_date TEXT NOT NULL,
  event_type TEXT NOT NULL DEFAULT 'fitness',
  gym_adjustment_note TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.upcoming_life_events ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "events_owner_all" ON public.upcoming_life_events;
CREATE POLICY "events_owner_all" ON public.upcoming_life_events
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.upcoming_life_events TO anon, authenticated, service_role;

-- 4. Save More Money & Price Offer Reminders
CREATE TABLE IF NOT EXISTS public.money_watchlist_offers (
  offer_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  item_name TEXT NOT NULL,
  online_price_inr INT NOT NULL,
  target_price_inr INT NOT NULL,
  best_channel_verdict TEXT NOT NULL DEFAULT '',
  offline_market_note TEXT NOT NULL DEFAULT '',
  reminder_active BOOLEAN NOT NULL DEFAULT TRUE,
  saved_from_impulse BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.money_watchlist_offers ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "money_owner_all" ON public.money_watchlist_offers;
CREATE POLICY "money_owner_all" ON public.money_watchlist_offers
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.money_watchlist_offers TO anon, authenticated, service_role;

-- 5. Skill Roadmaps & Progress Items
CREATE TABLE IF NOT EXISTS public.skill_progress_items (
  item_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  skill_track TEXT NOT NULL,
  module_title TEXT NOT NULL,
  resource_url TEXT NOT NULL,
  completed BOOLEAN NOT NULL DEFAULT FALSE,
  reminder_time TEXT NOT NULL DEFAULT '19:30',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.skill_progress_items ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "skills_owner_all" ON public.skill_progress_items;
CREATE POLICY "skills_owner_all" ON public.skill_progress_items
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.skill_progress_items TO anon, authenticated, service_role;

-- 6. Focus Daily Work Tasks & Screen-Time Saved
CREATE TABLE IF NOT EXISTS public.focus_daily_tasks (
  task_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  title TEXT NOT NULL,
  role_category TEXT NOT NULL DEFAULT '',
  estimated_mins INT NOT NULL DEFAULT 25,
  is_done BOOLEAN NOT NULL DEFAULT FALSE,
  saved_screentime_mins INT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.focus_daily_tasks ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "focus_owner_all" ON public.focus_daily_tasks;
CREATE POLICY "focus_owner_all" ON public.focus_daily_tasks
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.focus_daily_tasks TO anon, authenticated, service_role;

-- 7. Family Circle Contacts & Scheduled WhatsApp Greetings
CREATE TABLE IF NOT EXISTS public.family_circle_contacts (
  contact_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  name TEXT NOT NULL,
  relation TEXT NOT NULL,
  phone TEXT NOT NULL,
  preferred_locale TEXT NOT NULL DEFAULT 'hi-IN',
  birthday_mmdd TEXT NOT NULL DEFAULT '',
  last_called_note TEXT NOT NULL DEFAULT '4 days ago',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.family_circle_contacts ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "family_owner_all" ON public.family_circle_contacts;
CREATE POLICY "family_owner_all" ON public.family_circle_contacts
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.family_circle_contacts TO anon, authenticated, service_role;

CREATE TABLE IF NOT EXISTS public.scheduled_family_greetings (
  greeting_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  contact_name TEXT NOT NULL,
  phone TEXT NOT NULL,
  occasion TEXT NOT NULL DEFAULT 'Check-in',
  message_text TEXT NOT NULL,
  scheduled_label TEXT NOT NULL,
  sent BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.scheduled_family_greetings ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "greetings_owner_all" ON public.scheduled_family_greetings;
CREATE POLICY "greetings_owner_all" ON public.scheduled_family_greetings
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.scheduled_family_greetings TO anon, authenticated, service_role;

-- 8. Buffer-Style Social Content Queue
CREATE TABLE IF NOT EXISTS public.social_buffer_posts (
  post_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id UUID NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  platforms TEXT NOT NULL,
  raw_idea TEXT NOT NULL DEFAULT '',
  polished_content TEXT NOT NULL,
  scheduled_slot TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'scheduled',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE public.social_buffer_posts ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "social_owner_all" ON public.social_buffer_posts;
CREATE POLICY "social_owner_all" ON public.social_buffer_posts
  FOR ALL USING (auth.uid() = user_id) WITH CHECK (auth.uid() = user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON public.social_buffer_posts TO anon, authenticated, service_role;

-- 9. 10,800+ Bixby & Skydive Idea Clusters (Read-Only Public Catalog)
CREATE TABLE IF NOT EXISTS public.skydive_idea_clusters (
  cluster_id INT PRIMARY KEY,
  domain TEXT NOT NULL,
  persona TEXT NOT NULL,
  is_exception_persona BOOLEAN NOT NULL DEFAULT FALSE,
  idea_count INT NOT NULL DEFAULT 100,
  flagship_json JSONB NOT NULL DEFAULT '[]'::jsonb,
  sample_ideas JSONB NOT NULL DEFAULT '[]'::jsonb
);
ALTER TABLE public.skydive_idea_clusters ENABLE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS "idea_clusters_read_all" ON public.skydive_idea_clusters;
CREATE POLICY "idea_clusters_read_all" ON public.skydive_idea_clusters
  FOR SELECT USING (true);
GRANT SELECT ON public.skydive_idea_clusters TO anon, authenticated, service_role;
GRANT INSERT, UPDATE, DELETE ON public.skydive_idea_clusters TO service_role;
