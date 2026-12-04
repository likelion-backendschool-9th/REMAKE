-- Core metrics M00–M20 (issue #186).
-- Formulas: docs/agent/spec/events.md § Metrics. Do not rename events or invent formulas.
-- Real traffic only: is_seed = false. No event_daily_stats table.
--
-- How to run
-- 1. Edit period_from / period_to below (Korea local timestamps, [from, to)).
--    TODAY / LAST_7_DAYS / LAST_30_DAYS match admin APIs 61–63.
-- 2. Run one SELECT block at a time (psql, DBeaver, etc.) against the app DB.
-- 3. When a denominator is 0, the rate column is NULL (UI would show "-").
-- 4. testers_only in params: false (default) counts every user, same as admin APIs 61–63.
--    Set it to true in the block you run to count only usability test accounts tester01–20
--    (users.provider = 'TEST', the same accounts as usability_test_*.sql). Use true for the test days
--    (12/2 round 1, 12/7 round 2): real accounts used that day (production login checks) and the
--    smoke/spare accounts tester21–24 are left out.
--
-- Verification notes
-- - Empty DB → every rate NULL / counts 0 (expected).
-- - Seed rows (is_seed = true) must not change results when toggled in/out of the period.
-- - Withdrawal keeps events.user_id (no FK); metrics still count those user_ids.
-- - Missing CLIENT events (#116) or seed (#187) mean SQL is ready but data is not.

-- =============================================================================
-- Shared period (edit these two timestamps, then run one metric block)
-- =============================================================================
-- Example LAST_7_DAYS ending 2026-11-29 00:00 Korea:
--   period_from = 2026-11-22 00:00:00
--   period_to   = 2026-11-29 00:00:00

-- =============================================================================
-- M00 North star: used-before-expiry rate (optional breakdown by category_code)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
base AS (
	SELECT e.event_name, e.properties->>'category_code' AS category_code
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
)
SELECT
	category_code,
	COUNT(*) FILTER (WHERE event_name = 'ingredient_used') AS used_count,
	COUNT(*) FILTER (WHERE event_name = 'ingredient_discarded') AS discarded_count,
	COUNT(*) FILTER (WHERE event_name = 'ingredient_expired') AS expired_count,
	COUNT(*) AS denominator,
	CASE WHEN COUNT(*) = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE event_name = 'ingredient_used')::numeric / COUNT(*)
	END AS rate
FROM base
GROUP BY ROLLUP (category_code)
ORDER BY category_code NULLS FIRST;

-- =============================================================================
-- M01 Login to onboarding completion (signup → onboarding within 24h)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
signups AS (
	SELECT e.user_id, MIN(e.occurred_at) AS signed_up_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'signup_completed'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY e.user_id
),
completed AS (
	SELECT s.user_id
	FROM signups s
	JOIN events o ON o.user_id = s.user_id
	             AND o.event_name = 'onboarding_completed'
	             AND o.is_seed = false
	             AND o.occurred_at >= s.signed_up_at
	             AND o.occurred_at < s.signed_up_at + INTERVAL '24 hours'
	GROUP BY s.user_id
)
SELECT
	(SELECT COUNT(*) FROM signups) AS signup_users,
	(SELECT COUNT(*) FROM completed) AS onboarding_within_24h_users,
	CASE WHEN (SELECT COUNT(*) FROM signups) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM completed)::numeric / (SELECT COUNT(*) FROM signups)
	END AS rate;

-- M01 step drop-off (secondary): onboarding_step_completed counts in the period
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
)
SELECT e.properties->>'onboarding_step' AS onboarding_step,
       COUNT(*) AS event_count,
       COUNT(DISTINCT e.user_id) AS user_count
FROM events e, params p
WHERE e.is_seed = false
  AND e.event_name = 'onboarding_step_completed'
  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
GROUP BY 1
ORDER BY 1;

-- =============================================================================
-- M02 First ingredient within 24 h of signup
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
signups AS (
	SELECT e.user_id, MIN(e.occurred_at) AS signed_up_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'signup_completed'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY e.user_id
),
first_add AS (
	SELECT s.user_id
	FROM signups s
	JOIN events a ON a.user_id = s.user_id
	             AND a.event_name = 'ingredient_added'
	             AND a.is_seed = false
	             AND a.occurred_at >= s.signed_up_at
	             AND a.occurred_at < s.signed_up_at + INTERVAL '24 hours'
	GROUP BY s.user_id
)
SELECT
	(SELECT COUNT(*) FROM signups) AS signup_users,
	(SELECT COUNT(*) FROM first_add) AS first_ingredient_within_24h_users,
	CASE WHEN (SELECT COUNT(*) FROM signups) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM first_add)::numeric / (SELECT COUNT(*) FROM signups)
	END AS rate;

