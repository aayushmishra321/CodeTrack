-- Spaced-repetition quiz on the Study Library's interview questions. The cards themselves are static files in the
-- frontend; only each learner's schedule is stored, keyed by a hash of (note address, question).
CREATE TABLE library_card_progress (
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  card_id VARCHAR(12) NOT NULL,
  note_href VARCHAR(200) NOT NULL,
  due_at TIMESTAMPTZ NOT NULL,
  interval_days INT NOT NULL DEFAULT 1,
  review_count INT NOT NULL DEFAULT 0,
  lapses INT NOT NULL DEFAULT 0,
  last_reviewed_at TIMESTAMPTZ,
  PRIMARY KEY (user_id, card_id)
);
CREATE INDEX ix_lcp_user_due ON library_card_progress(user_id, due_at);
