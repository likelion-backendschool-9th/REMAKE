-- Usability test task results (issue #378, 12/2 first round).
-- Read-only SELECTs on `events` + `users`. Event names and properties come from docs/agent/spec/events.md.
-- Do not rename events. This file does not replace the all-user metrics in core_metrics_m00_m20.sql (#186).
--
-- Who is counted
-- - users.provider = 'TEST' and provider_user_id tester01..tester20 only.
--   Group 개발자 = tester01-10, group 일반인 = tester11-20. tester21-24 (smoke/spare) and real users are never counted.
-- - events.is_seed = false (the test accounts' fridge seed ingredients are is_seed = true).
-- - Events inside [period_from, period_to) only (Korea local timestamps, same as the other metric SQL).
--
-- How to run
-- 1. In every block, edit period_from / period_to (default: 2026-12-02 whole day). If groups start at
--    different times, run the block once per time window and write the group's own window.
-- 2. For a 12/1 smoke run on tester21-24 only, change the tester filter in `testers` to the
--    smoke range (the commented line), then change it back.
-- 3. Run one block at a time (psql, DBeaver). U5 (server processing time) is for the round-to-round comparison.
--    U6 (AI recipe progress) gives the recipe task stages, "생성까지 N명, 차감까지 M명" (#369).
--    Write results as "N명 중 M명" (10 per group, so small gaps mean nothing).
--
-- Task definition (start CLIENT -> success SERVER, fail SERVER)
--   (task order is the order testers do them, 2026-12-01: AI recipe -> receipt -> AI meal plan)
--   1 AI recipe   recipe_generate_started     -> recipe_generated / recipe_generate_failed
--   2 receipt     receipt_scan_started        -> receipt_saved (E34), mid step receipt_scan_succeeded (E30) / receipt_scan_failed (E31)
--   3 AI mealplan meal_plan_generate_started  -> meal_plan_generated / meal_plan_generate_failed
--
-- Reading the numbers
-- - 시도(attempted) = the user has a start event. If the CLIENT start events are missing (#332 not deployed),
--   attempted is 0 and only success / fail user counts are meaningful: `result_users` counts users with any
--   success or fail event so the gap is visible.
-- - 성공(success) = the success event exists in the window. 이탈(abandoned) = started but no success event.
--   Of those, with_fail = a fail event exists (the app showed a failure), no_result = no result event at all
--   (the user stopped, or the server never finished).
-- - Elapsed seconds = first start -> first success. The start is the device clock and the success is the
--   server clock, so a small negative value is clock skew: negative values are left out of the median / min / max
--   and counted in clock_skew_users (start -> success) and mid_clock_skew_users (start -> E30).
-- - A user who retried is counted once (first start, first success).
-- - Task 2 (receipt): if receipt_saved (E34) is not deployed (#102), success_users is 0 and everyone who started shows as
--   abandoned. Then read the scan success (E30) instead: mid_step_users, mid_among_attempted and the mid_*_sec columns
--   (start -> E30) are the numbers to report.
-- - success_among_attempted = users with both a start and a success event. Write "시도한 N명 중 M명" with attempted_users
--   and this column; success_users can be larger than attempted_users when a CLIENT start event is lost.
-- - Smoke run on tester21-24: the group label shows 일반인 for them. Ignore the group name, the counts are right.
-- - Server-side failures (OCR_UPSTREAM_ERROR, OCR_TIMEOUT, AI_UPSTREAM_ERROR, AI_TIMEOUT, INTERNAL_ERROR,
--   SERVICE_UNAVAILABLE) are separated from AI_INVALID_RESPONSE (AI output failed validation) and from the
--   user / business rejections (everything else). INTERNAL_ERROR is what the meal-plan job records for an unexpected exception.

-- =============================================================================
-- U1. Per task and group: attempted / success / abandoned / elapsed seconds
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
tasks(task_no, task_name, start_event, success_event, fail_event, mid_event) AS (
	VALUES (1, '① AI 레시피',   'recipe_generate_started',    'recipe_generated',    'recipe_generate_failed',     NULL),
	       (2, '② 영수증 등록',  'receipt_scan_started',       'receipt_saved',       'receipt_scan_failed',        'receipt_scan_succeeded'),
	       (3, '③ AI 식단표',   'meal_plan_generate_started', 'meal_plan_generated', 'meal_plan_generate_failed',  NULL)
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.user_id, e.event_name, e.occurred_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
),
user_task AS (
	SELECT t.user_id, t.grp, k.task_no, k.task_name,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = k.start_event)   AS start_at,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = k.mid_event)     AS mid_at,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = k.success_event) AS success_at,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = k.fail_event)    AS fail_at
	FROM testers t
	CROSS JOIN tasks k
	LEFT JOIN ev v ON v.user_id = t.user_id
	              AND v.event_name IN (k.start_event, k.mid_event, k.success_event, k.fail_event)
	GROUP BY t.user_id, t.grp, k.task_no, k.task_name
),
timed AS (
	SELECT *, EXTRACT(EPOCH FROM (success_at - start_at)) AS elapsed_sec,
	       EXTRACT(EPOCH FROM (mid_at - start_at)) AS mid_elapsed_sec
	FROM user_task
)
SELECT
	task_no, task_name, COALESCE(grp, '전체') AS grp,
	COUNT(*) AS testers,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL) AS attempted_users,
	COUNT(*) FILTER (WHERE success_at IS NOT NULL) AS success_users,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL AND success_at IS NOT NULL) AS success_among_attempted,
	COUNT(*) FILTER (WHERE mid_at IS NOT NULL) AS mid_step_users,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL AND mid_at IS NOT NULL) AS mid_among_attempted,
	COUNT(*) FILTER (WHERE success_at IS NOT NULL OR fail_at IS NOT NULL) AS result_users,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL AND success_at IS NULL) AS abandoned_users,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL AND success_at IS NULL AND fail_at IS NOT NULL) AS abandoned_with_fail,
	COUNT(*) FILTER (WHERE start_at IS NOT NULL AND success_at IS NULL AND fail_at IS NULL) AS abandoned_no_result,
	COUNT(*) FILTER (WHERE elapsed_sec < 0) AS clock_skew_users,
	COUNT(*) FILTER (WHERE mid_elapsed_sec < 0) AS mid_clock_skew_users,
	percentile_cont(0.5) WITHIN GROUP (ORDER BY elapsed_sec) FILTER (WHERE elapsed_sec >= 0) AS median_sec,
	MIN(elapsed_sec) FILTER (WHERE elapsed_sec >= 0) AS min_sec,
	MAX(elapsed_sec) FILTER (WHERE elapsed_sec >= 0) AS max_sec,
	percentile_cont(0.5) WITHIN GROUP (ORDER BY mid_elapsed_sec) FILTER (WHERE mid_elapsed_sec >= 0) AS mid_median_sec,
	MIN(mid_elapsed_sec) FILTER (WHERE mid_elapsed_sec >= 0) AS mid_min_sec,
	MAX(mid_elapsed_sec) FILTER (WHERE mid_elapsed_sec >= 0) AS mid_max_sec
