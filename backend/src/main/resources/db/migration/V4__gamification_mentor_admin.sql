-- Phase 6: gamification, AI mentor, admin.
-- XP comes ONLY from judge-verified activity (user_activity.xp > 0) and from achievement rewards, never from self-reported progress.
CREATE INDEX ix_activity_time ON user_activity(occurred_at) WHERE xp > 0;
CREATE INDEX ix_audit_actor ON audit_logs(actor_user_id, created_at DESC);

INSERT INTO achievements(code, name, description, xp_reward) VALUES
  ('FIRST_VERIFIED', 'First verified solve',  'Get your first submission accepted by the judge on a native problem.', 10),
  ('FIRST_TRY',      'First try',             'Have a problem accepted on your very first judged submission for it.', 15),
  ('VERIFIED_5',     'Five verified',         'Get five different native problems accepted by the judge.', 25),
  ('POLYGLOT',       'Polyglot',              'Get accepted solutions in three different languages.', 20),
  ('ALL_NATIVE',     'Clean sweep',           'Solve every native problem currently available, verified by the judge.', 100),
  ('STREAK_7',       'Seven-day streak',      'Record practice activity on seven days in a row (self-reported activity counts; no XP).', 0),
  ('REVISION_10',    'Reviewer',              'Complete ten spaced-repetition reviews (self-assessed; no XP).', 0);
