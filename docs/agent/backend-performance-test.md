# Backend Performance Test Guide

Korean translation: [`docs/developer/backend-performance-test.md`](../developer/backend-performance-test.md)

Reproducible backend performance test suite under `backend/perf/`. Combines the baseline checks from `#436` (B1–B9) with local production-spec (`mem_limit: 2g`, `cpus: 2.0`) peak, spike, concurrency, and DB pool tests.

## Hard safety rules

1. **Never run load, spike, concurrency, DB-pool, event-burst, or upload-OOM tests against `remake.newlecture.com`.** The server shares physical CPU, disk I/O, and host Nginx with other teams.
2. Run every script only against the local perf stack. The shared server smoke mode (`-Mode prod` / `-Target prod`) logged in through test-account login (T1) and was removed with it in `#717`. `run-k6.ps1` accepts only `-Target local` and blocks non-local hosts.
3. **Never target production AI/OCR or payment endpoints in load tests.** Run AI/OCR scenarios only against the local Mock Gemini server (`perf-mock-gemini`), and compare production AI/OCR latency via `#378` U5 SQL instead.
4. Never commit `backend/perf/results/` or `backend/perf/.tokens*.json` (already in `.gitignore`).

## Proposed SLO targets (#436)

> Unconfirmed proposal. Only the 30s meal-plan generation target comes from the planning spec; the remaining values will be finalized with the first measurement when proposed in `#192`.

| Area | Metric | Normal (VU 10) | Peak (VU 30–50) | Spike (VU 100–150, local 2GB) |
| --- | --- | --- | --- | --- |
| Read APIs | `p95` | <= 300ms | <= 500ms | <= 1,500ms (recover within 30s) |
| Write APIs | `p95` | <= 500ms | <= 1,000ms | <= 2,000ms, 0 integrity errors |
| Stability | `5xx` / failure rate | 0% | < 0.5% | < 1%, 0 OOM / container crashes |
| Event ingest | Loss rate | 100 req/s x 60s -> 0 lost | — | — |
| DB / queries | HikariCP / indexes / N+1 | 0 pool timeouts, Index Scan, 0 N+1 | Same | Record breaking-point VU |
| Memory | 2GB container (`MaxRAMPercentage=75`) | Heap < 70% | Heap < 85% | 0 OOM (incl. 30 x 9.6MB uploads) |

## Files under `backend/perf/`

- `docker-compose.perf.yml`: Isolated PostgreSQL (`15432`), lightweight Mock Gemini server (`perf-mock-gemini:9090`), and production-spec backend (`18080`, `mem_limit: 2g`, `cpus: 2.0`). Does not touch the dev DB (`5432`).
- `mock-gemini/server.js`: Zero-dependency Node HTTP server returning valid delayed responses for OCR (matching `OcrReceiptItemParser` header format), AI recipe, and meal-plan requests (no external Gemini cost or quota usage).
- `sql/seed_perf.sql`: Idempotent seed creating 150 users (`perf-user-001`..`perf-user-150`), fridge items, receipts, recipes, meal plans, cart items, notifications, and 50 ranked shared recipes. Refuses to run if `current_database() <> 'remake_perf'` or if 30+ non-perf users exist.
- `sql/explain_queries.sql`: `EXPLAIN (ANALYZE, BUFFERS)` for 6 core read queries (B5).
- `scripts/issue-tokens.ps1`: Issues HS256 `ACCESS_TOKEN` values locally (0.1s, avoids public IP rate limit).
- `scripts/run-k6.ps1`: Runs pinned `grafana/k6:2.4.0` in Docker attached to the compose network (`remake-perf_default`, default `http://perf-backend:8080`) so it works on Windows, macOS, and Linux Docker Engine, exporting summaries to `backend/perf/results/`.
- `k6/*.js`:
  - `baseline.js`: Read-only baseline (local P2-1).
  - `load-peak.js`: Ramping VU 10 -> 30 -> 50, 80% read + 20% create/patch/delete write mix (P2-2). Set `QUICK=true` for a short rehearsal.
  - `spike.js`: VU 10 -> 100 -> 150 -> 10 recovery (P2-3, local only).
  - `concurrency.js`: Parallel `consume`, `cook`, and `shared-recipes/save` race tests with post-run quantity check (P2-4, local only).
  - `db-pool.js`: VU 30 general + VU 20 heavy queries against HikariCP max 10 (P2-5 / B9, default `DURATION=30s`, local only).
  - `events-burst.js`: 100 req/s x 60s (`DURATION=30s` for short checks) to `/api/v1/user/events`, one event per request (P1-4 / B6, local only). Start compose with `PERF_RATE_LIMIT_ENABLED=false`: 100 req/s over 150 users exceeds the events limit of 30 per member per minute.
  - `events-batch.js`: 50-event batches like the frontend tracker, default 20 req/s x 60s (`RATE`, `DURATION`, `BATCH`). Measures batch insert cost; check that rows for `session_id = 'perf-events-batch-<RUN_ID>'` equal `RATE x seconds x BATCH`. Start compose with `PERF_RATE_LIMIT_ENABLED=false` (local only).
  - `events-rate-limit.js`: one member sends 120 req/min (`PER_MINUTE`) for 60s. With rate limiting on (default), each 1-minute window accepts 30 (202) and answers the rest `429 RATE_LIMITED` with `Retry-After`. Windows follow the clock minute, so a 60s run usually spans two windows and accepts up to 60 in total; count rows per minute for `session_id = 'perf-events-limit-<RUN_ID>'` (1,500 each, local only).
  - `upload-oom.js`: 30 concurrent 9.6MB JPEG multipart uploads to `/api/v1/user/receipts` (local only).
  - `ocr-scan-oom.js`: 30 concurrent 9.6MB JPEG uploads to `/api/v1/user/receipts/scan` against `perf-mock-gemini` (P1-6 / B8, local only).
  - `ai-recipe-isolation.js`: 15 VU delayed AI recipe generation alongside 20 VU read traffic to verify HikariCP/OSIV isolation (local only).
  - `meal-plan-queue.js`: 10 concurrent `/api/v1/user/meal-plans/generate` requests to verify 3-worker queue throughput (P1-2 / B2, local only).

