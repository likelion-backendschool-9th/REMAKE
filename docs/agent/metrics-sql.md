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
| [`backend/sql/metrics/usability_test_tasks.sql`](../../backend/sql/metrics/usability_test_tasks.sql) | Usability test task results (#378), see [Usability test tasks](#usability-test-tasks-378) |
| [`backend/sql/metrics/usability_test_satisfaction.sql`](../../backend/sql/metrics/usability_test_satisfaction.sql) | Usability test satisfaction scores (#441), see [Usability test satisfaction](#usability-test-satisfaction-441) |
| [`backend/sql/metrics/usability_test_bug_reports.sql`](../../backend/sql/metrics/usability_test_bug_reports.sql) | Usability test bug reports (#460), see [Usability test bug reports](#usability-test-bug-reports-460) |
| [`backend/sql/metrics/usability_test_event_check.sql`](../../backend/sql/metrics/usability_test_event_check.sql) | Usability test event check: all 80 events and common fields (#196), see [Usability test event check](#usability-test-event-check-196) |
| [`backend/sql/ops/usability_test_round2_cleanup.sql`](../../backend/sql/ops/usability_test_round2_cleanup.sql) | Not a metric: deletes tester01–20 data before the 2nd round (writes, ends in ROLLBACK), see [Before the 2nd round: tester cleanup](#before-the-2nd-round-tester-cleanup) |

## How to run

1. Connect to the app PostgreSQL (local: `backend/docker-compose.yml` + `backend/.env`).
2. Open `backend/sql/metrics/core_metrics_m00_m20.sql`.
3. Set `period_from` / `period_to` in the `params` CTE of the block you run (Korea local timestamps, half-open interval). M15 also has `as_of`: only signups whose confirmation day is before that date are in the denominator.
4. Run **one metric block at a time** (the file is not a single script).
5. `testers_only` in the same `params` CTE: `false` (default) counts every user, same as admin APIs 61–63. Set it to `true` to count only usability test accounts tester01–20 (`users.provider = 'TEST'`, the same accounts as the `usability_test_*.sql` files). Use `true` for the test days (12/2 round 1, 12/7 round 2), so real accounts used that day (production login checks) and the smoke/spare accounts tester21–24 are left out. A one-day test leaves long-window metrics such as M15 retention empty.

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

## Usability test tasks (#378)

`usability_test_tasks.sql` counts the 12/2 first-round tasks (① AI recipe, ② receipt registration, ③ AI meal plan, the order testers do them since 2026-12-01) per group. Unlike M00–M20 it is limited to test accounts.

| Rule | Value |
| --- | --- |
| Accounts | `users.provider = 'TEST'`, `provider_user_id` `tester01`–`tester20` only. Group developer = 01–10, general = 11–20. `tester21`–`tester24` (smoke, spare) and real users are never counted |
| Seed | `is_seed = false` only |
| Window | `[period_from, period_to)` in each block, default 12/2 whole day (Korea local time). Run once per window if groups start at different times |
| Blocks | U1 attempted / success / abandoned / elapsed seconds per task and group, U2 failure reasons by `error_code`, U3 per-tester detail, U4 check that the task events exist, U5 server processing time per task and group (`duration_ms`), U6 AI recipe progress per group (generated → cooked → deducted) |

Task events: start `receipt_scan_started` / `recipe_generate_started` / `meal_plan_generate_started` (CLIENT), success `receipt_saved` / `recipe_generated` / `meal_plan_generated`, failure `receipt_scan_failed` / `recipe_generate_failed` / `meal_plan_generate_failed` (SERVER). Task ② (receipt) also reports `receipt_scan_succeeded` (E30) as a mid step.

Reading the numbers:

- Attempted = the user has a start event. If CLIENT start events are missing, attempted is 0; use `result_users` (users with any success or fail event).
- Abandoned = started without a success event. `abandoned_with_fail` means a failure was shown; `abandoned_no_result` means no result event at all.
- Elapsed seconds = first start to first success. The start is the device clock and the success is the server clock, so negative values (clock skew) are left out of median / min / max and counted in `clock_skew_users` (start to success) and `mid_clock_skew_users` (start to E30).
- A user who retried counts once.
- If `receipt_saved` (E34) is not deployed, task ② (receipt) has 0 successes and every user who started shows as abandoned. Read the scan success (E30) as the success: `mid_step_users`, `mid_among_attempted`, and `mid_median_sec` / `mid_min_sec` / `mid_max_sec` (start to E30).
- `success_among_attempted` = users with both a start and a success event. Write "M of the N who attempted" with `attempted_users` and this column; `success_users` can exceed `attempted_users` when a CLIENT start event is lost.
- For a smoke run on `tester21`–`tester24`, the group label shows "일반인" (general); ignore it, the counts are right.
- Failure reasons (U2): `OCR_UPSTREAM_ERROR`, `OCR_TIMEOUT`, `AI_UPSTREAM_ERROR`, `AI_TIMEOUT`, `INTERNAL_ERROR` (the meal-plan job's unexpected exception), `SERVICE_UNAVAILABLE` are "server / upstream failure", `AI_INVALID_RESPONSE` is "AI response validation failure", everything else is "user / business rejection".
- Write results as "M of N people". With 10 per group, small gaps mean nothing.
- Server processing time (U5): `duration_ms` of the SERVER result events, split into success and failure: receipt OCR (`receipt_scan_succeeded` / `receipt_scan_failed`), AI recipe generate and regenerate (`recipe_generated` / `recipe_generate_failed`), AI meal-plan job from accept to job end (`meal_plan_generated` / `meal_plan_generate_failed`). It is the server's time per request, not the tester's wait on screen (U1). It compares the 1st and 2nd round with the same SQL (#436 B3). Gemini speed changes with the time of day and the free quota, so read `median_sec` and `p95_sec` with the server-side failures in U2. Rows without a numeric `duration_ms` are left out of the times and counted in `no_duration_events`.

- AI recipe progress (U6): following #369, the recipe task is reported as stages, e.g. "18 generated, 17 deducted". Per group it counts users who started (`recipe_generate_started`), got a recipe (`recipe_generated`), pressed cook complete (`cook_completed`), and deducted. Deducted = `cook_completed` with `deducted_count` >= 1 and `from_meal_plan` not true, the same rule as the test screen's task check (#491); any recipe counts. `stopped_after_generate` = generated but never deducted, `meal_plan_cook_only` = cooked from the meal plan and never cooked any other recipe (a user who also cooked another recipe with 0 deducted is not counted), `median_generate_to_deduct_sec` = first `recipe_generated` to first deduction (both server clock). A user whose first deduction came before their first `recipe_generated` (cooked a saved recipe first) is left out of this median; this is rare in the test flow.

## Usability test satisfaction (#441)

`usability_test_satisfaction.sql` reads the scores and per-task reviews testers saved after finishing the three tasks (`test_satisfaction_scores`, `test_satisfaction_reviews`, see the ERD). Like `usability_test_tasks.sql` it is limited to test accounts.

| Rule | Value |
| --- | --- |
| Accounts | `users.provider = 'TEST'`, `provider_user_id` `tester01`–`tester20` only. Group developer = 01–10, general = 11–20. `tester21`–`tester24` are never counted |
| Round | `round_no` in each block, default 1 (12/2). 2 is the 12/7 test. The server decides the round from the date. S6 also has `period_from`·`period_to`: for round 2 change them to 2026-12-07 ~ 2026-12-08 as well |
| Blocks | S0 rows tester01–20 already have before the test (should be 0), S1 answered users, average, and 1–5 distribution per question and group, S2 questions answered per tester (find who skipped the form), S3 average per task and group (testers who answered all 4 questions of the task), S4 rows with a question code outside the 12 (should be empty), S5 per-task review text with the tester and group, S6 scores next to the three task success events per tester |

Reading the numbers:

- Scale 1 (not at all) to 5 (very much). A higher average is better. Questions are grouped by task in the order testers do them: `recipe_*` ① AI recipe, `receipt_*` ② receipt, `meal_*` ③ AI meal plan.
- Run S2 first. A tester who did not open the form has no rows, so S1 averages count only the people who answered.
- Write results as "average X.X from N people". With 10 per group, small gaps mean nothing.
- Review text (S5) is free text. A tester may type personal data by mistake, so read it in the SQL client and do not paste it into issues or chats as it is.
- The screen does not check that the tester finished the tasks before saving scores (the "완료" check is the tester's own tap, and `/test/rating` can be opened by address). Use S6 (`all_tasks_succeeded`) to separate scores from testers who finished all three tasks from the rest, and say which set a result uses.
- Before the test (before 12/2), run S0 on the production DB. The server saves every date before 12/7 as round 1, so a score saved earlier by anyone using `tester01`–`tester20` counts as round 1, and that tester is sent to the "already finished" notice (`/test/rating/finished`, #472) instead of the input screen. If S0 shows rows, delete them only after the team agrees: `DELETE FROM test_satisfaction_scores WHERE user_id IN (SELECT id FROM users WHERE provider = 'TEST' AND provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$')`, and the same for `test_satisfaction_reviews`. `tester21`–`tester24` are never counted, so smoke runs with them are safe.

## Usability test bug reports (#460)

`usability_test_bug_reports.sql` reads the bug reports testers send from the "버그 신고" sheet during the test (`test_bug_reports`, see the ERD). Like the other usability test files it is limited to test accounts.

| Rule | Value |
| --- | --- |
| Accounts | `users.provider = 'TEST'`, `provider_user_id` `tester01`–`tester20` only. Group developer = 01–10, general = 11–20. `tester21`–`tester24` are never counted |
| Round | `round_no` in each block, default 1 (12/2). 2 is the 12/7 test. The server decides the round from the date |
| Blocks | B0 reports tester01–20 already have before the test (should be 0), B1 every report of the round (severity, page, text, tester, group), most severe first, B2 reports and testers per severity and group, B3 reports per page (path without the query) and severity |

Reading the results:

- The tester picks the severity (`critical` can't use the app, `high` couldn't finish this feature, `medium` works but looks wrong, `low` text or layout looks wrong, #369). Re-check it as a team before filing an issue.
- The text is free input. A tester may type personal data by mistake, so read it in the SQL client and do not paste it into issues or chats as it is. Write the symptom in your own words when filing an issue.
- Every send is a row, so the same problem may appear twice. B1 lists them by tester and time.
- If the server save failed, the report stays only on that device's `/test` list, marked "서버 저장 안 됨". Before a device is reset, open `/test` on it and copy only those reports; the others are already in the table.
- Before the test (before 12/2), run B0 on the production DB. If it shows rows, delete them only after the team agrees: `DELETE FROM test_bug_reports WHERE user_id IN (SELECT id FROM users WHERE provider = 'TEST' AND provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$')`.

## Usability test event check (#196)

`usability_test_event_check.sql` checks that the test produced the events it should, so missing or doubled events can be fixed and deployed before the 2nd round (12/7). U4 in `usability_test_tasks.sql` checks only the 10 task events; this file covers all 80 events of [`spec/events.md`](spec/events.md) and the common fields. It uses the same accounts, seed filter, and window as `usability_test_tasks.sql`.

| Rule | Value |
| --- | --- |
| Accounts | `users.provider = 'TEST'`, `provider_user_id` `tester01`–`tester20` only. For a smoke run on `tester21`–`tester24`, change the `testers` filter (the commented line) |
| Seed / window | `is_seed = false`, `[period_from, period_to)` in each block, default 12/2 whole day (Korea local time). Events without `user_id` (before login) are not counted |
| Blocks | V1 rows and users per event (all 80, plus names not in the contract), V2 duplicate suspects per event, V3 one row per duplicate case (tester, time, gap), V4 common fields left empty per event, V5 personal data suspects in properties, V6 send delay per source |

Reading the results:

- V1: 0 rows for an event the testers' flow passes through means the event is missing. Check the screen's `track()` (CLIENT) or the server emission point (SERVER). Events of screens the test does not use (subscription, account deletion, sharing, report) can be 0. `wrong_source_rows` must be 0, and there must be no `not in contract` row.
- V2 and V3: `exact_dup_rows` = a row equal to the previous one with the same `occurred_at`, usually a CLIENT batch sent twice. `near_dup_rows` = the same event and properties again within 2 seconds; for SERVER this means one action was recorded twice. Some repeats are real (a double tap, the same screen opened again), so check the cases in V3 before filing an issue.
- V4: SERVER events take `platform` and `app_version` from the same request's `X-Client-Platform` / `X-App-Version` headers (since the #196 COM-15 fix; events stored before it have them empty). Scheduled and async jobs have no request, so these stay empty there, and SERVER `session_id` is always empty. No metric in `core_metrics_m00_m20.sql` uses these columns. `screen_null_unexpected` counts SERVER rows without a screen, except the events the code records without one (scheduled and async jobs, and E89).
- V5: every column should be 0. Only the property key and the row count are shown. Open a row by `first_event_id` only if needed, and do not paste property values into issues or chats.
- V6: CLIENT events are sent in batches, so a few seconds of delay is normal. `negative_rows` = the device clock is ahead of the server. `over_10min_rows` = events held on the device (offline, closed tab) and sent later.

Checked on the local DB with the 12/2 events of `tester01`: every block runs, and V4 shows the three SERVER events (E09, E11, E13) without `session_id`, `platform`, and `app_version`. With fake rows in a rolled-back transaction, V1 listed a name outside the contract, V2 and V3 caught an exact duplicate and a 1-second duplicate, and V5 caught a value with `@` and Hangul and a nested value.

## Before the 2nd round: tester cleanup

`backend/sql/ops/usability_test_round2_cleanup.sql` deletes what tester01–20 made in the 1st round (12/2) and puts back the 15 seed fridge ingredients, so the 2nd round (12/7) starts from the same state with the same accounts. It is the only file here that writes, so it lives in `backend/sql/ops/`, not `metrics/`.

| Rule | Value |
| --- | --- |
| Deletes | Recipes (with saved and shared copies, including other users' saves of a tester recipe), meal plans, receipts and the same-receipt guard (`receipt_first_applications`), ingredients and their logs, manual expenses, cart, notifications, generation usage (`usage_logs`) |
| Keeps | `users`, `events`, satisfaction scores and reviews (unless `reset_score_round` is set), bug reports (split by `round`), onboarding, plans, admin grants |
| Targets | `tester_pattern` (default tester01–20). `'^tester(0[1-9]\|1[0-9]\|2[0-4])$'` also cleans the smoke/spare accounts tester21–24 |
| Scores (optional) | `reset_score_round` (default `NULL`, keep all). Set to 1 or 2 to delete that round's satisfaction scores and reviews so testers can submit that round again |
| Images | Receipt and shared-recipe images go to the deletion queues (`receipt_image_deletions`, `shared_recipe_photo_deletions`), as the app does |
| Seed | Same 15 ingredients as the former test-account fridge seed (#376, removed in #717) (10 foods + 5 basic seasonings); expiry dates count from `seed_base_date` (default 2026-12-07) |

Why:

- The /test meal-plan task is checked automatically as soon as the calendar shows a meal (#453). If the 1st-round plan is still there, a 2nd-round tester gets the check and the "평가하기" toast (#472) before making a new plan.
- The meal-plan quota is monthly, and the same receipt image is refused a second time, so without the cleanup the 2nd round would not match the 1st.
- The rating page sends a tester who already saved all 12 scores of the current round to the "already finished" notice (#472). The server picks the round by date (round 2 from 2026-12-07), so the 2nd round starts empty without deleting anything. Set `reset_score_round` only to let testers submit a round again (e.g. 1, for scores saved while checking the accounts before the 1st round). Do not set 1 once real 1st-round results exist: they are deleted.

Running it:

1. Save the 1st-round results first (`usability_test_tasks.sql`, `usability_test_satisfaction.sql`, `usability_test_bug_reports.sql`).
2. Check `SHOW timezone;` is `Asia/Seoul`. In step 0 of the file, set `seed_base_date` to the day testers use the accounts and, if needed, `tester_pattern` and `reset_score_round`.
3. Run the whole file on the production DB. It ends in `ROLLBACK`. Step 0 must show 0 for both blockers, and the last result must show 15 ingredients and 0 for everything else per tester (and 0 scores and reviews for `reset_score_round`). Then change `ROLLBACK` to `COMMIT` and run it again. Get the team's agreement before committing.
4. Clear `/test` on the testers' devices (browser storage `remake.test.session`).

Checked on the local DB in a rolled-back transaction (4 real users relabeled as tester01–04), when the seed was still 10 ingredients: every tester ended with 10 ingredients and 0 other rows, and `events`, `users`, and other users' recipes and ingredients did not change.
