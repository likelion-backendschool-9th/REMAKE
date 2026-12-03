# Backend Performance Test Guide

Korean translation: [`docs/developer/backend-performance-test.md`](../developer/backend-performance-test.md)

Reproducible backend performance test suite under `backend/perf/`. Combines the baseline checks from `#436` (B1–B9) with local production-spec (`mem_limit: 2g`, `cpus: 2.0`) peak, spike, concurrency, and DB pool tests, plus a lightweight smoke baseline for the shared server.

## Hard safety rules

1. **Never run load, spike, concurrency, DB-pool, event-burst, or upload-OOM tests against `remake.newlecture.com`.** The server shares physical CPU, disk I/O, and host Nginx with other teams.
2. Against `remake.newlecture.com`, only `baseline.js` (VU 1–3, read-only smoke) is allowed, using spare smoke accounts (`tester21`–`tester23`, excluded from metrics). `run-k6.ps1` enforces this rule.
3. **Never target AI/OCR or payment endpoints in load tests.** Compare production AI/OCR latency via `#378` U5 SQL instead.
4. Never commit `backend/perf/results/` or `backend/perf/.tokens*.json` (already in `.gitignore`).

## SLO targets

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
- `mock-gemini/server.js`: Zero-dependency Node HTTP server returning valid delayed responses for OCR, AI recipe, and meal-plan requests (no external Gemini cost or quota usage).
- `sql/seed_perf.sql`: Idempotent seed creating 150 users (`perf-user-001`..`perf-user-150`), fridge items, receipts, recipes, meal plans, cart items, notifications, and 50 ranked shared recipes. Refuses to run if 30+ non-perf users exist.
- `sql/explain_queries.sql`: `EXPLAIN (ANALYZE, BUFFERS)` for 6 core read queries (B5).
- `scripts/issue-tokens.ps1`: Issues HS256 `ACCESS_TOKEN` values locally (0.1s, avoids public IP rate limit) or logs in `tester21`–`tester23` for prod smoke.
- `scripts/run-k6.ps1`: Runs `grafana/k6:latest` in Docker and exports summaries to `backend/perf/results/`.
- `k6/*.js`:
  - `baseline.js`: Read-only baseline (local P2-1 / prod smoke P3-1).
  - `load-peak.js`: Ramping VU 10 -> 30 -> 50, 80% read + 20% create/patch/delete write mix (P2-2). Set `QUICK=true` for a short rehearsal.
  - `spike.js`: VU 10 -> 100 -> 150 -> 10 recovery (P2-3, local only).
  - `concurrency.js`: Parallel `consume`, `cook`, and `shared-recipes/save` race tests with post-run quantity check (P2-4, local only).
  - `db-pool.js`: VU 30 general + VU 20 heavy queries against HikariCP max 10 (P2-5 / B9, local only).
  - `events-burst.js`: 100 req/s x 60s to `/api/v1/user/events` (P1-4 / B6, local only).
  - `upload-oom.js`: 30 concurrent 9.6MB JPEG multipart uploads to `/api/v1/user/receipts` (local only).
  - `ocr-scan-oom.js`: 30 concurrent 9.6MB JPEG uploads to `/api/v1/user/receipts/scan` against `perf-mock-gemini` (P1-6 / B8, local only).
  - `ai-recipe-isolation.js`: 15 VU delayed AI recipe generation alongside 20 VU read traffic to verify HikariCP/OSIV isolation (local only).
  - `meal-plan-queue.js`: 10 concurrent `/api/v1/user/meal-plans/generate` requests to verify 3-worker queue throughput (P1-2 / B2, local only).

## Local 2GB Docker workflow

Run from the repository root:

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

# 5. Run k6 scenarios (check `docker stats remake-perf-backend` in parallel)
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script baseline
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script load-peak
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script spike
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script concurrency
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script db-pool
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script events-burst
powershell -ExecutionPolicy Bypass -File .\backend\perf\scripts\run-k6.ps1 -Script upload-oom

# 6. Tear down and wipe perf volumes
docker compose -f backend/perf/docker-compose.perf.yml down -v
```

## Shared server smoke workflow (read-only baseline)

Coordinate with the deployment owner first, then run only `baseline`:

```powershell
.\backend\perf\scripts\issue-tokens.ps1 -Mode prod -TestAccountPasscode "<passcode>"
.\backend\perf\scripts\run-k6.ps1 -Script baseline -Target prod -ExtraEnv @{ VUS = "2"; DURATION = "45s" }
```