-- =============================================================================
-- M03 Receipt OCR success rate
-- Count RECEIPT_NO_FOOD_ITEMS / RECEIPT_TOO_OLD / RECEIPT_DUPLICATE separately
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
scans AS (
	SELECT e.event_name, e.properties->>'error_code' AS error_code
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed')
)
SELECT
	COUNT(*) FILTER (WHERE event_name = 'receipt_scan_succeeded') AS succeeded,
	COUNT(*) FILTER (WHERE event_name = 'receipt_scan_failed') AS failed,
	COUNT(*) AS denominator,
	CASE WHEN COUNT(*) = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE event_name = 'receipt_scan_succeeded')::numeric / COUNT(*)
	END AS success_rate,
	COUNT(*) FILTER (WHERE event_name = 'receipt_scan_failed'
	                   AND error_code = 'RECEIPT_NO_FOOD_ITEMS') AS fail_no_food_items,
	COUNT(*) FILTER (WHERE event_name = 'receipt_scan_failed'
	                   AND error_code = 'RECEIPT_TOO_OLD') AS fail_too_old,
	COUNT(*) FILTER (WHERE event_name = 'receipt_scan_failed'
	                   AND error_code = 'RECEIPT_DUPLICATE') AS fail_duplicate
FROM scans;

-- =============================================================================
-- M04 OCR item edit rate
-- (edited + deleted) / ocr_item_count on receipt_saved + receipt_result_abandoned
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
rows AS (
	SELECT
		COALESCE((e.properties->>'edited_item_count')::numeric, 0) AS edited_item_count,
		COALESCE((e.properties->>'deleted_item_count')::numeric, 0) AS deleted_item_count,
		COALESCE((e.properties->>'ocr_item_count')::numeric, 0) AS ocr_item_count,
		COALESCE((e.properties->>'added_item_count')::numeric, 0) AS added_item_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN ('receipt_saved', 'receipt_result_abandoned')
)
SELECT
	SUM(edited_item_count + deleted_item_count) AS edited_or_deleted,
	SUM(ocr_item_count) AS ocr_items,
	SUM(added_item_count) AS added_items_secondary,
	CASE WHEN COALESCE(SUM(ocr_item_count), 0) = 0 THEN NULL
	     ELSE SUM(edited_item_count + deleted_item_count) / SUM(ocr_item_count)
	END AS edit_rate
FROM rows;

-- =============================================================================
-- M05 Receipt registration time vs manual
-- receipt: median(duration_sec / registered_count); manual: median(duration_sec)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
receipt_per_item AS (
	SELECT (e.properties->>'duration_sec')::numeric
	         / NULLIF((e.properties->>'registered_count')::numeric, 0) AS sec_per_item
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'receipt_saved'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND (e.properties->>'duration_sec') IS NOT NULL
	  AND (e.properties->>'registered_count') IS NOT NULL
),
manual_sec AS (
	SELECT (e.properties->>'duration_sec')::numeric AS duration_sec
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'ingredient_added'
	  AND e.properties->>'add_source' = 'manual'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND (e.properties->>'duration_sec') IS NOT NULL
)
SELECT
	(SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY sec_per_item)
	 FROM receipt_per_item WHERE sec_per_item IS NOT NULL) AS receipt_median_sec_per_item,
	(SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_sec)
	 FROM manual_sec) AS manual_median_sec,
	CASE
		WHEN (SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_sec) FROM manual_sec) IS NULL
		  OR (SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_sec) FROM manual_sec) = 0
		THEN NULL
		ELSE (SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY sec_per_item)
		      FROM receipt_per_item WHERE sec_per_item IS NOT NULL)
		   / (SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_sec) FROM manual_sec)
	END AS receipt_over_manual_ratio;

-- =============================================================================
-- M06 Expiry notification → view rate (same calendar day)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
sent AS (
	-- occurred_at은 KST 로컬 timestamp(without time zone). AT TIME ZONE을 쓰면 세션 TZ에 날짜가 밀린다.
	SELECT DISTINCT e.user_id, e.occurred_at::date AS day
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'notification_sent'
	  AND e.properties->>'notification_type' = 'expiry_soon'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
viewed AS (
	SELECT DISTINCT e.user_id, e.occurred_at::date AS day
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name IN ('notification_banner_clicked', 'notification_list_viewed')
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
)
SELECT
	COUNT(*) AS sent_user_days,
	COUNT(*) FILTER (WHERE v.user_id IS NOT NULL) AS viewed_same_day,
	CASE WHEN COUNT(*) = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE v.user_id IS NOT NULL)::numeric / COUNT(*)
	END AS rate