FROM timed
GROUP BY GROUPING SETS ((task_no, task_name, grp), (task_no, task_name))
ORDER BY task_no, (grp IS NULL), grp;  -- 전체 row last

-- =============================================================================
-- U2. Failure reasons per task and group (error_code), server side vs user / business
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
fails(task_no, task_name, fail_event) AS (
	VALUES (1, '① AI 레시피',  'recipe_generate_failed'),
	       (2, '② 영수증 등록', 'receipt_scan_failed'),
	       (3, '③ AI 식단표',  'meal_plan_generate_failed')
),
testers AS (
	SELECT u.id AS user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
)
SELECT
	f.task_no, f.task_name, t.grp,
	COALESCE(e.properties->>'error_code', '(error_code 없음)') AS error_code,
	CASE
		WHEN e.properties->>'error_code' IN ('OCR_UPSTREAM_ERROR', 'OCR_TIMEOUT', 'AI_UPSTREAM_ERROR', 'AI_TIMEOUT',
		                                      'INTERNAL_ERROR', 'SERVICE_UNAVAILABLE')
			THEN '서버·외부 장애'
		WHEN e.properties->>'error_code' = 'AI_INVALID_RESPONSE' THEN 'AI 응답 검증 실패'
		ELSE '사용자·업무 거절'
	END AS reason_type,
	COUNT(*) AS fail_events,
	COUNT(DISTINCT e.user_id) AS fail_users
FROM events e
JOIN params p ON e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
JOIN fails f ON f.fail_event = e.event_name
JOIN testers t ON t.user_id = e.user_id
WHERE e.is_seed = false
GROUP BY f.task_no, f.task_name, t.grp, e.properties->>'error_code'
ORDER BY f.task_no, t.grp, fail_events DESC;

