# Metrics SQL (M00–M20)

> Korean version for developers: [`docs/developer/metrics-sql.md`](../developer/metrics-sql.md)

Read-only SQL for the 21 product metrics in [`spec/events.md`](spec/events.md) § Metrics (issue #186 / WBS 8.4).

## Scope

| In scope | Out of scope |
| --- | --- |
| SQL for M00–M20 against `events` | Admin APIs / dashboard UI (#93, #117) |
| `is_seed = false` only (real traffic) | Demo seed generator — see [`demo-seed.md`](demo-seed.md) (#187) |
| Period window `[period_from, period_to)` | `event_daily_stats` table (removed from ERD) |
| Denominator 0 → rate `NULL` | Changing event names or formulas |

Formulas and event names come only from `spec/events.md`. Do not invent alternate definitions.

## Files

| Path | Role |
| --- | --- |
| [`backend/sql/metrics/core_metrics_m00_m20.sql`](../../backend/sql/metrics/core_metrics_m00_m20.sql) | One file, one SELECT (or small group) per metric |

## How to run

1. Connect to the app PostgreSQL (local: `backend/docker-compose.yml` + `backend/.env`).
2. Open `backend/sql/metrics/core_metrics_m00_m20.sql`.
3. Set `period_from` / `period_to` in the `params` CTE of the block you run (Korea local timestamps, half-open interval). M15 also has `as_of`: only signups whose confirmation day is before that date are in the denominator.
4. Run **one metric block at a time** (the file is not a single script).

Period presets (same meaning as admin APIs 61–63):

| Preset | `period_from` | `period_to` |
| --- | --- | --- |
| `TODAY` | today 00:00 | tomorrow 00:00 |
| `LAST_7_DAYS` | 7 days ago 00:00 | today 00:00 (or “now” truncated to day) |
| `LAST_30_DAYS` | 30 days ago 00:00 | today 00:00 |

Example with `psql`:

```bash
psql "$DATABASE_URL" -f backend/sql/metrics/core_metrics_m00_m20.sql
# Prefer copying one WITH…SELECT block into an interactive session after editing params.
```

## Metric checklist

| ID | Name | Main events | Notes |
| --- | --- | --- | --- |
| M00 | Used-before-expiry rate | E25–E27 | `ROLLUP` includes overall + per `category_code` |
| M01 | Onboarding within 24 h | E11–E13 | Extra query for step drop-off |
| M02 | First ingredient within 24 h | E11, E22 | |
| M03 | OCR success rate | E30, E31 | Business fails counted separately |
| M04 | OCR edit rate | E34, E76 | `(edited+deleted)/ocr_item_count` |
| M05 | Receipt vs manual time | E22, E34 | Medians; ratio `NULL` if no manual samples |
| M06 | Expiry notification view | E66–E68 | Same calendar day via `occurred_at::date` (KST local `timestamp`) |
| M07 | Expiring-ingredient use | E25–E27 | `danger`/`soon` (+ all expired) |
| M08 | Generate → cook | E40, E49 | Distinct `recipe_id` |
| M09 | AI success by kind | E40/41, E53/54, E80/81 | Shortage codes: `NO_INGREDIENTS` + `MEAL_PLAN_NO_INGREDIENTS` |
| M10 | Duration p50/p95 | same as M09 + OCR | `duration_ms` |
| M11 | Meal plan → slot open | E53, E58 | Within 7 days |
| M12 | Cart → fridge | E34, E62, E65, E82 | User deletes secondary |
| M13 | Shared write completion | E71, E72 | |
| M14 | Shared save / report | E44, E70, E74 | `save_source=shared` |
| M15 | D1, D7, WAU | E01, E11 | Cohort by signup day. Denominator is signups whose confirmation day is before `as_of`; rate is `NULL` if none |
| M16 | Calls + quota | E07, E30/31, E40/41, E53/54, E75, E80/81 | |
| M17 | Core + receipt funnel | E09, E11, E13, E22, E40, E49, E28, E34 | Unique users |
| M18 | Discarded cost | E26 | `has_price=true` sum |
| M19 | Pattern usage | E35, E38 | |
| M20 | Error exposure | E02, E03 | By `error_code` × `screen_name`; rate = errors / `screen_viewed` for that `screen_name` |

## Verification examples

| Check | Expected |
| --- | --- |
| Empty `events` | Counts 0, every rate `NULL` |
| Only `is_seed = true` rows in the window | Same as empty for these queries |
| Add one real `ingredient_used` and one `ingredient_discarded` | M00 overall rate `0.5` |
| Denominator 0 (e.g. no `shared_recipe_viewed`) | M14 rates `NULL` |
| Withdrawn user still has `user_id` on events | Still counted (no FK; by design) |

## SQL complete vs data complete

Finishing this file means the **queries** match the contract. It does **not** mean every CLIENT event is already emitted (#332) or that a demo DB already ran the seed. To load `is_seed = true` rows for a talk, follow [`demo-seed.md`](demo-seed.md) (#187). Link missing emitters to their issues; do not weaken filters or rename events to make charts look full.

Admin APIs 61–63 should reuse the same formulas later; this work does not implement those endpoints.
