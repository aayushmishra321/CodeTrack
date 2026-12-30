# Backup and restore

## What matters
| Data | Where | Back up? |
|---|---|---|
| Users, progress, submissions, notes, plans, XP, audit log, AI conversations | PostgreSQL volume `pgdata` (database `codetrack`) | **Yes** |
| `.env` (secrets) | the host | **Yes, separately and securely**; it is not in the dump |
| Judge0 database/Redis | `judge0db`, redis | No: disposable job data |
| Redis cache | `redis` | No: rebuilds itself |
| Dataset CSVs | separate git repo | Already versioned there |

Backups contain personal data and password hashes. Keep them out of git (`backups/` is ignored), restrict access, and encrypt before copying off the machine.

## Take a backup
```bash
scripts/backup-db.sh        # Linux/macOS:  backups/codetrack-YYYYmmdd-HHMMSS.dump, keeps the newest 14
powershell -File scripts\backup-db.ps1      # Windows
```
It is a consistent `pg_dump -Fc` snapshot taken while the app is running. Schedule it, e.g. daily at 02:00:
```
0 2 * * *  cd /opt/codetrack && scripts/backup-db.sh >> backups/backup.log 2>&1
```
With a daily schedule you can lose up to 24 hours of data. Copy the dumps off the machine (another disk, or S3 with server-side encryption and a lifecycle rule; creating an S3 bucket costs money and needs your approval). On RDS, use automated snapshots and point-in-time recovery instead.

## Restore (always rehearse into a scratch database first)
```bash
scripts/restore-db.sh backups/codetrack-20260101-020000.dump          # -> database codetrack_restore, prints row counts
scripts/restore-db.sh backups/codetrack-20260101-020000.dump --replace   # replaces the LIVE database; stop the backend first, asks you to type the name
```
(`scripts\restore-db.ps1 <file> [-Replace]` on Windows.) After a `--replace`, start the backend: Flyway checks the schema version and applies any newer migrations.

## Verified
On 2026-12-30 a dump of the development database was restored into a scratch database and the counts matched the live one (users 71, problems 3,393, submissions 1); the scratch database and the dump were then deleted. Repeat this drill after any change to the schema and on a schedule (e.g. monthly).

## Disaster checklist
1. Provision the host, install Docker, clone the repo, restore `.env` from your secret store.
2. `docker compose up -d postgres`, then `scripts/restore-db.sh <latest dump> --replace`.
3. Start the stack (`docker-compose.prod.yml`), check `/actuator/health` and log in.
4. Users have to log in again if `JWT_SECRET` changed; progress and submissions are intact.
