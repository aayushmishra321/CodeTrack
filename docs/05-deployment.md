# Deployment (production-style stack and AWS)

Nothing in this repository creates cloud resources. This page describes what to create **after you approve the cost**, and the local production-style stack you can run today.

## 1. The production stack (works locally)

```
browser ──> nginx :80 ──┬─ /api/*  ──> backend (Spring Boot, :8080, internal)  ──> postgres
                        └─ /*      ──> frontend (Next.js standalone, :3000, internal)
backend ──> redis (shared cache, internal)      backend ──> judge0-server (code sandbox, internal, --profile judge0)
backend ──> Gemini API (HTTPS, server-side key)
```

```bash
cp .env.example .env     # fill in POSTGRES_PASSWORD, JWT_SECRET, REDIS_PASSWORD, and the optional JUDGE0_*/GEMINI_* values
docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build
# with code execution:  add  --profile judge0  (needs a privileged container, see "Judge0" below)
```

Only nginx publishes a port (`NGINX_PORT`, default 80, bound to `127.0.0.1`; set `NGINX_BIND=0.0.0.0` once TLS is in front). The backend, frontend and Redis are reachable only on the Docker network.

| What | Detail |
|---|---|
| Edge | `infrastructure/nginx/nginx.conf`: gzip, security headers, 256 KB body limit, per-client rate limits (auth 10/min, API 30/s), longer timeouts for `/api/execution`, `/api/practice`, `/api/mentor`; `/actuator` and Swagger are not exposed |
| Client address | nginx overwrites `X-Forwarded-For`; the backend trusts it (`FORWARD_HEADERS_STRATEGY=native`) so the per-IP login limiter and the audit log see the real client, not nginx |
| Cache | Redis (`CACHE_TYPE=redis`) holds the public problem detail and public topic list for 10 minutes (`CACHE_TTL`); cleared after every dataset import. Nothing personal is cached. No persistence, 128 MB, LRU |
| Hardening | read-only root filesystems, `no-new-privileges`, non-root users, Redis password, no published DB/Redis ports |
| Health | `GET /actuator/health` (inside the Docker network; includes Redis), readiness used by Compose healthchecks |

### Configuration checklist (production)
* `JWT_SECRET`: 32+ random bytes. If empty the backend generates one per start and every session dies on restart.
* `AUTH_COOKIE_SECURE=true` (the default in Compose) requires HTTPS; browsers accept it on `http://localhost` only.
* `ADMIN_EMAIL` + `ADMIN_PASSWORD` create the first admin if absent; **remove `ADMIN_PASSWORD` from `.env` after the first start**.
* `EXECUTION_ENABLED=true` only with Judge0 running; `GEMINI_API_KEY` empty keeps the mentor off.
* `DATASET_*`: the dataset has no upstream licence, so it is mounted from a separate clone, never baked into an image.

## 2. AWS options (not created)

**Option A, one EC2 instance + Docker Compose (recommended to start).** The simplest thing that supports the code sandbox: Judge0 needs a *privileged* container, which Fargate does not allow.
* Instance: Linux, Docker + Compose plugin. Judge0 is capped at 6 GB in `docker-compose.yml`, so plan for **8 GB RAM or more** in total and a few GB of disk for images/volumes. Check current EC2/EBS pricing for your region before choosing; no estimate is given here.
* Security group: inbound 80/443 from the internet (or only from the ALB), 22 from your IP only (or use SSM Session Manager). **Never** open 5432/5433, 8080, 2358 or 6379.
* TLS: either an ALB with an ACM certificate in front (set the `X-Forwarded-For` line in `nginx.conf` as described there) or certificates mounted into nginx (commented `443` block). Then enable the HSTS header.
* Secrets: keep `.env` on the instance (`chmod 600`), sourced from SSM Parameter Store / Secrets Manager at provisioning time. Rotate `JWT_SECRET` to log everyone out.
* Backups: see [06-backup-restore.md](06-backup-restore.md). EBS snapshots of the data volume complement, not replace, logical dumps.

**Option B, managed services.** RDS PostgreSQL for the database, ECS (Fargate) for backend and frontend, ElastiCache for Redis, ALB in front, and **Judge0 on its own small EC2 instance** (privileged, security group reachable only from the backend). More moving parts and cost; worth it when you need managed backups/failover. The images come from `backend/Dockerfile` and `frontend/Dockerfile`.

### Deploy / update (Option A)
```bash
git clone <this repo> /opt/codetrack && cd /opt/codetrack
git clone <dataset repo> ../leetcode-company-wise-problems      # separate repo
cp .env.example .env && chmod 600 .env && $EDITOR .env
docker compose -f docker-compose.yml -f docker-compose.prod.yml --profile judge0 up -d --build
# update:   git pull --ff-only && docker compose -f docker-compose.yml -f docker-compose.prod.yml --profile judge0 up -d --build
# roll back: git checkout <previous tag> and run the same up -d --build   (Flyway migrations only move forward: restore a backup if a migration must be undone)
```
`Jenkinsfile` runs the same checks as CI, builds both images and, only if you turn on the `PUSH_IMAGES` / `DEPLOY` parameters and add the credentials, pushes them and updates the host after a manual approval.

## 3. Known limits when running more than one backend instance
Run **one** backend instance until these are moved to Redis; they are in-process today:
* the per-user run/submit/mentor limiters and the "one job at a time" guard (`UserRateLimiter`),
* the per-IP auth limiter (`RateLimitFilter`),
* scheduled dataset sync (`DATASET_SYNC_CRON`) would run on every instance (set it on one only).
The shared Redis cache itself is safe across instances. Background work is in-process (`@Scheduled` and an executor for imports); there is no job queue, because nothing needs one at this size.

## 4. Judge0 in production
Privileged container: keep it on a private network, reachable only from the backend, with `AUTHN_TOKEN` set (`JUDGE0_AUTH_TOKEN`). Do not co-host it with anything that holds data you cannot lose. Limits are per-process on cgroup-v2 hosts (see README "Known limitations"); Amazon Linux 2 (cgroup v1) gives stricter limits than Docker Desktop does.

## 5. What is not built
Metrics and alerting (only health endpoints and container logs), centralised logging, blue/green deploys, automatic certificate renewal for the optional nginx TLS block.
