-- CodeTrack core schema. All timestamps are timestamptz (stored UTC).
-- Progress is keyed by (user, problem), never by company, so a solve is visible everywhere that problem appears.

-- ===== identity =====
CREATE TABLE roles (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name VARCHAR(32) NOT NULL UNIQUE
);
INSERT INTO roles(name) VALUES ('USER'), ('ADMIN');

CREATE TABLE users (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  email VARCHAR(254) NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  display_name VARCHAR(80) NOT NULL,
  avatar_url VARCHAR(500),
  email_verified BOOLEAN NOT NULL DEFAULT FALSE,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_users_email_lower ON users (lower(email));

CREATE TABLE user_roles (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  role_id BIGINT NOT NULL REFERENCES roles(id),
  PRIMARY KEY (user_id, role_id)
);

CREATE TABLE user_preferences (
  user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  preferred_language VARCHAR(16) NOT NULL DEFAULT 'java',
  daily_goal SMALLINT NOT NULL DEFAULT 2 CHECK (daily_goal BETWEEN 1 AND 50),
  time_zone VARCHAR(64) NOT NULL DEFAULT 'UTC',
  interview_date DATE,
  profile_public BOOLEAN NOT NULL DEFAULT FALSE,
  leaderboard_opt_in BOOLEAN NOT NULL DEFAULT FALSE,
  theme VARCHAR(8) NOT NULL DEFAULT 'system',
  notify_email BOOLEAN NOT NULL DEFAULT FALSE,
  notify_daily_challenge BOOLEAN NOT NULL DEFAULT FALSE,
  skill_level VARCHAR(16) NOT NULL DEFAULT 'BEGINNER',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE auth_tokens (  -- email verification, password reset, refresh tokens (hash only)
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  kind VARCHAR(24) NOT NULL CHECK (kind IN ('EMAIL_VERIFY','PASSWORD_RESET','REFRESH')),
  token_hash CHAR(64) NOT NULL UNIQUE,
  expires_at TIMESTAMPTZ NOT NULL,
  used_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_auth_tokens_user ON auth_tokens(user_id, kind);

-- ===== catalog (imported dataset) =====
CREATE TABLE companies (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name VARCHAR(200) NOT NULL,                 -- original folder name, verbatim
  slug VARCHAR(200) NOT NULL UNIQUE,
  source_folder VARCHAR(200) NOT NULL UNIQUE, -- provenance
  logo_url VARCHAR(500),                      -- only authorised assets; NULL => initials
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE problems (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  slug VARCHAR(255) NOT NULL UNIQUE,
  url_normalized VARCHAR(500) NOT NULL UNIQUE,  -- dedupe key
  source_url VARCHAR(500) NOT NULL,             -- original link as first seen
  title VARCHAR(500) NOT NULL,
  difficulty VARCHAR(8) NOT NULL CHECK (difficulty IN ('EASY','MEDIUM','HARD')),
  has_native_content BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_problems_difficulty ON problems(difficulty);
CREATE INDEX ix_problems_title_lower ON problems(lower(title));

CREATE TABLE topics (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name VARCHAR(120) NOT NULL UNIQUE,
  slug VARCHAR(120) NOT NULL UNIQUE
);

CREATE TABLE problem_topics (
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  topic_id BIGINT NOT NULL REFERENCES topics(id) ON DELETE CASCADE,
  PRIMARY KEY (problem_id, topic_id)
);
CREATE INDEX ix_problem_topics_topic ON problem_topics(topic_id);

CREATE TABLE company_problems (
  company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  PRIMARY KEY (company_id, problem_id)
);
CREATE INDEX ix_company_problems_problem ON company_problems(problem_id);

-- one row per (company, problem, source CSV period); frequency/acceptance are kept exactly as published
CREATE TABLE company_problem_periods (
  company_id BIGINT NOT NULL,
  problem_id BIGINT NOT NULL,
  period VARCHAR(20) NOT NULL CHECK (period IN ('THIRTY_DAYS','THREE_MONTHS','SIX_MONTHS','MORE_THAN_SIX_MONTHS','ALL')),
  frequency_score NUMERIC(6,2) NOT NULL,       -- relative score, NOT an occurrence count
  acceptance_raw DOUBLE PRECISION,             -- unvalidated; never displayed as a percentage
  PRIMARY KEY (company_id, problem_id, period),
  FOREIGN KEY (company_id, problem_id) REFERENCES company_problems(company_id, problem_id) ON DELETE CASCADE
);
CREATE INDEX ix_cpp_company_period_freq ON company_problem_periods(company_id, period, frequency_score DESC);
CREATE INDEX ix_cpp_problem ON company_problem_periods(problem_id);

-- ===== dataset import bookkeeping =====
CREATE TABLE dataset_imports (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  mode VARCHAR(12) NOT NULL CHECK (mode IN ('FULL','INCREMENTAL')),
  triggered_by VARCHAR(12) NOT NULL CHECK (triggered_by IN ('ADMIN','SCHEDULED','CLI','TEST')),
  status VARCHAR(12) NOT NULL CHECK (status IN ('RUNNING','COMPLETED','FAILED')),
  source_location VARCHAR(500) NOT NULL,
  source_commit VARCHAR(64),
  source_commit_date TIMESTAMPTZ,
  source_stated_as_of VARCHAR(120),
  source_license VARCHAR(200),
  started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  finished_at TIMESTAMPTZ,
  companies_found INT NOT NULL DEFAULT 0,
  files_found INT NOT NULL DEFAULT 0,
  files_imported INT NOT NULL DEFAULT 0,
  files_unchanged INT NOT NULL DEFAULT 0,
  rows_read INT NOT NULL DEFAULT 0,
  rows_imported INT NOT NULL DEFAULT 0,
  rows_skipped INT NOT NULL DEFAULT 0,
  problems_created INT NOT NULL DEFAULT 0,
  failure_message TEXT
);
CREATE INDEX ix_dataset_imports_started ON dataset_imports(started_at DESC);
-- at most one import may be RUNNING at any time (also guards multi-instance deployments)
CREATE UNIQUE INDEX ux_dataset_imports_single_running ON dataset_imports(status) WHERE status = 'RUNNING';

CREATE TABLE dataset_import_files (  -- every source file is accounted for in every run
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  import_id BIGINT NOT NULL REFERENCES dataset_imports(id) ON DELETE CASCADE,
  company_folder VARCHAR(200) NOT NULL,
  file_name VARCHAR(200) NOT NULL,
  period VARCHAR(20),
  sha256 CHAR(64) NOT NULL,
  rows_read INT NOT NULL DEFAULT 0,
  rows_imported INT NOT NULL DEFAULT 0,
  rows_skipped INT NOT NULL DEFAULT 0,
  outcome VARCHAR(12) NOT NULL CHECK (outcome IN ('IMPORTED','UNCHANGED','REJECTED')),
  UNIQUE (import_id, company_folder, file_name)
);
CREATE INDEX ix_dif_lookup ON dataset_import_files(company_folder, file_name, id DESC);

CREATE TABLE import_errors (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  import_id BIGINT NOT NULL REFERENCES dataset_imports(id) ON DELETE CASCADE,
  company_folder VARCHAR(200),
  file_name VARCHAR(200),
  line_number INT,
  severity VARCHAR(8) NOT NULL DEFAULT 'ERROR' CHECK (severity IN ('ERROR','WARNING')), -- ERROR: record skipped; WARNING: record kept
  code VARCHAR(40) NOT NULL,
  message VARCHAR(1000) NOT NULL,
  raw_row TEXT
);
CREATE INDEX ix_import_errors_import ON import_errors(import_id);

-- ===== native practice content (only original / licensed material) =====
CREATE TABLE problem_statements (
  problem_id BIGINT PRIMARY KEY REFERENCES problems(id) ON DELETE CASCADE,
  statement_md TEXT NOT NULL,
  starter_code JSONB NOT NULL DEFAULT '{}',
  content_license VARCHAR(200) NOT NULL,
  author VARCHAR(200),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE test_cases (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  position INT NOT NULL,
  input TEXT NOT NULL,
  expected_output TEXT NOT NULL,
  hidden BOOLEAN NOT NULL DEFAULT TRUE,
  validated BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE (problem_id, position)
);

-- ===== per-user practice state =====
CREATE TABLE user_problem_progress (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  status VARCHAR(16) NOT NULL DEFAULT 'NOT_STARTED'
    CHECK (status IN ('NOT_STARTED','ATTEMPTED','SOLVED','NEEDS_REVISION','MASTERED')),
  attempt_count INT NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
  first_attempted_at TIMESTAMPTZ,
  last_attempted_at TIMESTAMPTZ,
  solved_at TIMESTAMPTZ,
  time_spent_seconds INT NOT NULL DEFAULT 0 CHECK (time_spent_seconds >= 0),
  language VARCHAR(16),
  confidence SMALLINT CHECK (confidence BETWEEN 1 AND 5),
  revision_due_at TIMESTAMPTZ,
  time_complexity VARCHAR(40),
  space_complexity VARCHAR(40),
  used_hints BOOLEAN NOT NULL DEFAULT FALSE,
  solved_externally BOOLEAN NOT NULL DEFAULT TRUE,  -- TRUE = self-reported; FALSE = judge-verified
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, problem_id),
  CHECK (status NOT IN ('SOLVED','MASTERED') OR solved_at IS NOT NULL)
);
CREATE INDEX ix_upp_user_status ON user_problem_progress(user_id, status);
CREATE INDEX ix_upp_user_due ON user_problem_progress(user_id, revision_due_at) WHERE revision_due_at IS NOT NULL;

CREATE TABLE code_drafts (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  language VARCHAR(16) NOT NULL,
  code TEXT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, problem_id, language)
);


CREATE TABLE mock_assessments (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  owner_id BIGINT REFERENCES users(id) ON DELETE CASCADE,  -- NULL => admin template
  title VARCHAR(200) NOT NULL,
  company_id BIGINT REFERENCES companies(id) ON DELETE SET NULL,
  duration_minutes INT NOT NULL CHECK (duration_minutes BETWEEN 5 AND 480),
  is_template BOOLEAN NOT NULL DEFAULT FALSE,
  config JSONB NOT NULL DEFAULT '{}',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE assessment_problems (
  assessment_id BIGINT NOT NULL REFERENCES mock_assessments(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  position INT NOT NULL,
  PRIMARY KEY (assessment_id, problem_id)
);

CREATE TABLE assessment_attempts (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  assessment_id BIGINT NOT NULL REFERENCES mock_assessments(id) ON DELETE CASCADE,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ends_at TIMESTAMPTZ NOT NULL,
  submitted_at TIMESTAMPTZ,
  status VARCHAR(12) NOT NULL DEFAULT 'IN_PROGRESS' CHECK (status IN ('IN_PROGRESS','SUBMITTED','EXPIRED')),
  results JSONB NOT NULL DEFAULT '{}'
);
CREATE INDEX ix_attempts_user ON assessment_attempts(user_id, started_at DESC);

CREATE TABLE submissions (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  language VARCHAR(16) NOT NULL,
  source_code TEXT NOT NULL,
  status VARCHAR(24) NOT NULL CHECK (status IN
    ('ACCEPTED','WRONG_ANSWER','COMPILATION_ERROR','RUNTIME_ERROR','TIME_LIMIT_EXCEEDED','MEMORY_LIMIT_EXCEEDED','MANUAL_SOLVED','MANUAL_ATTEMPTED')),
  judge_verified BOOLEAN NOT NULL DEFAULT FALSE,   -- only TRUE when run against validated test cases
  runtime_ms INT,
  memory_kb INT,
  approach_label VARCHAR(40),                      -- brute-force / better / optimal
  assessment_attempt_id BIGINT REFERENCES assessment_attempts(id) ON DELETE SET NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK (NOT judge_verified OR status NOT IN ('MANUAL_SOLVED','MANUAL_ATTEMPTED'))
);
CREATE INDEX ix_submissions_user_time ON submissions(user_id, created_at DESC);
CREATE INDEX ix_submissions_user_problem ON submissions(user_id, problem_id, created_at DESC);

-- ===== knowledge management =====
CREATE TABLE bookmarks (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, problem_id)
);

CREATE TABLE user_favorite_companies (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  company_id BIGINT NOT NULL REFERENCES companies(id) ON DELETE CASCADE,
  is_target BOOLEAN NOT NULL DEFAULT FALSE,
  PRIMARY KEY (user_id, company_id)
);

CREATE TABLE collections (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name VARCHAR(120) NOT NULL,
  description VARCHAR(500),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, name)
);
CREATE TABLE collection_problems (
  collection_id BIGINT NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  position INT NOT NULL DEFAULT 0,
  added_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (collection_id, problem_id)
);

CREATE TABLE notes (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT REFERENCES problems(id) ON DELETE SET NULL,
  company_id BIGINT REFERENCES companies(id) ON DELETE SET NULL,
  topic_id BIGINT REFERENCES topics(id) ON DELETE SET NULL,
  kind VARCHAR(12) NOT NULL DEFAULT 'NOTE' CHECK (kind IN ('NOTE','SNIPPET','PATTERN','MISTAKE')),
  title VARCHAR(200) NOT NULL,
  body_md TEXT NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_notes_user ON notes(user_id, updated_at DESC);
CREATE INDEX ix_notes_fts ON notes USING gin (to_tsvector('simple', title || ' ' || body_md));

-- ===== plans, revision, challenges =====
CREATE TABLE study_plans (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  owner_id BIGINT REFERENCES users(id) ON DELETE CASCADE,  -- NULL => built-in template
  name VARCHAR(160) NOT NULL,
  is_template BOOLEAN NOT NULL DEFAULT FALSE,
  company_id BIGINT REFERENCES companies(id) ON DELETE SET NULL,
  start_date DATE,
  interview_date DATE,
  skill_level VARCHAR(16),
  minutes_per_day INT,
  daily_questions INT,
  target_difficulty VARCHAR(8),
  preferred_topics BIGINT[] NOT NULL DEFAULT '{}',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE study_plan_tasks (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  plan_id BIGINT NOT NULL REFERENCES study_plans(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  scheduled_date DATE,                 -- NULL for templates (relative day in day_offset)
  day_offset INT,
  status VARCHAR(12) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','DONE','MISSED','RESCHEDULED')),
  completed_at TIMESTAMPTZ,
  UNIQUE (plan_id, problem_id)
);
CREATE INDEX ix_spt_plan_date ON study_plan_tasks(plan_id, scheduled_date);

CREATE TABLE revision_schedules (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT NOT NULL REFERENCES problems(id) ON DELETE CASCADE,
  due_at TIMESTAMPTZ NOT NULL,
  interval_days INT NOT NULL DEFAULT 1,
  review_count INT NOT NULL DEFAULT 0,
  last_reviewed_at TIMESTAMPTZ,
  reason VARCHAR(24) NOT NULL DEFAULT 'SOLVED' CHECK (reason IN ('SOLVED','FAILED','USED_HINTS','LOW_CONFIDENCE','MANUAL')),
  PRIMARY KEY (user_id, problem_id)
);
CREATE INDEX ix_rev_due ON revision_schedules(user_id, due_at);

CREATE TABLE daily_challenges (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  challenge_date DATE NOT NULL,   -- in the user's time zone
  problem_id BIGINT NOT NULL REFERENCES problems(id),
  reason VARCHAR(200),
  completed_at TIMESTAMPTZ,
  PRIMARY KEY (user_id, challenge_date)
);

-- ===== gamification / activity =====
CREATE TABLE user_activity (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  occurred_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  activity_date DATE NOT NULL,     -- user-local date, for heatmaps/streaks
  type VARCHAR(24) NOT NULL,
  problem_id BIGINT REFERENCES problems(id) ON DELETE SET NULL,
  xp INT NOT NULL DEFAULT 0 CHECK (xp >= 0),
  verified BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX ix_activity_user_date ON user_activity(user_id, activity_date);

CREATE TABLE achievements (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  code VARCHAR(48) NOT NULL UNIQUE,
  name VARCHAR(80) NOT NULL,
  description VARCHAR(300) NOT NULL,
  xp_reward INT NOT NULL DEFAULT 0
);
CREATE TABLE user_achievements (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  achievement_id BIGINT NOT NULL REFERENCES achievements(id) ON DELETE CASCADE,
  earned_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, achievement_id)
);

-- ===== AI, notifications, audit =====
CREATE TABLE ai_conversations (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  problem_id BIGINT REFERENCES problems(id) ON DELETE SET NULL,
  kind VARCHAR(16) NOT NULL CHECK (kind IN ('HINT','REVIEW','DRY_RUN','INTERVIEW','RECOMMEND','CHAT')),
  messages JSONB NOT NULL DEFAULT '[]',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_ai_conv_user ON ai_conversations(user_id, updated_at DESC);

CREATE TABLE ai_usage_daily (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  usage_date DATE NOT NULL,
  request_count INT NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, usage_date)
);

CREATE TABLE notifications (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  type VARCHAR(32) NOT NULL,
  title VARCHAR(200) NOT NULL,
  body VARCHAR(1000),
  read_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_notifications_user ON notifications(user_id, created_at DESC);

CREATE TABLE audit_logs (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  actor_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
  action VARCHAR(64) NOT NULL,
  entity_type VARCHAR(48),
  entity_id VARCHAR(64),
  details JSONB NOT NULL DEFAULT '{}',
  ip_address VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_created ON audit_logs(created_at DESC);
