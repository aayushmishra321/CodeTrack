# CodeTrack

Coding practice and interview-prep platform driven by the company-wise LeetCode lists in
[`aayushmishra321/leetcode-company-wise-problems`](https://github.com/aayushmishra321/leetcode-company-wise-problems) (kept as a separate repo).

> **Deploy:** Vercel (frontend) + Render (backend) are prepared in `render.yaml`, `frontend/vercel.json` and `docs/08-deploy-vercel-render.md` (not deployed).
>
> **Study Library:** `/library` serves 28 system-design chapters (synced from github.com/aayushmishra321/system-design-notes with `node frontend/scripts/sync-system-design-notes.mjs <clone>`; see `frontend/content/system-design`).
>
> **Status: all 7 phases are complete, plus Phase 8 (optional Sign in with Google via Auth0 — needs your own Auth0 tenant, see `docs/07-auth0-google-login.md`)** (data layer, catalog API, auth, progress tracking, web UI, study plans, daily challenge, revision, mock assessments, notes/collections, analytics, coding workspace with sandboxed execution, **AI mentor, XP/achievements/leaderboard, admin dashboard**). The mentor needs a `GEMINI_API_KEY` (verified against the real Gemini API on 2026-12-30); without a key it shows a "not configured" state. Phase 7 added the production stack (nginx, Redis cache, frontend image), a Jenkinsfile, backup/restore scripts and deployment docs; nothing has been deployed to a cloud and no cloud resources exist. **Progress you mark yourself is self-reported; only submissions judged on the 8 native problems in the workspace are verified.**
> See [docs/01-feature-checklist.md](docs/01-feature-checklist.md) for exactly what is and isn't done, and [docs/04-roadmap.md](docs/04-roadmap.md) for the plan.

## What works today
* Imports **all 470 companies, 2,350 CSVs, 34,192 rows -> 3,393 unique problems, 174 topics** (verified against an independent count).
* Idempotent full/incremental/scheduled/admin-triggered sync with per-file accounting, skipped-row log, provenance (commit, "as of" date) and a coverage check.
* Public catalog API (companies, per-company problems by time category, problem search with multi-select filters, topics) + OpenAPI.
* Accounts: register, login, rotating refresh tokens, email verification, password reset/change, account deletion, roles, profile/preferences.
* Progress per user and problem (not per company), so one solve shows everywhere; filters by progress/bookmark; company progress counts and sort; bookmarks; favourite/target companies.
* **Web app (Next.js):** sign-up/login, Overview dashboard, Problem Bank (multi-select filters kept in the URL, bulk status/bookmark actions, random pick), Companies and per-company pages (time-category tabs), DSA Topics, Bookmarks, Profile, Settings (goal, interview date, theme, delete account), command palette (Ctrl K), light/dark themes, responsive down to phone width.
* **Study plans** built from the imported lists (company, topics, difficulty, skill level, interview date; unsolved problems ranked by relative frequency, easy to hard), with missed-day rescheduling; a task is done when you mark the problem solved anywhere.
* **Daily challenge:** one stored pick per day from problems you have not solved (target/favourite companies first, difficulty from your skill level).
* **Revision Center:** spaced repetition (1-3 day first review, intervals grow to 180 days; Again/Hard/Good/Easy self-assessment). Flagging a problem "needs revision" makes it due immediately.
* **Mock assessments** (external mode): timed sets of real listed problems; you solve them on their original pages and report outcomes. Scores are self-reported and labelled that way.
* **Notes** (note / snippet / pattern / mistake journal, searchable), **collections**, **Submissions** page (activity log, never shown as verified), **Analytics** (own data only, no predictions).
* **Coding workspace (Phase 5):** Monaco editor (bundled locally, no CDN) in Java, Python, C++ and JavaScript, debounced **drafts** per problem and language, and three clearly separated run modes: *Run* on your own input (never stored, never verified), *Run samples* (visible tests only) and *Submit* (every validated test including hidden ones, stored, **judge-verified**). Code runs in **Judge0** in its own container: no network, per-run time/memory/output/process limits, a per-user rate limit and one job at a time per user. Hidden tests never leave the server; a hidden failure reveals only its position.
* **8 native problems** (Two Sum, Valid Parentheses, Maximum Subarray, Climbing Stairs, Contains Duplicate, Best Time to Buy and Sell Stock, Palindrome Number, Valid Anagram) with **original statements written for this project**. A test only counts once the stored reference solution reproduces its expected output inside the sandbox. Every other catalog problem opens as a **scratchpad** (run only, never judged). Verified solves flow into progress (`solvedExternally=false`), the Submissions page and the Overview accuracy figure.
* Honest by construction: stats you have no data for show "Not available" with the reason; frequency is labelled a relative score, never an interview count; problems link out to their original pages (no statements are copied).
* **AI mentor (Phase 6):** hints, code review, dry runs, interview practice and recommendations through Gemini, called only from the server (the key never reaches the browser). Advisory only: replies are labelled AI-generated, never touch submissions or progress, learner code is wrapped in a per-request random delimiter, prompts contain no name/email/ids, and there is a daily quota (refunded when the model fails) plus a per-minute limit. Conversations are private and deletable.
* **XP, achievements, leaderboard (Phase 6):** XP comes only from the first *judge-verified* accepted solve of a native problem (Easy 10 / Medium 20 / Hard 40) and from achievements; self-reported solves earn none. The leaderboard is opt-in (Settings) and shows display name, level and XP only.
* **Admin dashboard (Phase 6, `/admin`):** overview, user search with enable/disable and admin grant/revoke (cannot lock yourself or the last admin out), audit log, native-problem status and dataset imports. Every admin mutation is written to an append-only audit log without request bodies.
* Full PostgreSQL schema for the whole product (Flyway), deny-by-default security, 126 backend (40 unit + 86 integration, incl. Redis via Testcontainers) + 28 component + 39 browser (Playwright/axe accessibility, incl. the real sandbox) tests.
* **Emails are not actually sent** (no SMTP configured): verification/reset tokens go to an in-memory dev mailer only. Supply SMTP details to activate.

## Dataset findings you should know
Details in [docs/00-dataset-analysis.md](docs/00-dataset-analysis.md).
* **Acceptance Rate is not a percentage** (Two Sum = 0.0058) -> stored raw, never shown, acceptance sorting disabled.
* Frequency is a relative 5-100 score per file, not an interview count; the API calls it `frequencyScore`.
* **47 companies have empty CSVs**; they are imported and show 0 problems.
* Half the files have no `Topics` column; topics are the union across files that have it.
* **No LICENSE upstream** -> CSVs are never committed here; add a licence before public deployment.

## Run it locally
Prereqs: JDK 21 (Temurin), Maven 3.9, Docker. On Windows give `DATASET_DIR` as an **absolute** path (a `../..` path fails to bind in Spring).
```bash
git clone https://github.com/aayushmishra321/leetcode-company-wise-problems.git ../leetcode-company-wise-problems
cp .env.example .env            # set POSTGRES_PASSWORD, JWT_SECRET, ADMIN_EMAIL/ADMIN_PASSWORD (and POSTGRES_PORT if 5432 is taken)
docker compose up -d postgres
cd backend && mvn -DskipTests package
DB_URL="jdbc:postgresql://localhost:${POSTGRES_PORT:-5432}/codetrack?reWriteBatchedInserts=true" DB_PASSWORD=<your pw> \
JWT_SECRET="$(openssl rand -base64 48)" AUTH_COOKIE_SECURE=false ADMIN_EMAIL=you@example.com ADMIN_PASSWORD=<12+ chars> \
DATASET_DIR=../../leetcode-company-wise-problems DATASET_IMPORT_ON_STARTUP=true \
java -jar target/codetrack-backend-0.1.0-SNAPSHOT.jar          # first import takes about 1 minute
```
Code execution (optional; without it everything works except running code):
```bash
# .env: set JUDGE0_DB_PASSWORD, JUDGE0_SECRET_KEY_BASE, JUDGE0_AUTH_TOKEN (openssl rand -base64 32) and EXECUTION_ENABLED=true
docker compose --profile judge0 up -d          # first start downloads a ~2 GB image; needs a privileged container
# start the backend with EXECUTION_ENABLED=true JUDGE0_URL=http://localhost:2358 JUDGE0_AUTH_TOKEN=<same token>
```
At startup the 8 native problems are seeded and validated in the background (about 10 s); they appear in the workspace once validated.
Frontend (second terminal; Node 20+):
```bash
cd frontend && npm install
npm run dev                      # http://localhost:3000 ; /api/* is proxied to BACKEND_URL (default http://localhost:8080)
# production build:  npm run build && npm start
```
Register at `/register`. The access token lives in memory only; the refresh token is an HttpOnly cookie, so the browser must reach the API through the Next origin (the proxy does this).

Then: `curl localhost:8080/api/companies/google`, `curl "localhost:8080/api/companies/google/problems?period=THIRTY_DAYS"`, Swagger UI at `/swagger-ui.html`.
Everything in containers: `docker compose up --build` (mounts the dataset clone read-only).

### Production-style stack (nginx + frontend + backend + Redis)
```bash
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build      # add --profile judge0 for code execution
# http://localhost (NGINX_PORT); only nginx publishes a port
```
Deployment notes, AWS options and hardening: [docs/05-deployment.md](docs/05-deployment.md). Backups and restore: [docs/06-backup-restore.md](docs/06-backup-restore.md) (`scripts/backup-db.sh|ps1`, `scripts/restore-db.sh|ps1`). CI: `.github/workflows/ci.yml` and `Jenkinsfile`.

## Tests
```bash
cd backend
mvn test        # unit tests, no Docker
mvn verify      # + integration tests on Testcontainers Postgres (needs Docker); set DATASET_DIR to also run the real-dataset suite
```
Frontend (`cd frontend`):
```bash
npm test                 # Vitest component/unit tests
npm run typecheck && npm run lint
npm run build && npm start &   # e2e runs against a production build on :3000 with the backend on :8080 and the real dataset imported
npx playwright install chromium   # first time only
npm run e2e              # Playwright desktop + @mobile, including axe WCAG 2.1 AA checks in light and dark
```
Start the backend for e2e with `CODETRACK_AUTH_RATE_LIMIT_PER_MINUTE=1000`; at the default of 10/min per IP the auth rate limiter trips during the suite.
Note: Testcontainers >= 1.21.4 is required for Docker Engine 29 (pinned in the pom).

## Configuration
| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | localhost / codetrack / codetrack | PostgreSQL |
| `CACHE_TYPE` / `CACHE_TTL` | `simple` / `10m` | catalog cache: in-process or `redis` (with `REDIS_HOST`, `REDIS_PASSWORD`) |
| `FORWARD_HEADERS_STRATEGY` | `none` | `native` behind the nginx in the prod stack, so client IPs are real |
| `DATASET_DIR` | `../../leetcode-company-wise-problems` | dataset clone |
| `DATASET_GIT_URL`, `DATASET_AUTO_PULL` | empty / false | clone/pull before sync |
| `DATASET_SYNC_CRON` | `-` (off) | scheduled incremental sync |
| `DATASET_IMPORT_ON_STARTUP` | false | run a FULL import at boot |
| `JWT_SECRET` | random per start | **set in production**, >= 32 bytes |
| `AUTH_COOKIE_SECURE` | true | set false only for http dev |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | empty | creates the first admin if absent |
| `EXECUTION_ENABLED` | false | switch on run/submit (needs Judge0) |
| `AUTH0_DOMAIN` / `AUTH0_CLIENT_ID` / `AUTH0_CLIENT_SECRET` | empty | enable "Continue with Google" via Auth0 (see `docs/07-auth0-google-login.md`); `AUTH0_APP_BASE_URL` (default `http://localhost:3000`), optional `AUTH0_CONNECTION=google-oauth2` |
| `GEMINI_API_KEY` | empty | enables the AI mentor (key from Google AI Studio; keep it in `.env`) |
| `GEMINI_MODEL` / `MENTOR_DAILY_LIMIT` | `gemini-flash-lite-latest` / 30 | model and per-user questions per day |
| `JUDGE0_URL` / `JUDGE0_AUTH_TOKEN` | `http://localhost:2358` / empty | sandbox address and shared secret |

## API (Phases 1-2)
Public: `GET /api/companies`, `/api/companies/{slug}`, `/api/companies/{slug}/problems?period=THIRTY_DAYS|THREE_MONTHS|SIX_MONTHS|MORE_THAN_SIX_MONTHS|ALL`,
`/api/problems`, `/api/problems/{slug}`, `/api/topics`, `/api/periods`, `/api/dataset/info`.
Auth: `POST /api/auth/register|login|refresh|logout|verify-email|forgot-password|reset-password`. Refresh/logout use the HttpOnly cookie and need an `X-Requested-With` header.
Send `Authorization: Bearer <accessToken>` on the rest. On the catalog endpoints a token adds `userStatus`, `bookmarked`, `solved`, `solvedCount` and enables `progress=SOLVED|UNSOLVED|ATTEMPTED|NEEDS_REVISION|MASTERED` and `bookmarked=true` filters and `sort=progress`.
User: `GET/PATCH/DELETE /api/users/me`, `POST /api/users/me/change-password`, `/favorite-companies`.
Progress: `GET /api/progress`, `/summary`, `GET|PUT /api/progress/{slug}`, `POST /api/progress/{slug}/attempts`, `POST /api/progress/bulk`. Bookmarks: `GET /api/bookmarks`, `PUT|DELETE /api/bookmarks/{slug}`, `POST /bulk`.
Admin (`ROLE_ADMIN`): `POST/GET /api/admin/imports`, `/{id}`, `/{id}/errors`, `/{id}/files`, `/coverage`; Phase 5: `PUT /api/admin/practice/{slug}` (statement + tests + reference solution; a licence is required), `POST /api/admin/practice/{slug}/validate`.

Phase 4 (all need a token): `GET /api/revisions[?dueOnly=true]`, `/revisions/summary`, `POST /revisions/{slug}/review {outcome: AGAIN|HARD|GOOD|EASY}`, `PUT|DELETE /revisions/{slug}`;
`GET /api/daily`; `GET|POST /api/plans`, `GET /plans/today`, `GET|PATCH|DELETE /plans/{id}`, `POST /plans/{id}/reschedule`;
`GET|POST /api/assessments`, `POST /assessments/{id}/attempts`, `GET /assessments/attempts[/{id}]`, `POST /assessments/attempts/{id}/submit`;
`GET|POST /api/notes`, `PUT|DELETE /notes/{id}`; `GET|POST /api/collections`, `GET|PUT|DELETE /collections/{id}`, `POST|DELETE /collections/{id}/problems[/{slug}]`;
`GET /api/analytics`, `GET /api/activity`. Everything is private to the owner; other users get 404.

Phase 5 (all need a token): `GET /api/practice/status`, `GET /api/practice`, `GET /api/practice/{slug}` (statement, visible samples, starter code; never hidden tests or the reference), `POST /api/execution/run {language, code, stdin}`, `POST /api/practice/{slug}/samples`, `POST /api/practice/{slug}/submit`, `GET /api/practice/{slug}/submissions`, `GET /api/submissions/judged[/{id}]`, `GET|PUT|DELETE /api/drafts/{slug}[/{language}]`. Errors: 429 (rate limit / run in progress), 503 (sandbox unavailable or not configured; never recorded as a failed attempt).

Phase 6 (all need a token): `GET /api/gamification`, `GET /api/leaderboard?period=WEEK|ALL`, `GET /api/mentor/status`, `POST /api/mentor/messages {kind, message, problemSlug?, conversationId?, code?, language?}` (kinds HINT, REVIEW, DRY_RUN, INTERVIEW, RECOMMEND, CHAT; 429 over quota, 503 when not configured or the model is down), `GET /api/mentor/conversations[/{id}]`, `DELETE /api/mentor/conversations/{id}`. Admin: `GET /api/admin/overview|users|audit|practice`, `PATCH /api/admin/users/{id} {enabled?, admin?}`.

## Architecture and data model
[docs/03-architecture.md](docs/03-architecture.md) - [docs/02-database.md](docs/02-database.md) (ER diagram) - [dataset-importer/README.md](dataset-importer/README.md)

## Known limitations
* There are no emailed reminders (no SMTP configured). The per-user and per-IP rate limiters are in-process, so run **one** backend instance (details in [docs/05-deployment.md](docs/05-deployment.md)). No metrics/alerting is built.
* **Only 8 native problems exist.** The other 3,385 catalog problems are links to their original pages plus an unjudged scratchpad: CodeTrack does not store statements it does not own. Add more through `PUT /api/admin/practice/{slug}` or `backend/src/main/resources/native/*.json`.
* **Sandbox limits are approximate on cgroup v2 hosts** (Docker Desktop/WSL2): Judge0 1.13 cannot use cgroups there, so limits are per-process. Runtime is wall-clock (includes JVM/Node start-up), Java and JavaScript get a larger *address-space* allowance (a JVM reserves ~4 GB) and the problem's memory limit is checked against peak resident size afterwards. The container itself is capped (`mem_limit: 6g`). Test performance cases are modest (inputs up to a few thousand elements), so a slow-but-correct O(n^2) solution can still pass.
* A compiled-language submission recompiles for every test (Judge0 has no compile cache): C++/Java take ~5 s for 10 tests, judged 4 at a time.
* Judge0 needs a **privileged** container; never expose port 2358 beyond localhost.
* **Gemini model choice:** `gemini-2.5-flash` is listed by the API but returns 404 for generation (retired), and the full Flash models take 10-20 s or return 503 under load. The default is `gemini-flash-lite-latest` (~2-10 s). Set `GEMINI_MODEL=gemini-flash-latest` for deeper answers (the request timeout is 60 s).
* Roles are baked into the access token (15 min): a disabled or demoted user's refresh sessions are revoked immediately, but an already-issued access token works until it expires.
* A user patch writes two audit rows (the generic API call and a `USER_UPDATED` entry with the new values).
* XP and levels are computed from the activity log; achievements are awarded when you next submit, so STREAK_7/REVISION_10 (no XP) can appear a little late.
* Mock assessments cannot verify results; an attempt can be submitted up to 24 h after its end (flagged late), then it expires.
* Daily challenges and plans are generated from the dataset's relative frequency score, which is not an interview count. The frontend has no Dockerfile/compose service yet (Phase 7).
* Topic pages show counts and problems only: there is no roadmap/pattern content because the dataset has none and it is not invented.
* Accessibility is machine-checked (axe) plus manual screenshot review; no screen-reader pass has been done.
* Login throttling is in-memory per client IP (single instance); behind a proxy configure forwarded headers before relying on it.
* Registration reveals whether an email is taken (409); password-reset does not.
* `docker compose up --build` image build and the CI workflow are written but untested here; the jar was run directly against compose Postgres.
* The local `jdk-21` folder on the dev machine is empty, so builds here used JDK 23 with `--release 21`; the Dockerfile and CI use Temurin 21.