FROM sent s
LEFT JOIN viewed v ON v.user_id = s.user_id AND v.day = s.day;

-- =============================================================================
-- M07 Expiring ingredient use rate (expiry_status danger|soon)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
base AS (
	SELECT e.event_name, e.properties->>'expiry_status' AS expiry_status
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND (
	        (e.event_name IN ('ingredient_used', 'ingredient_discarded')
	         AND e.properties->>'expiry_status' IN ('danger', 'soon'))
	     OR e.event_name = 'ingredient_expired'
	  )
)
SELECT
	COUNT(*) FILTER (WHERE event_name = 'ingredient_used') AS used_count,
	COUNT(*) AS denominator,
	CASE WHEN COUNT(*) = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE event_name = 'ingredient_used')::numeric / COUNT(*)
	END AS rate
FROM base;

-- =============================================================================
-- M08 Recipe generation → cook rate (by recipe_id)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
generated AS (
	SELECT DISTINCT (e.properties->>'recipe_id') AS recipe_id
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'recipe_generated'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.properties ? 'recipe_id'
),
cooked AS (
	SELECT DISTINCT (e.properties->>'recipe_id') AS recipe_id
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'cook_completed'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.properties ? 'recipe_id'
)
SELECT
	(SELECT COUNT(*) FROM generated) AS generated_recipes,
	(SELECT COUNT(*) FROM generated g
	 JOIN cooked c ON c.recipe_id = g.recipe_id) AS cooked_recipes,
	CASE WHEN (SELECT COUNT(*) FROM generated) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM generated g JOIN cooked c ON c.recipe_id = g.recipe_id)::numeric
	        / (SELECT COUNT(*) FROM generated)
	END AS rate;

-- =============================================================================
-- M09 AI generation success rate (recipe / meal_plan / slot_replace)
-- Count ingredient-shortage failures separately (NO_INGREDIENTS / MEAL_PLAN_NO_INGREDIENTS)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
rows AS (
	SELECT
		CASE
			WHEN e.event_name IN ('recipe_generated', 'recipe_generate_failed') THEN 'recipe'
			WHEN e.event_name IN ('meal_plan_generated', 'meal_plan_generate_failed') THEN 'meal_plan'
			WHEN e.event_name IN ('meal_slot_replaced', 'meal_slot_replace_failed') THEN 'slot_replace'
		END AS kind,
		e.event_name,
		e.properties->>'error_code' AS error_code
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN (
	      'recipe_generated', 'recipe_generate_failed',
	      'meal_plan_generated', 'meal_plan_generate_failed',
	      'meal_slot_replaced', 'meal_slot_replace_failed'
	  )
)
SELECT
	kind,
	COUNT(*) FILTER (WHERE event_name IN (
		'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced')) AS success,
	COUNT(*) FILTER (WHERE event_name IN (
		'recipe_generate_failed', 'meal_plan_generate_failed', 'meal_slot_replace_failed')) AS failure,
	COUNT(*) AS denominator,
	CASE WHEN COUNT(*) = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE event_name IN (
	            'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced'))::numeric
	        / COUNT(*)
	END AS success_rate,
	COUNT(*) FILTER (
		WHERE error_code IN ('NO_INGREDIENTS', 'MEAL_PLAN_NO_INGREDIENTS')
	) AS fail_no_ingredients
FROM rows
GROUP BY kind
ORDER BY kind;

-- =============================================================================
-- M10 AI and OCR response time (p50 / p95 of duration_ms)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
rows AS (
	SELECT
		CASE
			WHEN e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed') THEN 'ocr'
			WHEN e.event_name IN ('recipe_generated', 'recipe_generate_failed') THEN 'recipe'
			WHEN e.event_name IN ('meal_plan_generated', 'meal_plan_generate_failed') THEN 'meal_plan'
			WHEN e.event_name IN ('meal_slot_replaced', 'meal_slot_replace_failed') THEN 'slot_replace'
		END AS kind,
		(e.properties->>'duration_ms')::numeric AS duration_ms
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN (
	      'receipt_scan_succeeded', 'receipt_scan_failed',
	      'recipe_generated', 'recipe_generate_failed',
	      'meal_plan_generated', 'meal_plan_generate_failed',
	      'meal_slot_replaced', 'meal_slot_replace_failed'
	  )
	  AND (e.properties->>'duration_ms') IS NOT NULL
)
SELECT
	kind,
	COUNT(*) AS samples,
	percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ms) AS p50_ms,
	percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms) AS p95_ms
