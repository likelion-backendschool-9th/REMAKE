# Demo seed and demonstration scenario

> Korean version for developers: [`docs/developer/demo-seed.md`](../developer/demo-seed.md)

Issue #187 / WBS 8.5. Fake accounts, domain rows, and `events.is_seed = true` rows so a demo can show core flows and M00–M20 without real traffic. Distinct from Flyway reference data (#60: categories / catalog).

## Scope

| In scope | Out of scope |
| --- | --- |
| Demo users, fridge, receipt, recipes, meal plan, cart, share, notifications | Production auto-apply (not a Flyway migration) |
| Seed events with `is_seed = true` | Admin KPI APIs / dashboard (#93, #117) |
| Idempotent re-run + local/demo env guard | Real OAuth secrets, real Toss billing keys |
| Scenario doc (UI path + metrics SQL + weekly reward job) | Treating markup alone as API-complete (#283–#286) |

## Files

| Path | Role |
| --- | --- |
| [`backend/sql/demo/seed_demo.sql`](../../backend/sql/demo/seed_demo.sql) | Cleanup + insert (one transaction) |
| [`backend/sql/demo/verify_seed_excluded.sql`](../../backend/sql/demo/verify_seed_excluded.sql) | Confirms seed rows exist and `is_seed = false` M00 ignores them |
| [`backend/sql/demo/run_demo_seed.sh`](../../backend/sql/demo/run_demo_seed.sh) | Loads `backend/.env`, refuses prod profile/env, runs both SQL files |

## Environment separation

- Scripts live under `backend/sql/demo/` and are **never** applied by Flyway.
- `run_demo_seed.sh` exits if `SPRING_PROFILES_ACTIVE` contains `prod` or `REMAKE_ENV` is `prod` / `production`. `DEMO_SEED_ALLOW_PROD=1` only bypasses that shell check; SQL guards still apply.
- Non-local `DB_HOST`, or any active non-demo social user (including via SSH tunnel to `localhost`), requires `DEMO_SEED_CONFIRM_DB` equal to `DB_HOST:DB_PORT/DB_NAME` (full form only — `DB_NAME` alone is not enough).
- SQL also stops if `provider = 'TEST'` users exist (#376), or if there are 30+ non-`demo-seed-*` users.
- Cleanup deletes only this script’s events (`app_version = 'demo-seed'` / `session_id LIKE 'demo-seed-%'`), not other `is_seed` rows (e.g. #376 test-account seeds).
- Do not commit secrets. Demo emails are null; login uses OAuth mock codes (below).

## How to run

1. Start local Postgres (`backend/docker-compose.yml`) and migrate once so schema + #60 reference data exist (boot the app, or run Flyway against that DB).
2. From the repo root:

```bash
chmod +x backend/sql/demo/run_demo_seed.sh
./backend/sql/demo/run_demo_seed.sh
```

The script uses host `psql` when available; otherwise it pipes SQL into the `remake-postgres` Docker container (the log says so explicitly).

3. Re-running deletes prior `demo-seed-*` users (and their domain rows) and this script’s events, then inserts again.

## Demo accounts

Local profile defaults to `remake.oauth.mock-enabled=true`: the OAuth `code` becomes `provider_user_id`.

| `provider_user_id` / mock `code` | Role | Purpose |
| --- | --- | --- |
| `demo-seed-main` | USER / BASIC | Fridge, receipt, recipe, meal plan, cart, share author (account older than W-2) |
| `demo-seed-peer` | USER / BASIC | Shared-recipe saves (ranking signal; account older than W-2) |
| `demo-seed-new` | USER / BASIC | Recent signup / onboarding only (M01, M02, M15 in the 7-day window) |
| `demo-seed-admin` | ADMIN / BASIC | Operator entry (`role` on profile); no admin metrics API yet |

Example:

```http
POST /api/v1/public/auth/oauth/kakao
Content-Type: application/json

{ "code": "demo-seed-main", "redirectUri": "http://localhost:3000" }
```

## Data checklist (what the seed covers)

| Area | Seed content | Metrics touched |
| --- | --- | --- |
| Auth / onboarding | Signup + steps + completed; later login / `app_opened` | M01, M02, M15, M17 |
| Fridge | ~15 ingredients (receipt + manual; danger/soon/ok), use/discard logs | UI + M00, M05, M07, M18 |
| Receipt | 12 receipts (`DEMO-RCPT-001`…); scan success/fail, edit, save, abandon, list, pattern events | M03–M05, M19 |
| Recipe / cook | Quick/custom recipes; 12 saved (anchor “데모 닭가슴살 덮밥”); cook complete; one AI fail event | M08–M10, M16, M17 |
| Meal plan | Completed 5-day plan; 10+ breakfast/dinner slots; replace success/fail events | M09–M11, M16 |
| Cart | ~12 shortage items (anchor 애호박); view/move/delete events | M12 |
| Notifications | ~12 rows (unread expiry-soon mix + meal-plan completed); banner/list events | M06 |
| Share / reward | 10 shared posts (W-2 settled+rewarded, W-1, W0 + volume); peer saves; E75 | M13, M14, M16 |
| Errors / quota | `quota_exceeded`, `error_shown` | M16, M20 |

## Verify seed exclusion

After seed, `verify_seed_excluded.sql` should show `has_seed_rows = true` and `seed_has_m00_events = true`. The contract column that matches [`metrics-sql.md`](metrics-sql.md) (`is_seed = false`) stays empty/`NULL` when the DB has no real traffic — same as “only seed in the window” in that doc.

To eyeball M00–M20 with **real** filters, open [`backend/sql/metrics/core_metrics_m00_m20.sql`](../../backend/sql/metrics/core_metrics_m00_m20.sql); seed rows must not change results. To inspect seed-only charts for a talk, temporarily remove the `is_seed = false` predicate in a **scratch** copy — never commit that change.

## Demonstration sequence

### A. Product walkthrough (UI)

1. Mock-login as `demo-seed-main`.
2. Fridge list: expiring items and categories.
3. Receipt list / detail for `DEMO-RCPT-001`; spending pattern screen.
4. Saved recipes → open “데모 닭가슴살 덮밥” → cook deduct path (or generate live if Gemini key is set).
5. Meal calendar for today (breakfast/dinner slots).
6. Cart list (애호박 from meal-plan shortage).
7. Notifications: unread expiry-soon.
8. Ranking / shared detail for “시연용 …” posts.
9. Optional: mock-login as `demo-seed-admin` and open operator entry (markup; APIs #93/#117 still held).

### B. Metrics SQL talk

1. Run the seed.
2. Run `verify_seed_excluded.sql`.
3. Run selected blocks from `core_metrics_m00_m20.sql` with `LAST_7_DAYS` params → rates `NULL` / counts 0 while only seed exists.
4. Explain that production dashboards must keep `is_seed = false` (or `excludeSeed=true` on future admin APIs).
5. Some older share/recipe seed events sit on Monday-relative dates; depending on the weekday you run the seed, a few may fall outside `LAST_7_DAYS`. Prefer `LAST_30_DAYS` for the talk, or note that some rates can look empty. W0 publish events stay inside the current week.

### C. Weekly reward job

**Already seeded (static):** week starting `date_trunc('week', CURRENT_DATE) - 14` (W-2) has `shared_recipe_weekly_settlements`, rank 1 for “시연용 된장찌개”, `generation_quota_grants` (+10), and `weekly_reward_granted` (seed event).

**Live job via next Monday’s scheduler (optional):**

1. The Monday 00:00 KST job settles **only the previous calendar week**. It does not backfill older unsettled weeks, and empty weeks are still marked settled.
2. This seed therefore puts a QUICK recipe (“데모 주간 볶음밥”), shared post (“시연용 계란볶음밥”), and peer save in **the current week (W0)** with timestamps between this Monday 00:00 and now (never in the future), and **no** settlement row.
3. On the **next** Monday 00:00, the scheduler settles that W0 (then “last week”), writes ranks/rewards, and emits **non-seed** `weekly_reward_granted`.
4. W-1 (“시연용 닭가슴살 덮밥”) is sample data only. To settle it inside the current week you must call `FinalizeWeeklyRankingUseCase.finalizePreviousWeek()` from a local test/tooling while that week is still “previous” — there is no admin API. Do not delete settlement rows on production.

### D. Subscription demo

Use Toss **test** keys / local `remake.toss.mock-enabled=true` through the normal checkout UI (#170). This seed does **not** insert billing keys or subscription rows (avoids encrypted-key mismatches).

## Related docs

- [`metrics-sql.md`](metrics-sql.md) — M00–M20 read-only SQL (#186)
- [`spec/events.md`](spec/events.md) — event and metric contracts
- [`backend-convention.md`](backend-convention.md) — weekly ranking job schedule
