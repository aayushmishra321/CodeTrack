# Database design

Schema: `backend/src/main/resources/db/migration/V1__core_schema.sql` (Flyway); V2 widens a daily-challenge column; V3 (Phase 5) adds the reference solution, limits and input format to `problem_statements`, `explanation` to `test_cases`, and `tests_passed`/`tests_total`/`detail` to `submissions`. Timestamps are `timestamptz`.

Design decisions that matter
* **Progress is keyed by `(user_id, problem_id)`**, never by company, so solving Two Sum once marks it solved on all 111 companies that list it. A CHECK forbids SOLVED/MASTERED without `solved_at`.
* **`company_problem_periods`** keeps one row per (company, problem, source CSV) with the frequency exactly as published; nothing is recalculated. FK to `company_problems` keeps both consistent.
* **Dedupe keys:** `problems.url_normalized`, `companies.source_folder`, `topics.name`.
* **Judge-verified vs self-reported:** `submissions.judge_verified` (CHECK: manual statuses can never be verified) and `user_problem_progress.solved_externally`, so the leaderboard can separate them.
* **One import at a time:** partial unique index on `dataset_imports(status) WHERE status='RUNNING'`.
* `problem_statements` / `test_cases` hold ONLY original or licensed content; empty by default.

```mermaid
erDiagram
  users ||--o{ user_roles : has
  roles ||--o{ user_roles : grants
  users ||--|| user_preferences : has
  companies ||--o{ company_problems : lists
  problems ||--o{ company_problems : "listed by"
  company_problems ||--o{ company_problem_periods : "per CSV period"
  problems ||--o{ problem_topics : tagged
  topics ||--o{ problem_topics : tags
  users ||--o{ user_problem_progress : tracks
  problems ||--o{ user_problem_progress : "tracked in"
  users ||--o{ submissions : makes
  problems ||--o{ submissions : "for"
  problems ||--o| problem_statements : "native content"
  problems ||--o{ test_cases : validates
  users ||--o{ bookmarks : saves
  users ||--o{ collections : owns
  collections ||--o{ collection_problems : contains
  users ||--o{ notes : writes
  users ||--o{ study_plans : owns
  study_plans ||--o{ study_plan_tasks : schedules
  users ||--o{ revision_schedules : reviews
  users ||--o{ daily_challenges : receives
  mock_assessments ||--o{ assessment_problems : includes
  mock_assessments ||--o{ assessment_attempts : attempted
  users ||--o{ assessment_attempts : takes
  users ||--o{ user_activity : logs
  achievements ||--o{ user_achievements : earned
  users ||--o{ ai_conversations : has
  dataset_imports ||--o{ dataset_import_files : accounts
  dataset_imports ||--o{ import_errors : records
```
