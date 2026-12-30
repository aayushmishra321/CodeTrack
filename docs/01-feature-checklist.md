# Feature checklist

Legend: **DONE** = implemented and tested. **PARTIAL** = some of it. **TODO** = not started (phase in brackets, see `04-roadmap.md`).
Nothing here is marked done unless a test or a live run covers it.

| # | Area | Status | Notes |
|---|---|---|---|
| 2 | Dataset import: all 470 companies / 2,350 CSVs / 34,192 rows, dedupe by normalised URL, many-to-many, per-period frequency, quoted CSV, optional Topics column | **DONE** | verified against an independent raw count (`RealDatasetIT`) |
| 2 | Idempotent import, full + incremental (SHA-256), scheduled sync, admin trigger, history, errors, coverage report, provenance, licence check | **DONE** | admin endpoints exist; no way to log in as admin until Phase 2 |
| 2 | Acceptance-rate validation | **DONE** | found NOT a percentage; stored raw, never displayed |
| 22 | Full PostgreSQL schema (all 33 listed tables + extras) via Flyway | **DONE** | tables for later phases exist but are unused so far |
| 24 | REST: auth, users, companies, problems, topics, progress, bookmarks, admin/imports, dataset + OpenAPI + problem+json errors | **DONE** | all endpoint groups exist (OpenAPI at `/swagger-ui.html`) |
| 26 | JUnit/Testcontainers/CSV regression/auth-boundary tests; Vitest component tests; Playwright e2e + axe | **DONE** | 139 backend (40 unit + 99 integration, incl. 13 Auth0 flow tests against a fake Auth0: real-dataset import, scripted sandbox fake, fake Gemini, Redis cache), 30 Vitest, 39 Playwright (desktop + mobile, axe light/dark; full run on the Phase 6 build, then a 6-test subset through the Phase 7 nginx stack incl. a real judged submission) |
| 27 | Dockerfiles (backend, frontend), compose (dev + production stack with nginx and Redis), health checks, GitHub Actions CI, Jenkinsfile, backup/restore scripts | **DONE** (P7) | production stack built and exercised locally; nothing deployed to a cloud; see docs/05-deployment.md |
| 20 | Auth: register, login, logout, rotating refresh tokens + reuse detection, email verify, forgot/reset, change password, account deletion, roles, bootstrap admin, login rate limit, bcrypt | **DONE** | **emails are NOT sent**: no SMTP configured, `DevMailer` only logs/keeps them (needs your SMTP details). Rate limiter is in-memory (Redis in P7) |
| 4-5 | Frontend shell, 17-item sidebar, themes (light/dark/system), command palette, Overview dashboard (real data; unmeasurable stats say why) | **DONE** | every section is built now (the nav still supports a disabled "Soon" state); Playwright + axe (WCAG 2.1 AA, light+dark) + mobile layout checks |
| 6-8 | Problem Bank, company pages (period tabs, difficulty/topic breakdown, random pick), topic pages; URL-synced multi-select filters, bulk actions, favourites | **DONE** | no topic roadmap/pattern content (no source data; will not be invented); company-specific study plans [P4] |
| 17 | Bookmarks (single/bulk/filter) | **DONE** | collections and notes: see 16-17 |
| 20 | Profile + preferences (name, avatar URL, language, goal, time zone, interview date, privacy, notifications, theme, skill level) | **DONE** | avatar is an https URL; file upload not built |
| 10 | Progress tracking: 5 statuses, attempts, time, language, confidence, complexity, hints, bulk update; synced across all company/topic/problem lists; filters + company progress; sort by progress | **DONE** | saved solutions/notes/revision dates arrive with P4/P5 |
| 9 | Coding workspace (Monaco), drafts, native mode, execution (Judge0) | **DONE** | Monaco bundled locally; Java/Python/C++/JavaScript; drafts per user+problem+language; run / run-samples / submit; Judge0 in compose (`--profile judge0`) with no network and limits; isolation checked live (network, infinite loop, memory hog, fork bomb, output flood, big file write); **8 native problems with original statements**; every other problem is an unjudged scratchpad; **limits are approximate on cgroup v2** (see README) |
| 11-14 | Study plans (generated from a company list / topics / difficulty, by skill level and interview date, missed-day reschedule), daily challenge, spaced repetition (revision center), mock assessments (external mode, timer, self-reported results) | **DONE** | plans/dailies/mocks use only imported data; **mock scores are self-reported, never auto-graded**; no built-in plan templates (no source to base them on); no email reminders (no SMTP) |
| 15 | AI mentor (Gemini, server-side key) | **DONE** (P6) | built, tested with a fake model and verified once against real Gemini (`gemini-flash-lite-latest`) |
| 16-17 | Submissions page (judged submissions + activity log), collections, notes, snippets, patterns, mistake journal | **DONE** | judged submissions (native problems only) are labelled Verified; the activity log below them stays self-reported; notes are plain text, Markdown is not rendered |
| 18 | Analytics (totals, per-difficulty/topic/company, weekly trend, weak topics, confidence, languages, revision, mocks) | **DONE** | computed from your own rows only; no predictions or peer comparison; "weak topic" definition is shown on the page |
| 19 | Gamification, XP, achievements, leaderboard | **DONE** (P6) | XP only from judge-verified solves; leaderboard opt-in |
| 21 | Admin dashboard UI, audit logs, user management | **DONE** (P6) | every admin mutation audited |
| 28 | Full README with ER + architecture diagrams | **DONE** | README, docs/02-database.md (ER), docs/03-architecture.md, docs/05-deployment.md, docs/06-backup-restore.md |
| 27 | Sign in with Google via Auth0 (Universal Login, backend PKCE flow, linking, logout) | **DONE** (fake-Auth0 tests; real tenant round trip not exercised) | see `docs/07-auth0-google-login.md` |