## Local 2GB Docker workflow

Run from the repository root. On Linux or WSL, install PowerShell 7+ (`pwsh`) and replace `powershell -ExecutionPolicy Bypass -File` with `pwsh -File`.

```powershell
# 1. Start isolated perf DB + 2GB backend
docker compose -f backend/perf/docker-compose.perf.yml up -d --build

# 2. Seed 150 perf users and domain data (use docker cp to avoid PowerShell encoding issues)
docker cp backend/perf/sql/seed_perf.sql remake-perf-postgres:/tmp/seed_perf.sql
docker exec remake-perf-postgres psql -v ON_ERROR_STOP=1 -U remake_perf -d remake_perf -f /tmp/seed_perf.sql

# 3. Generate local JWT tokens (.tokens.local.json)
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\issue-tokens.ps1 -Mode local

# 4. Run EXPLAIN ANALYZE (P1-3 / B5)
docker cp backend/perf/sql/explain_queries.sql remake-perf-postgres:/tmp/explain_queries.sql
docker exec remake-perf-postgres psql -U remake_perf -d remake_perf -f /tmp/explain_queries.sql

# 5. Run all 12 k6 scenarios (check `docker stats remake-perf-backend` in parallel)
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script baseline
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script load-peak
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script spike
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script concurrency
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script db-pool
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-burst
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-batch
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-rate-limit
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script upload-oom
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script ocr-scan-oom
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script ai-recipe-isolation
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script meal-plan-queue

# 5-1. meal-plan-queue verifies 202 acceptance only; check completion status and elapsed time in PostgreSQL
docker exec remake-perf-postgres psql -U remake_perf -d remake_perf -c "SELECT status, count(*), round(min(extract(epoch from updated_at - created_at))::numeric, 2) AS min_sec, round(max(extract(epoch from updated_at - created_at))::numeric, 2) AS max_sec FROM meal_plans WHERE created_at >= now() - interval '10 minutes' GROUP BY status;"

# 6. Tear down and wipe perf volumes
docker compose -f backend/perf/docker-compose.perf.yml down -v
```

> Note: Initial measurements reported in PR `#526` used `DURATION=30s` for `events-burst` (3,000 reqs) and `db-pool` (2,400 reqs). Running `db-pool` for 60s+ with rate limiting enabled can hit the 120 req/min per-account limit; start compose with `PERF_RATE_LIMIT_ENABLED=false` when measuring raw pool saturation. The same applies to `events-burst` and `events-batch` (events limit: 30 per member per minute); run `events-rate-limit` with rate limiting on.