-- =============================================================================
-- U3. Per tester detail (who did what; use it to check U1 and to find who got stuck)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
tasks(task_no, task_name, start_event, success_event, fail_event) AS (
	VALUES (1, '① AI 레시피',  'recipe_generate_started',    'recipe_generated',    'recipe_generate_failed'),
	       (2, '② 영수증 등록', 'receipt_scan_started',       'receipt_saved',       'receipt_scan_failed'),
	       (3, '③ AI 식단표',  'meal_plan_generate_started', 'meal_plan_generated', 'meal_plan_generate_failed')
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
)
SELECT
	t.grp, t.provider_user_id, k.task_no, k.task_name,
	MIN(e.occurred_at) FILTER (WHERE e.event_name = k.start_event)   AS start_at,
	MIN(e.occurred_at) FILTER (WHERE e.event_name = k.success_event) AS success_at,
	COUNT(*) FILTER (WHERE e.event_name = k.fail_event)              AS fail_count,
	string_agg(DISTINCT e.properties->>'error_code', ', ')
		FILTER (WHERE e.event_name = k.fail_event)                   AS error_codes
FROM testers t
CROSS JOIN tasks k
CROSS JOIN params p
LEFT JOIN events e ON e.user_id = t.user_id
                  AND e.is_seed = false
                  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
                  AND e.event_name IN (k.start_event, k.success_event, k.fail_event)
GROUP BY t.grp, t.provider_user_id, k.task_no, k.task_name
ORDER BY t.provider_user_id, k.task_no;

-- =============================================================================
-- U4. Data check before reading U1-U3: are all the task events present?
--     source and count per event; a 0 here means the matching task number cannot be counted.
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
expected(task_no, event_name, source) AS (
	VALUES (1, 'recipe_generate_started',    'CLIENT'),
	       (1, 'recipe_generated',           'SERVER'),
	       (1, 'recipe_generate_failed',     'SERVER'),
	       (2, 'receipt_scan_started',       'CLIENT'),
	       (2, 'receipt_scan_succeeded',     'SERVER'),
	       (2, 'receipt_scan_failed',        'SERVER'),
	       (2, 'receipt_saved',              'SERVER'),
	       (3, 'meal_plan_generate_started', 'CLIENT'),
	       (3, 'meal_plan_generated',        'SERVER'),
	       (3, 'meal_plan_generate_failed',  'SERVER')
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
)
SELECT x.task_no, x.event_name, x.source,
       COUNT(e.id) AS events, COUNT(DISTINCT e.user_id) AS users
FROM expected x
CROSS JOIN params p
LEFT JOIN events e ON e.event_name = x.event_name
                  AND e.source = x.source
                  AND e.is_seed = false
                  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
                  AND e.user_id IN (SELECT user_id FROM testers)
GROUP BY x.task_no, x.event_name, x.source
ORDER BY x.task_no, x.source DESC, x.event_name;

