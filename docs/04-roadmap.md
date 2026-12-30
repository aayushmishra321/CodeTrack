# Roadmap

| Phase | Scope | State |
|---|---|---|
| **P0** | Dataset analysis, checklist, schema, architecture | done |
| **P1** | Monorepo, Flyway schema, importer (full/incremental/scheduled/admin), catalog APIs, coverage verification, tests, Docker/CI basics | **done** |
| **P2** | Spring Security auth, user preferences, progress API (cross-company sync), bookmarks, favourites/targets | **done** (SMTP not configured) |
| **P3** | Next.js frontend: shell + sidebar + themes + command palette, Overview, Problem Bank, Companies (+`/companies/{slug}`), Topics, Profile/Settings; Playwright + a11y | **done** |
| **P4** | Study plans, daily challenge, spaced repetition, mock assessments (external mode), notes/collections/mistake journal, submissions page, analytics | **done** |
| **P5** | Monaco workspace, drafts, native practice mode, Judge0 execution, isolation checks, verified submissions feeding progress/accuracy | **done** (8 original native problems; add more via the admin API) |
| **P6** | Gemini mentor, gamification/leaderboard, admin dashboard UI + audit log views | **done** (mentor verified against real Gemini) |
| **P7** | nginx, Redis caching, Jenkinsfile, AWS docs, backup docs, README polish | **done** (nothing deployed; Redis is a cache only, there is no job queue because none is needed) |

Open questions for the owner
1. **Acceptance rate:** if you can regenerate the dataset with real percentages, the importer already stores the column; flip on the sort/filter then.
2. **Dataset licence:** add a LICENSE upstream (you appear to be the owner) before any public deployment.
3. **Native problems:** 8 original ones ship with P5. To grow beyond that, write more (admin API / `resources/native/*.json`) or approve a licensed source.
4. **Gemini key:** configured; keep it in `.env`. A production Judge0 host (privileged container, no public port) is a P7 deployment decision; paid cloud resources are never created without your approval.

## Phase 8 — Sign in with Google (Auth0)
Done: backend Authorization Code + PKCE flow, account linking, one-time exchange into the existing session, UI buttons/avatar, tests. Requires user-supplied Auth0 tenant credentials; see `docs/07-auth0-google-login.md`.
