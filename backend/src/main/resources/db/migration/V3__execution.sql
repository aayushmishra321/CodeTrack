-- Phase 5: code execution + native practice.
ALTER TABLE problem_statements
  ADD COLUMN reference_language VARCHAR(16),          -- reference solution used only to validate the tests; never sent to clients
  ADD COLUMN reference_code TEXT,
  ADD COLUMN input_format_md TEXT NOT NULL DEFAULT '',
  ADD COLUMN time_limit_ms INT NOT NULL DEFAULT 2000 CHECK (time_limit_ms BETWEEN 100 AND 10000),
  ADD COLUMN memory_limit_kb INT NOT NULL DEFAULT 262144 CHECK (memory_limit_kb BETWEEN 16384 AND 524288);

ALTER TABLE submissions
  ADD COLUMN tests_passed INT,
  ADD COLUMN tests_total INT,
  ADD COLUMN detail TEXT;                              -- compiler/runtime message for the first failing test (never a hidden test's data)

ALTER TABLE test_cases ADD COLUMN explanation TEXT;