FROM rows
GROUP BY kind
ORDER BY kind;

-- =============================================================================
-- M11 Meal plan → slot open rate (within 7 days of meal_plan_generated)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
plans AS (
	SELECT e.user_id, MIN(e.occurred_at) AS generated_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'meal_plan_generated'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY e.user_id
),
opened AS (
	SELECT pl.user_id
	FROM plans pl
	JOIN events s ON s.user_id = pl.user_id
	             AND s.event_name = 'meal_slot_opened'
	             AND s.is_seed = false
	             AND s.occurred_at >= pl.generated_at
	             AND s.occurred_at < pl.generated_at + INTERVAL '7 days'
	GROUP BY pl.user_id
)
SELECT
	(SELECT COUNT(*) FROM plans) AS meal_plan_users,
	(SELECT COUNT(*) FROM opened) AS slot_open_within_7d_users,
	CASE WHEN (SELECT COUNT(*) FROM plans) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM opened)::numeric / (SELECT COUNT(*) FROM plans)
	END AS rate;

-- =============================================================================
-- M12 Cart → fridge conversion
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
added AS (
	SELECT COALESCE(SUM((e.properties->>'item_count')::numeric), 0) AS item_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'cart_item_added'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
moved AS (
	SELECT COALESCE(SUM((e.properties->>'moved_count')::numeric), 0) AS moved_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'cart_moved_to_fridge'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
receipt_removed AS (
	SELECT COALESCE(SUM((e.properties->>'cart_removed_count')::numeric), 0) AS cart_removed_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'receipt_saved'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
deleted AS (
	SELECT COALESCE(SUM((e.properties->>'deleted_count')::numeric), 0) AS deleted_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'cart_items_deleted'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
)
SELECT
	(SELECT item_count FROM added) AS cart_added_items,
	(SELECT moved_count FROM moved) AS moved_to_fridge,
	(SELECT cart_removed_count FROM receipt_removed) AS receipt_cart_removed,
	(SELECT deleted_count FROM deleted) AS user_deleted_secondary,
	CASE WHEN (SELECT item_count FROM added) = 0 THEN NULL
	     ELSE ((SELECT moved_count FROM moved) + (SELECT cart_removed_count FROM receipt_removed))
	        / (SELECT item_count FROM added)
	END AS conversion_rate;

-- =============================================================================
-- M13 Shared recipe write completion
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
)
SELECT
	COUNT(*) FILTER (WHERE event_name = 'shared_write_started') AS started,
	COUNT(*) FILTER (WHERE event_name = 'shared_recipe_published') AS published,
	CASE WHEN COUNT(*) FILTER (WHERE event_name = 'shared_write_started') = 0 THEN NULL
	     ELSE COUNT(*) FILTER (WHERE event_name = 'shared_recipe_published')::numeric
	        / COUNT(*) FILTER (WHERE event_name = 'shared_write_started')
	END AS rate
FROM events e, params p
WHERE e.is_seed = false
  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
  AND e.event_name IN ('shared_write_started', 'shared_recipe_published');

-- =============================================================================
-- M14 Shared recipe save rate and report rate
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
views AS (
	SELECT COUNT(*) AS n
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'shared_recipe_viewed'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
saves AS (
	SELECT COUNT(*) AS n
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'recipe_saved'
	  AND e.properties->>'save_source' = 'shared'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
reports AS (
	SELECT COUNT(*) AS n
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'shared_recipe_reported'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
)
SELECT
	(SELECT n FROM views) AS viewed,
	(SELECT n FROM saves) AS shared_saves,
	(SELECT n FROM reports) AS reports,
	CASE WHEN (SELECT n FROM views) = 0 THEN NULL
	     ELSE (SELECT n FROM saves)::numeric / (SELECT n FROM views)
	END AS save_rate,
	CASE WHEN (SELECT n FROM views) = 0 THEN NULL
	     ELSE (SELECT n FROM reports)::numeric / (SELECT n FROM views)
	END AS report_rate;

-- =============================================================================
-- M15 Retention D1, D7 (signup cohorts) and WAU
-- 분모는 확인할 날(D1=가입일+1, D7=가입일+7)이 as_of보다 이전인 가입만.
-- 해당 가입이 없으면 rate는 NULL. 주간 D1/D7/D14도 같은 조건이다.
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       DATE '2026-11-29' AS as_of,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
signups AS (
	-- occurred_at은 KST 로컬 timestamp. AT TIME ZONE 없이 ::date만 쓴다.
	SELECT e.user_id, MIN(e.occurred_at::date) AS signup_day
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'signup_completed'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY e.user_id
),
opens AS (
	SELECT e.user_id, e.occurred_at::date AS open_day
	FROM events e
	WHERE e.is_seed = false
	  AND e.event_name = 'app_opened'
	  AND e.user_id IS NOT NULL
),
wau AS (
	SELECT COUNT(DISTINCT e.user_id) AS wau_users
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'app_opened'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
)
SELECT
	(SELECT COUNT(*) FROM signups s
	 WHERE s.signup_day + 1 < (SELECT as_of FROM params)) AS d1_eligible,
	(SELECT COUNT(*) FROM signups s
	 WHERE s.signup_day + 1 < (SELECT as_of FROM params)
	   AND EXISTS (
	       SELECT 1 FROM opens o
	       WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 1
	   )) AS d1_retained,
	(SELECT COUNT(*) FROM signups s
	 WHERE s.signup_day + 7 < (SELECT as_of FROM params)) AS d7_eligible,
	(SELECT COUNT(*) FROM signups s
	 WHERE s.signup_day + 7 < (SELECT as_of FROM params)
	   AND EXISTS (
	       SELECT 1 FROM opens o
	       WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 7
	   )) AS d7_retained,
	CASE WHEN (SELECT COUNT(*) FROM signups s
	           WHERE s.signup_day + 1 < (SELECT as_of FROM params)) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM signups s
	           WHERE s.signup_day + 1 < (SELECT as_of FROM params)
	             AND EXISTS (
	                 SELECT 1 FROM opens o
	                 WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 1
	             ))::numeric
	          / (SELECT COUNT(*) FROM signups s
	             WHERE s.signup_day + 1 < (SELECT as_of FROM params))
	END AS d1_rate,
	CASE WHEN (SELECT COUNT(*) FROM signups s
	           WHERE s.signup_day + 7 < (SELECT as_of FROM params)) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM signups s
	           WHERE s.signup_day + 7 < (SELECT as_of FROM params)
	             AND EXISTS (
	                 SELECT 1 FROM opens o
	                 WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 7
	             ))::numeric
	          / (SELECT COUNT(*) FROM signups s
	             WHERE s.signup_day + 7 < (SELECT as_of FROM params))
	END AS d7_rate,
	(SELECT wau_users FROM wau) AS wau;

-- =============================================================================
-- M16 AI/OCR calls and quota use
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
calls AS (
	SELECT e.event_name, e.user_id
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN (
	      'receipt_scan_succeeded', 'receipt_scan_failed',
	      'recipe_generated', 'recipe_generate_failed',
	      'meal_plan_generated', 'meal_plan_generate_failed',
	      'meal_slot_replaced', 'meal_slot_replace_failed',
	      'quota_exceeded', 'weekly_reward_granted'
	  )
)
SELECT
	COUNT(*) FILTER (WHERE event_name IN (
		'receipt_scan_succeeded', 'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced'
	)) AS success_calls,
	COUNT(*) FILTER (WHERE event_name IN (
		'receipt_scan_failed', 'recipe_generate_failed', 'meal_plan_generate_failed', 'meal_slot_replace_failed'
	)) AS failure_calls,
	COUNT(DISTINCT user_id) FILTER (WHERE event_name IN (
		'receipt_scan_succeeded', 'receipt_scan_failed',
		'recipe_generated', 'recipe_generate_failed',
		'meal_plan_generated', 'meal_plan_generate_failed',
		'meal_slot_replaced', 'meal_slot_replace_failed'
	)) AS calling_users,
	COUNT(DISTINCT user_id) FILTER (WHERE event_name = 'quota_exceeded') AS quota_exceeded_users,
	CASE
		WHEN COUNT(DISTINCT user_id) FILTER (WHERE event_name IN (
			'receipt_scan_succeeded', 'receipt_scan_failed',
			'recipe_generated', 'recipe_generate_failed',
			'meal_plan_generated', 'meal_plan_generate_failed',
			'meal_slot_replaced', 'meal_slot_replace_failed'
		)) = 0 THEN NULL
		ELSE COUNT(DISTINCT user_id) FILTER (WHERE event_name = 'quota_exceeded')::numeric
		   / COUNT(DISTINCT user_id) FILTER (WHERE event_name IN (
			'receipt_scan_succeeded', 'receipt_scan_failed',
			'recipe_generated', 'recipe_generate_failed',
			'meal_plan_generated', 'meal_plan_generate_failed',
			'meal_slot_replaced', 'meal_slot_replace_failed'
		))
	END AS quota_exceeded_rate,
	COUNT(*) FILTER (WHERE event_name = 'weekly_reward_granted') AS weekly_reward_events
FROM calls;

-- =============================================================================
-- M17 Core flow funnel + receipt path (unique users in period)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
users_by_event AS (
	SELECT e.event_name, COUNT(DISTINCT e.user_id) AS user_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	  AND e.event_name IN (
	      'login_succeeded', 'signup_completed', 'onboarding_completed',
	      'ingredient_added', 'recipe_generated', 'cook_completed',
	      'receipt_scan_started', 'receipt_saved'
	  )
	GROUP BY e.event_name
)
SELECT *
FROM users_by_event
ORDER BY array_position(
	ARRAY[
		'login_succeeded', 'signup_completed', 'onboarding_completed',
		'ingredient_added', 'recipe_generated', 'cook_completed',
		'receipt_scan_started', 'receipt_saved'
	]::text[],
	event_name
);

-- =============================================================================
-- M18 Discarded food cost this month (has_price=true); unpriced counted separately
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
)
SELECT
	COALESCE(SUM((e.properties->>'cost_amount')::numeric)
	         FILTER (WHERE (e.properties->>'has_price')::boolean IS TRUE), 0) AS discarded_amount_krw,
	COUNT(*) FILTER (WHERE (e.properties->>'has_price')::boolean IS NOT TRUE
	                  OR e.properties->>'has_price' IS NULL) AS no_price_count,
	COUNT(*) AS discarded_events
FROM events e, params p
WHERE e.is_seed = false
  AND e.event_name = 'ingredient_discarded'
  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers));

