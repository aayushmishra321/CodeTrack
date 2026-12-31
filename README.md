<div align="center">

<img src="frontend/public/logo-symbol.svg" alt="CodeTrack logo" width="110" />

# CodeTrack

**Track • Build • Grow**

A coding-interview preparation platform built on company-wise LeetCode lists: track progress once and see it everywhere, practise in a sandboxed editor, get AI-mentor guidance, and study system design.

![Java](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![Next.js](https://img.shields.io/badge/Next.js-16-000000?logo=nextdotjs&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Auth0](https://img.shields.io/badge/Auth0-Google_sign--in-EB5424?logo=auth0&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-compose-2496ED?logo=docker&logoColor=white)

<img src="docs/images/login.png" alt="CodeTrack login page" width="860" />

</div>

---

## Table of contents

1. [Features](#features)
2. [Screenshots](#screenshots)
3. [Tech stack](#tech-stack)
4. [How it fits together](#how-it-fits-together)
5. [Key flows](#key-flows)
6. [Data model](#data-model)
7. [Run it locally](#run-it-locally)
8. [Configuration](#configuration)
9. [Tests](#tests)
10. [Deployment](#deployment)
11. [API overview](#api-overview)
12. [Project structure](#project-structure)
13. [Honest by design](#honest-by-design)
14. [Known limitations](#known-limitations)

---

## Features

| Area | What you get |
|---|---|
| **Catalog** | 470 companies, 3,393 unique problems, 174 topics imported from the company-wise dataset. Multi-select filters (kept in the URL), per-company pages by time category, topic pages, command palette (`Ctrl K`). |
| **Progress** | Keyed by *user + problem*, never by company: solve Two Sum once and it shows as solved on all 111 companies that list it. Bookmarks, favourite/target companies, bulk actions. |
| **Study tools** | Study plans (company / topics / difficulty / interview date) with missed-day rescheduling, a daily challenge, a spaced-repetition **Revision Center**, timed **mock assessments**, notes and collections, private **analytics**. |
| **Coding workspace** | Monaco editor (Java, Python, C++, JavaScript), per-problem drafts, and three run modes: *Run* (your own input), *Run samples*, *Submit* (all tests incl. hidden, judge-verified). Code executes in **Judge0**, never inside the API process. |
| **AI mentor** | Hints, code review, dry runs, interview practice and recommendations via Gemini. Server-side key, advisory only, quota-limited, conversations private and deletable. |
| **XP & leaderboard** | XP only for *judge-verified* first solves of native problems and for achievements. Opt-in leaderboard. |
| **Study Library** | 420 notes in 11 subjects (system design, OS, networks, DBMS, OOP, low-level design, DSA, computer organisation, compilers, theory of computation, REST), grouped by topic, with Mermaid diagrams, search, a table of contents and read-progress. Sources and licences: [docs/09](docs/09-study-library.md). |
| **Interview quiz** | About 1,400 interview questions from the notes as flashcards with spaced repetition (Again / Hard / Good / Easy), per subject or per note; the schedule is saved per account. [docs/09](docs/09-study-library.md#interview-quiz-spaced-repetition) |
| **Ask the library (AI)** | Ask questions in English, Hinglish or Hindi and get an answer built only from the notes, with numbered citations to the exact notes. Shares the AI mentor's Gemini key and daily allowance. [docs/09](docs/09-study-library.md#ask-the-library-ai) |
| **Sign-in** | Email/password **and** "Continue with Google" through Auth0 Universal Login. Rotating refresh tokens in an HttpOnly cookie, email verification, password reset. |
| **Admin** | User management (enable/disable, grant/revoke admin with lock-out guards), audit log, native-problem status, dataset imports. |
| **UI** | Glassmorphism design with light/dark themes, responsive down to phone width, WCAG 2.1 AA checks (axe) in CI. |

## Screenshots

<table>
  <tr>
    <td><img src="docs/images/overview.png" alt="Overview dashboard" /><br /><sub><b>Overview</b> - progress, streaks and goals</sub></td>
    <td><img src="docs/images/problems.png" alt="Problem bank" /><br /><sub><b>Problem Bank</b> - filters, bulk actions</sub></td>
  </tr>
  <tr>
    <td><img src="docs/images/library.png" alt="Study Library chapter" /><br /><sub><b>Study Library</b> - system design notes</sub></td>
    <td><img src="docs/images/dark.png" alt="Dark theme" /><br /><sub><b>Dark theme</b></sub></td>
  </tr>
</table>

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security (resource server), Spring Data JPA + `JdbcClient`, Flyway, springdoc OpenAPI |
| Frontend | Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS 4, TanStack Query, Radix UI, Monaco editor, Lucide icons |
| Data | PostgreSQL 16, Redis (optional cache) |
| Services | Judge0 (code sandbox), Gemini API (mentor), Auth0 (Google sign-in) |
| Ops | Docker Compose, nginx, GitHub Actions, Jenkinsfile, Render + Vercel blueprints, backup/restore scripts |
| Testing | JUnit 5 + Testcontainers, Vitest, Playwright + axe |

## How it fits together

```mermaid
flowchart LR
  U([User's browser])

  subgraph Web["Frontend (Vercel / Next.js)"]
    FE["Next.js app<br/>pages, Monaco, TanStack Query"]
    PX["/api/* rewrite<br/>same-origin proxy"]
  end

  subgraph Core["Backend (Render / Spring Boot)"]
    API["REST API<br/>feature modules"]
    SEC["Security<br/>JWT + rate limiting"]
  end

  PG[("PostgreSQL<br/>Flyway migrations")]
  RD[("Redis<br/>optional cache")]
  J0["Judge0 sandbox<br/>isolated, no network"]
  GEM["Gemini API"]
  AU0["Auth0<br/>Universal Login + Google"]
  DS[("Dataset repo<br/>company-wise lists")]

  U --> FE --> PX --> SEC --> API
  API --> PG
  API -.-> RD
  API -- "run / submit code" --> J0
  API -- "key stays server-side" --> GEM
  API <-- "OAuth code + PKCE" --> AU0
  DS -- "import & sync" --> API
```

The browser only ever talks to one origin. The frontend proxies `/api/*` to the backend, which keeps the `SameSite=Strict` refresh cookie first-party and removes any need for CORS.

## Key flows

### Email / password session

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser
  participant A as API
  participant DB as PostgreSQL

  B->>A: POST /api/auth/login (email, password)
  A->>DB: verify password hash
  A-->>B: access JWT (15 min, in body) + ct_refresh cookie (HttpOnly, rotating)
  Note over B: access token kept in memory only
  B->>A: GET /api/... with Authorization: Bearer
  A-->>B: data
  Note over B,A: access token expires
  B->>A: POST /api/auth/refresh (cookie + X-Requested-With)
  A->>DB: rotate refresh token
  A-->>B: new access JWT + new cookie
  Note over A: re-using an old refresh token revokes every session of that user
```

### Sign in with Google (Auth0)

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser
  participant A as CodeTrack API
  participant AU as Auth0
  participant G as Google

  B->>A: GET /api/auth/auth0/login?next=/problems
  A-->>B: 302 to Auth0 /authorize (PKCE challenge, state, nonce) + signed ct_oauth cookie
  B->>AU: Universal Login
  AU->>G: choose Google account
  G-->>AU: identity
  AU-->>B: 302 to /api/auth/auth0/callback?code=...
  B->>A: callback with code + cookie
  Note over A: verify state, exchange code with client secret (server-side),<br/>validate ID token (RS256, issuer, audience, nonce, email_verified)
  A->>A: find or create local user, issue one-time code (60 s)
  A-->>B: 302 to /auth/callback?code=...
  B->>A: POST /api/auth/auth0/exchange
  A-->>B: normal access JWT + refresh cookie
```

The Auth0 client secret never reaches the browser. Details and Dashboard setup: [docs/07-auth0-google-login.md](docs/07-auth0-google-login.md).

### Submitting code

```mermaid
flowchart TD
  S([Submit in the workspace]) --> V{"Signed in and<br/>within rate limits?"}
  V -- no --> E429[429 Too many requests]
  V -- yes --> L["Load every validated test<br/>incl. hidden ones"]
  L --> J["Send to Judge0<br/>4 tests at a time"]
  J --> R{"Sandbox reachable?"}
  R -- no --> E503["503, never recorded<br/>as a failed attempt"]
  R -- yes --> C["Compare with expected output"]
  C --> ST["Store submission<br/>judge_verified = true"]
  ST --> P["Update progress<br/>and activity log"]
  P --> XP["First accepted solve of a native problem<br/>awards XP and achievements"]
  C -. "hidden test fails" .-> H["Only its position is revealed"]
```

### Dataset import

```mermaid
flowchart LR
  G[("Dataset repo<br/>2,350 CSVs")] --> Pull["clone / pull"]
  Pull --> Parse["parse + validate rows"]
  Parse --> Up["set-based upsert<br/>ON CONFLICT"]
  Up --> DB[("PostgreSQL")]
  Parse --> Log["skipped-row log"]
  Up --> Cov["coverage check<br/>vs. independent count"]
```

34,192 rows become 3,393 unique problems. The import is idempotent (full, incremental, scheduled or admin-triggered) and records provenance (commit and "as of" date).

## Data model

Full schema: [`V1__core_schema.sql`](backend/src/main/resources/db/migration/V1__core_schema.sql) (later migrations extend it). Notes: [docs/02-database.md](docs/02-database.md).

```mermaid
erDiagram
  users ||--o{ user_roles : has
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
  users ||--o{ notes : writes
  users ||--o{ study_plans : owns
  study_plans ||--o{ study_plan_tasks : schedules
  users ||--o{ revision_schedules : reviews
  users ||--o{ ai_conversations : has
  achievements ||--o{ user_achievements : earned
  dataset_imports ||--o{ dataset_import_files : accounts
```

## Run it locally

**Prerequisites:** JDK 21, Maven 3.9, Node 20+, Docker. On Windows give `DATASET_DIR` as an **absolute** path.

```bash
# 1. Dataset (kept outside this repo, it has no upstream licence)
git clone https://github.com/aayushmishra321/leetcode-company-wise-problems.git ../leetcode-company-wise-problems

# 2. Configuration
cp .env.example .env        # set POSTGRES_PASSWORD, JWT_SECRET, ADMIN_EMAIL / ADMIN_PASSWORD

# 3. Database
docker compose up -d postgres

# 4. Backend (first import takes about a minute)
cd backend && mvn -DskipTests package
DB_URL="jdbc:postgresql://localhost:5432/codetrack?reWriteBatchedInserts=true" DB_PASSWORD=<your pw> \
JWT_SECRET="$(openssl rand -base64 48)" AUTH_COOKIE_SECURE=false \
ADMIN_EMAIL=you@example.com ADMIN_PASSWORD=<12+ chars> \
DATASET_DIR=../../leetcode-company-wise-problems DATASET_IMPORT_ON_STARTUP=true \
java -jar target/codetrack-backend-0.1.0-SNAPSHOT.jar

# 5. Frontend (second terminal)
cd frontend && npm install && npm run dev      # http://localhost:3000
```

Open <http://localhost:3000/register>. The browser must reach the API through the Next origin (the dev proxy does this).

<details>
<summary><b>Code execution (optional)</b></summary>

Without Judge0 everything works except running code.

```bash
# .env: JUDGE0_DB_PASSWORD, JUDGE0_SECRET_KEY_BASE, JUDGE0_AUTH_TOKEN, EXECUTION_ENABLED=true
docker compose --profile judge0 up -d       # first start downloads ~2 GB, needs a privileged container
# start the backend with EXECUTION_ENABLED=true JUDGE0_URL=http://localhost:2358 JUDGE0_AUTH_TOKEN=<same token>
```
</details>

<details>
<summary><b>Sign in with Google (optional)</b></summary>

Create an Auth0 *Regular Web Application*, enable the Google connection, then set `AUTH0_DOMAIN`, `AUTH0_CLIENT_ID`, `AUTH0_CLIENT_SECRET` in `.env`. Callback URL: `http://localhost:3000/api/auth/auth0/callback`. Full guide: [docs/07-auth0-google-login.md](docs/07-auth0-google-login.md).
</details>

<details>
<summary><b>Everything in containers</b></summary>

```bash
docker compose up --build                                                        # dev stack
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build    # nginx + frontend + backend + Redis
```
</details>

## Configuration

| Variable | Default | Meaning |
|---|---|---|
| `DB_URL` (or `DB_HOST` / `DB_PORT` / `DB_NAME`), `DB_USER`, `DB_PASSWORD` | localhost / codetrack | PostgreSQL |
| `JWT_SECRET` | random per start | **Set in production**, at least 32 bytes |
| `AUTH_COOKIE_SECURE` | `true` | `false` only for plain-http development |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | empty | Creates the first admin if absent |
| `DATASET_DIR`, `DATASET_GIT_URL`, `DATASET_AUTO_PULL` | sibling clone / empty / false | Where the dataset lives and whether to clone/pull it |
| `DATASET_IMPORT_ON_STARTUP`, `DATASET_SYNC_CRON` | false / off | Import at boot, scheduled incremental sync |
| `AUTH0_DOMAIN`, `AUTH0_CLIENT_ID`, `AUTH0_CLIENT_SECRET` | empty | Enables Google sign-in. Also `AUTH0_APP_BASE_URL` (default `http://localhost:3000`), optional `AUTH0_CONNECTION` |
| `GEMINI_API_KEY`, `GEMINI_MODEL`, `MENTOR_DAILY_LIMIT` | empty / `gemini-flash-lite-latest` / 30 | AI mentor |
| `EXECUTION_ENABLED`, `JUDGE0_URL`, `JUDGE0_AUTH_TOKEN` | false / localhost:2358 / empty | Code execution |
| `CACHE_TYPE`, `CACHE_TTL`, `REDIS_*` | `simple` / `10m` | In-process or Redis catalog cache |
| `FORWARD_HEADERS_STRATEGY` | `none` | `framework`/`native` behind a proxy so client IPs are real |
| `BACKEND_URL` (frontend) | `http://localhost:8080` | Where the Next.js `/api/*` rewrite points |

Secrets live in `.env` (git-ignored) or the host's environment, never in the frontend.

## Tests

```bash
# Backend
cd backend
mvn test        # unit tests, no Docker
mvn verify      # + integration tests on Testcontainers (needs Docker)

# Frontend
cd frontend
npm test                          # Vitest
npm run typecheck && npm run lint
npm run build && npm start &      # e2e runs against a production build on :3000
npx playwright install chromium   # first time only
npm run e2e                       # Playwright (desktop + mobile) with axe WCAG 2.1 AA checks, light and dark
```

Start the backend for e2e with `CODETRACK_AUTH_RATE_LIMIT_PER_MINUTE=1000`, otherwise the auth rate limiter trips during the suite. The backend has 139 tests (40 unit + 99 integration, including 13 Auth0 flow tests against a fake Auth0); the frontend has 30 Vitest tests plus the Playwright suites.

## Deployment

| Target | Files | Guide |
|---|---|---|
| Vercel (frontend) + Render (backend + Postgres) | [`render.yaml`](render.yaml), [`frontend/vercel.json`](frontend/vercel.json) | [docs/08-deploy-vercel-render.md](docs/08-deploy-vercel-render.md) |
| Docker Compose (nginx, frontend, backend, Redis) | [`docker-compose.prod.yml`](docker-compose.prod.yml), [`infrastructure/nginx`](infrastructure/nginx) | [docs/05-deployment.md](docs/05-deployment.md) |
| CI | [`.github/workflows/ci.yml`](.github/workflows/ci.yml), [`Jenkinsfile`](Jenkinsfile) | - |
| Backup / restore | [`scripts/`](scripts) | [docs/06-backup-restore.md](docs/06-backup-restore.md) |

> **Status:** nothing is deployed yet and no cloud resources exist. The Vercel/Render files were prepared and checked locally only. Judge0 needs a privileged Docker host, which Render does not offer, so code execution needs its own server (see the deployment guide).

## API overview

Interactive docs: Swagger UI at `/swagger-ui.html` (OpenAPI at `/v3/api-docs`).

| Group | Endpoints (prefix `/api`) |
|---|---|
| Public catalog | `GET /companies`, `/companies/{slug}`, `/companies/{slug}/problems`, `/problems`, `/problems/{slug}`, `/topics`, `/dataset/info` |
| Auth | `POST /auth/register`, `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/verify-email`, `/auth/forgot-password`, `/auth/reset-password`; Google: `GET /auth/auth0/status`, `/auth/auth0/login`, `/auth/auth0/callback`, `/auth/auth0/logout`, `POST /auth/auth0/exchange` |
| User | `GET/PATCH/DELETE /users/me`, `POST /users/me/change-password` |
| Progress | `/progress`, `/bookmarks`, `/favorite-companies`, `/notes`, `/collections` |
| Study | `/plans`, `/daily`, `/revisions`, `/assessments`, `/analytics`, `/activity` |
| Workspace | `/practice`, `/execution/run`, `/practice/{slug}/samples`, `/practice/{slug}/submit`, `/submissions/judged`, `/drafts` |
| Gamification | `/gamification`, `/leaderboard` |
| Mentor | `/mentor/status`, `/mentor/messages`, `/mentor/conversations` |
| Admin (`ROLE_ADMIN`) | `/admin/overview`, `/admin/users`, `/admin/audit`, `/admin/imports`, `/admin/practice` |

Send `Authorization: Bearer <accessToken>` on authenticated routes. Refresh and logout use the HttpOnly cookie and need an `X-Requested-With` header.

## Project structure

```text
codetrack-platform/
├── backend/                 Spring Boot API (auth, catalog, progress, execution, mentor, admin, ...)
│   └── src/main/resources/db/migration   Flyway migrations V1..V5
├── frontend/                Next.js app
│   ├── app/                 routes: (auth), (app) dashboard pages, library
│   ├── components/          ui primitives + app components
│   ├── content/library      Study Library notes + manifest.json (generated)
│   └── scripts/             sync-study-library.mjs, build-library-chunks.mjs, build-library-cards.mjs, sync-system-design-notes.mjs
├── dataset-importer/        notes on the dataset sync
├── infrastructure/nginx/    reverse proxy config
├── scripts/                 backup / restore / start helpers
├── docs/                    architecture, database, deployment, Auth0, roadmap
├── render.yaml              Render Blueprint
├── docker-compose.yml       dev stack (+ Judge0 profile)
└── docker-compose.prod.yml  production-style stack
```

More docs: [feature checklist](docs/01-feature-checklist.md) · [architecture](docs/03-architecture.md) · [roadmap](docs/04-roadmap.md) · [dataset analysis](docs/00-dataset-analysis.md).

## Honest by design

* **Self-reported vs verified.** Progress you mark yourself is labelled self-reported. Only submissions judged on the native problems are "verified", and only those earn XP.
* **No copied statements.** Problems link to their original pages. The 8 native problems (Two Sum, Valid Parentheses, Maximum Subarray, Climbing Stairs, Contains Duplicate, Best Time to Buy and Sell Stock, Palindrome Number, Valid Anagram) have original statements written for this project.
* **Frequency is a relative score**, never an interview count, and acceptance rate is not shown because the dataset's value is not a percentage.
* **AI is advisory.** Mentor replies are labelled, never touch submissions or progress, and prompts contain no name, email or ids.
* **Missing data says so.** Stats without data show "Not available" with the reason.

## Known limitations

* **Only 8 native problems** can be run and judged; the other catalog problems open a run-only scratchpad.
* **Emails are not sent** (no SMTP configured): verification and reset tokens go to an in-memory dev mailer.
* **Single backend instance:** the rate limiters are in-process (see [docs/05-deployment.md](docs/05-deployment.md)).
* **Judge0** needs a privileged container and, on cgroup-v2 hosts (Docker Desktop/WSL2), limits are approximate. Never expose its port beyond localhost.
* **Dataset licence:** the upstream lists have no licence, so the CSVs are never committed here; only metadata and links are stored.
* **Study Library content** comes from open repositories (MIT, CC BY, GPL-3.0; see `/library/sources`). The 28 *System Design Interview* chapter summaries use diagrams from a published book (Alex Xu); replace them before a public launch.
* **Real Auth0/Google round trip** was verified only against a fake Auth0 and UI stubs in tests, plus a live check that Auth0 redirects to Google with the configured tenant.
* No metrics/alerting, and accessibility is machine-checked (axe) plus screenshot review, without a screen-reader pass.