-- =============================================================================
-- U5. Server processing time per task and group (duration_ms on the SERVER result events)
--     The time the server spent on one request: receipt OCR (E30 / E31), AI recipe generate and regenerate (E40 / E41),
--     AI meal-plan job (E53 / E54, from accept to job end). It is not what the tester waited on screen (U1 is that).
--     Use it to compare the 1st and 2nd round with the same SQL (#378, #436 B3). Gemini speed changes with the time of day
--     and the free quota, so read the median and p95 together with the server-side failures in U2.
--     Rows without a numeric duration_ms are left out and counted in no_duration_events.
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
results(task_no, task_name, event_name, outcome) AS (
	VALUES (1, '① AI 레시피',  'recipe_generated',          '성공'),
	       (1, '① AI 레시피',  'recipe_generate_failed',    '실패'),
	       (2, '② 영수증 분석', 'receipt_scan_succeeded',    '성공'),
	       (2, '② 영수증 분석', 'receipt_scan_failed',       '실패'),
	       (3, '③ AI 식단표',  'meal_plan_generated',       '성공'),
	       (3, '③ AI 식단표',  'meal_plan_generate_failed', '실패')
),
testers AS (
	SELECT u.id AS user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
timed AS (
	SELECT r.task_no, r.task_name, r.outcome, t.grp, e.user_id,
	       CASE WHEN e.properties->>'duration_ms' ~ '^[0-9]+(\.[0-9]+)?$'
	            THEN (e.properties->>'duration_ms')::numeric / 1000 END AS sec
	FROM events e
	JOIN params p ON e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	JOIN results r ON r.event_name = e.event_name
	JOIN testers t ON t.user_id = e.user_id
	WHERE e.is_seed = false
	  AND e.source = 'SERVER'
)
SELECT
	task_no, task_name, outcome, COALESCE(grp, '전체') AS grp,
	COUNT(*) AS events,
	COUNT(DISTINCT user_id) AS users,
	COUNT(*) FILTER (WHERE sec IS NULL) AS no_duration_events,
	round((percentile_cont(0.5) WITHIN GROUP (ORDER BY sec))::numeric, 1)  AS median_sec,
	round((percentile_cont(0.95) WITHIN GROUP (ORDER BY sec))::numeric, 1) AS p95_sec,
	round(MIN(sec), 1) AS min_sec,
	round(MAX(sec), 1) AS max_sec
FROM timed
GROUP BY GROUPING SETS ((task_no, task_name, outcome, grp), (task_no, task_name, outcome))
ORDER BY task_no, outcome DESC, (grp IS NULL), grp;  -- 전체 row last

-- =============================================================================
-- U6. AI recipe progress per group: generated -> cooked -> deducted (#369 C: report progress stages, not pass / fail)
--     deducted = cook_completed with deducted_count >= 1 and from_meal_plan false
--     (same rule as the test screen check from #491). Any recipe counts, as on the screen.
--     meal_plan_cook_only = cooked from the meal plan and never cooked any other recipe (deducted or not).
--     median_generate_to_deduct_sec leaves out users whose first deduction came before their first
--     recipe_generated (cooked a saved recipe first). Rare in the test flow.
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
testers AS (
	SELECT u.id AS user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- 12/1 smoke run: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.user_id, e.event_name, e.properties, e.occurred_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
	  AND e.event_name IN ('recipe_generate_started', 'recipe_generated', 'cook_completed')
),
per_user AS (
	SELECT t.user_id, t.grp,
	       bool_or(v.event_name = 'recipe_generate_started') AS started,
	       bool_or(v.event_name = 'recipe_generated') AS generated,
	       bool_or(v.event_name = 'cook_completed') AS cooked_any,
	       bool_or(v.event_name = 'cook_completed'
	               AND (v.properties->>'from_meal_plan')::boolean IS TRUE) AS cooked_meal_plan,
	       bool_or(v.event_name = 'cook_completed'
	               AND (v.properties->>'from_meal_plan')::boolean IS NOT TRUE) AS cooked_other,
	       bool_or(v.event_name = 'cook_completed'
	               AND COALESCE((v.properties->>'deducted_count')::int, 0) >= 1
	               AND (v.properties->>'from_meal_plan')::boolean IS NOT TRUE) AS deducted,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = 'recipe_generated') AS first_generated_at,
	       MIN(v.occurred_at) FILTER (WHERE v.event_name = 'cook_completed'
	               AND COALESCE((v.properties->>'deducted_count')::int, 0) >= 1
	               AND (v.properties->>'from_meal_plan')::boolean IS NOT TRUE) AS first_deducted_at
	FROM testers t
	LEFT JOIN ev v ON v.user_id = t.user_id
	GROUP BY t.user_id, t.grp
)
SELECT
	COALESCE(grp, '전체') AS grp,
	COUNT(*) AS testers,
	COUNT(*) FILTER (WHERE started) AS started_users,
	COUNT(*) FILTER (WHERE generated) AS generated_users,
	COUNT(*) FILTER (WHERE cooked_any) AS cooked_any_users,
	COUNT(*) FILTER (WHERE deducted) AS deducted_users,
	COUNT(*) FILTER (WHERE generated AND deducted) AS deducted_among_generated,
	COUNT(*) FILTER (WHERE generated AND NOT deducted) AS stopped_after_generate,
	COUNT(*) FILTER (WHERE cooked_meal_plan AND NOT cooked_other) AS meal_plan_cook_only,
	percentile_cont(0.5) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (first_deducted_at - first_generated_at)))
		FILTER (WHERE first_deducted_at >= first_generated_at) AS median_generate_to_deduct_sec
FROM per_user
GROUP BY GROUPING SETS ((grp), ())
ORDER BY (grp IS NULL), grp;  -- 전체 row last