-- =============================================================================
-- M19 Spending pattern usage
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
list_users AS (
	SELECT DISTINCT e.user_id
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'receipt_list_viewed'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
),
pattern_users AS (
	SELECT DISTINCT e.user_id
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'consumption_pattern_viewed'
	  AND e.user_id IS NOT NULL
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
)
SELECT
	(SELECT COUNT(*) FROM list_users) AS receipt_list_users,
	(SELECT COUNT(*) FROM pattern_users) AS pattern_users,
	CASE WHEN (SELECT COUNT(*) FROM list_users) = 0 THEN NULL
	     ELSE (SELECT COUNT(*) FROM list_users l
	           JOIN pattern_users p ON p.user_id = l.user_id)::numeric
	        / (SELECT COUNT(*) FROM list_users)
	END AS rate;

-- =============================================================================
-- M20 Error exposure rate by error_code and screen_name
-- Denominator = screen_viewed for the same screen_name (not all screens).
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-11-22 00:00:00' AS period_from,
	       TIMESTAMP '2026-11-29 00:00:00' AS period_to,
	       false AS testers_only
),
testers AS (
	-- Filled only when testers_only = true: usability test accounts tester01–20 (same as usability_test_*.sql)
	SELECT u.id AS user_id
	FROM users u, params p
	WHERE p.testers_only
	  AND u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
),
views AS (
	SELECT
		e.properties->>'screen_name' AS screen_name,
		COUNT(*) AS n
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'screen_viewed'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY 1
),
errors AS (
	SELECT
		e.properties->>'error_code' AS error_code,
		e.properties->>'screen_name' AS screen_name,
		COUNT(*) AS error_count
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.event_name = 'error_shown'
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND (NOT p.testers_only OR e.user_id IN (SELECT user_id FROM testers))
	GROUP BY 1, 2
)
SELECT
	er.error_code,
	er.screen_name,
	er.error_count,
	COALESCE(v.n, 0) AS screen_viewed,
	CASE WHEN COALESCE(v.n, 0) = 0 THEN NULL
	     ELSE er.error_count::numeric / v.n
	END AS exposure_rate
FROM errors er
LEFT JOIN views v ON v.screen_name IS NOT DISTINCT FROM er.screen_name
ORDER BY er.error_count DESC, er.error_code, er.screen_name;
