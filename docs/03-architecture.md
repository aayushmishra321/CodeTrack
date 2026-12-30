# Architecture

```mermaid
flowchart LR
  subgraph Browser
    FE[Next.js app<br/>TanStack Query, Monaco]
  end
  subgraph Server
    NGX[nginx] --> API[Spring Boot 3 / Java 21<br/>feature modules]
    API --> PG[(PostgreSQL 16<br/>Flyway)]
    API --> RD[(Redis<br/>cache, rate limits, jobs)]
    API -->|HTTPS, key stays server-side| GEM[Gemini API]
    API -->|REST, no direct exec| J0[Judge0<br/>isolated, no network]
  end
  DS[(dataset repo clone<br/>separate, read-only)] -->|importer: parse, validate, upsert| API
  FE --> NGX
```

Backend modules (package per feature, `dev.codetrack.*`): `dataset` (importer, coverage, admin API) and `catalog` (read model) exist now.
Also built: `auth`, `user`, `progress`, `plans`, `revision`, `daily`, `mocks`, `notes`, `analytics`, `dashboard`, `execution` (P5), `gamification`, `mentor`, `admin` (P6).

`execution` (P5): `CodeRunner` is the only door to the sandbox (`Judge0Client` implements it; tests use a scripted fake). `ExecutionService` has three modes: run (custom stdin, not stored), samples (visible tests, not stored) and submit (all validated tests, stored with `judge_verified = TRUE`, updates progress). `PracticeService` owns native content and drafts; `ValidationService` marks a test validated only after the reference solution reproduces it in the sandbox; `NativeSeeder` loads `resources/native/*.json`. Tests are judged four at a time and stop after the first failing batch. A sandbox outage returns 503 and is never recorded as a failed attempt.

Key decisions
* **Bulk import and read-heavy catalog queries use `JdbcTemplate`/`JdbcClient`** (set-based SQL, `ON CONFLICT`, batching). Users, roles and preferences use Spring Data JPA/Hibernate (`ddl-auto=validate`). Progress and bookmarks use `JdbcClient` too: they are upserts with joins against the catalog, where explicit SQL is clearer and safer than entity graphs.
* **Auth:** stateless JWT (HS256, 15 min) sent as Bearer; refresh token is opaque, hashed in `auth_tokens`, rotated on every use, delivered as HttpOnly + SameSite=Strict cookie scoped to `/api/auth`. Re-using a rotated token revokes all of that user's sessions. CSRF protection is off because nothing authenticates from a cookie; the cookie endpoints additionally require an `X-Requested-With` header.
* **Security is deny-by-default** from day one: public GET catalog, `/api/admin/**` needs `ROLE_ADMIN`, everything else authenticated.
`gamification` (P6): `onVerifiedAccepted` is called by `ExecutionService` only for judge-verified accepted submissions; it records XP once per problem (Easy 10 / Medium 20 / Hard 40) in `user_activity` and evaluates achievements (rewards via `XP_SOURCES`). Level L starts at 40*(L-1)^2 XP. The leaderboard only lists users with `leaderboard_opt_in` and an enabled account.

`mentor` (P6): `AiModel` is the single door to Gemini (`GeminiClient`; key sent in a header, never logged, prompts not logged). `MentorService` validates input, applies the per-minute limiter and a single in-flight request per user, takes the daily quota atomically (`ai_usage_daily`) and refunds it if the model fails. `Prompts` builds the system text; learner code goes inside a random per-request delimiter and is declared to be data. Output is stored only in `ai_conversations` and never touches submissions or progress.

`admin` (P6): `AdminAuditInterceptor` records every non-GET `/api/admin/**` request (method, route pattern, status; no bodies) in the append-only `audit_logs`; `AdminService` adds guard rails (no self-disable/demote, never zero admins) and revokes refresh sessions on disable/demote.

* **Code execution never runs in the Spring process**: it goes to Judge0 (own container, no network, CPU/mem/time/output limits) behind a rate limiter. Results count as "verified" only for problems with validated test cases.
* **AI is advisory**: Gemini output is labelled and never recorded as a judge result.
* Dataset licence: no LICENSE upstream -> read at runtime from a separate clone, never committed or redistributed; only metadata + link stored.
