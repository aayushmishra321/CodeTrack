# dataset-importer

The importer itself lives in `backend/src/main/java/dev/codetrack/dataset` so it shares the schema, transactions and tests with the app.
This folder holds the operational tooling around it.

The dataset (`aayushmishra321/leetcode-company-wise-problems`) stays a **separate repo**. It has no LICENSE file, so its CSVs are never copied into this repo.

## Get / update the data
```bash
./sync-dataset.sh ../leetcode-company-wise-problems     # clone, or fast-forward pull
```

## Import
| Way | How |
|---|---|
| CLI / first boot | `DATASET_DIR=... DATASET_IMPORT_ON_STARTUP=true java -jar backend/target/*.jar` (runs a FULL import, then keeps serving) |
| Admin API | `POST /api/admin/imports {"mode":"FULL"\|"INCREMENTAL"}` -> 202 + `importId`; poll `GET /api/admin/imports/{id}` |
| Scheduled | set `DATASET_SYNC_CRON` (e.g. `0 0 3 * * *`); runs INCREMENTAL, optionally `git pull` first when `DATASET_AUTO_PULL=true` and `DATASET_GIT_URL` is set |

* **FULL** re-reads every file and rebuilds problem-topic links. **INCREMENTAL** skips files whose SHA-256 equals the last imported one.
* Idempotent: natural keys are `companies.source_folder`, `problems.url_normalized`, `topics.name`, `(company, problem, period)`.
* Only one import can run at once (partial unique index); a crashed run is marked FAILED on next start.

## Verify coverage
`GET /api/admin/imports/coverage` -> `complete: true` only if every company folder x 5 period files was seen and none rejected.
Per-file results: `GET /api/admin/imports/{id}/files`; skipped rows and warnings: `GET /api/admin/imports/{id}/errors`.
