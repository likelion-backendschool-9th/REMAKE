-- Usability test event check (issue #196, 12/2 first round).
-- Read-only SELECTs on `events` + `users`. Event names, sources and priorities come from docs/agent/spec/events.md.
-- usability_test_tasks.sql U4 checks only the 10 task events. This file checks all 80 events and the common fields
-- with the same testers and window, so missing or doubled events can be fixed and deployed before the 2nd round (12/7).
--
-- Who is counted (same as usability_test_tasks.sql)
-- - users.provider = 'TEST' and provider_user_id tester01..tester20 only. tester21-24 and real users are never counted.
-- - events.is_seed = false. Events without user_id (before login) are not counted.
-- - Events inside [period_from, period_to) only (Korea local timestamps, same as the other metric SQL).
--
-- How to run
-- 1. In every block, edit period_from / period_to (default: 2026-12-02 whole day).
-- 2. For a smoke run on tester21-24, change the tester filter in `testers` (the commented line).
-- 3. Run one block at a time (psql, DBeaver). Nothing here prints property values.
--
-- Blocks
--   V1 rows and users per event: all 80 events of the contract, plus names that are not in it
--   V2 duplicate suspects per event: the same user, event and properties at the same time or within 2 seconds
--   V3 duplicate suspects, one row per case (to look up the tester and time)
--   V4 common fields left empty per event (session_id, screen, platform, app_version)
--   V5 personal data suspects in properties: values with '@' or Hangul, nested values, more than 25 keys
--   V6 CLIENT send delay (created_at - occurred_at) per source
--
-- Reading the numbers
-- - V1: 0 rows for an event the testers' flow passes through = the event is missing (check the screen's track()
--   or the server emission point). Events of screens the test does not use (subscription, account deletion,
--   sharing, report, logout) can be 0. wrong_source_rows must be 0, and V1 must show no 'not in contract' row.
-- - V2/V3: exact_dup_rows = rows equal to the previous one (same occurred_at): for CLIENT this is usually a batch sent
--   twice. near_dup_rows = the same event and properties again within 2 seconds: for SERVER this means the action was
--   recorded twice. Some repeats are real (a double tap, the same screen opened again), so check the cases in V3.
-- - V4: SERVER events take platform and app_version from the same request's X-Client-Platform / X-App-Version
--   headers (since #196 COM-15; events stored before that have them empty). Scheduled and async jobs have no request,
--   so these stay empty there, and SERVER session_id is always empty. No metric in core_metrics_m00_m20.sql uses
--   these columns. screen_null_unexpected counts SERVER rows without a screen,
--   except the events the code records without one (scheduled and async jobs, and E89).
-- - V5: every column should be 0. Only the property key and the row count are shown; look at a row by id if needed.

-- =============================================================================
-- V1. Rows and users per event (80 events + names not in the contract)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
catalog(event_no, event_name, source, priority) AS (
	VALUES ('E01', 'app_opened',                    'CLIENT', 'P0'),
	       ('E02', 'screen_viewed',                 'CLIENT', 'P0'),
	       ('E03', 'error_shown',                   'CLIENT', 'P0'),
	       ('E07', 'quota_exceeded',                'SERVER', 'P0'),
	       ('E08', 'login_started',                 'CLIENT', 'P0'),
	       ('E09', 'login_succeeded',               'SERVER', 'P0'),
	       ('E10', 'login_failed',                  'SERVER', 'P0'),
	       ('E11', 'signup_completed',              'SERVER', 'P0'),
	       ('E12', 'onboarding_step_completed',     'CLIENT', 'P0'),
	       ('E13', 'onboarding_completed',          'SERVER', 'P0'),
	       ('E14', 'setting_changed',               'CLIENT', 'P1'),
	       ('E15', 'excluded_ingredients_updated',  'CLIENT', 'P1'),
	       ('E16', 'logout_confirmed',              'CLIENT', 'P1'),
	       ('E17', 'account_deletion_requested',    'SERVER', 'P1'),
	       ('E18', 'account_deleted',               'SERVER', 'P1'),
	       ('E83', 'subscription_checkout_started', 'CLIENT', 'P1'),
	       ('E84', 'subscription_started',          'SERVER', 'P1'),
	       ('E85', 'subscription_payment_failed',   'SERVER', 'P1'),
	       ('E86', 'subscription_renewed',          'SERVER', 'P1'),
	       ('E87', 'subscription_canceled',         'SERVER', 'P1'),
	       ('E88', 'subscription_ended',            'SERVER', 'P1'),
	       ('E89', 'subscription_refunded',         'SERVER', 'P1'),
	       ('E19', 'fridge_list_viewed',            'CLIENT', 'P0'),
	       ('E20', 'fridge_filter_applied',         'CLIENT', 'P1'),
	       ('E21', 'ingredient_add_started',        'CLIENT', 'P0'),
	       ('E22', 'ingredient_added',              'SERVER', 'P0'),
	       ('E23', 'ingredient_edited',             'CLIENT', 'P1'),
	       ('E24', 'ingredient_deleted',            'CLIENT', 'P2'),
	       ('E25', 'ingredient_used',               'SERVER', 'P0'),
	       ('E26', 'ingredient_discarded',          'SERVER', 'P0'),
	       ('E27', 'ingredient_expired',            'SERVER', 'P0'),
	       ('E28', 'receipt_scan_started',          'CLIENT', 'P0'),
	       ('E30', 'receipt_scan_succeeded',        'SERVER', 'P0'),
	       ('E31', 'receipt_scan_failed',           'SERVER', 'P0'),
	       ('E32', 'receipt_item_edited',           'CLIENT', 'P0'),
	       ('E33', 'receipt_item_added_manually',   'CLIENT', 'P1'),
	       ('E34', 'receipt_saved',                 'SERVER', 'P0'),
	       ('E76', 'receipt_result_abandoned',      'CLIENT', 'P0'),
	       ('E35', 'receipt_list_viewed',           'CLIENT', 'P1'),
	       ('E36', 'receipt_detail_viewed',         'CLIENT', 'P2'),
	       ('E37', 'receipt_deleted',               'CLIENT', 'P1'),
	       ('E38', 'consumption_pattern_viewed',    'CLIENT', 'P0'),
	       ('E39', 'recipe_generate_started',       'CLIENT', 'P0'),
	       ('E40', 'recipe_generated',              'SERVER', 'P0'),
	       ('E41', 'recipe_generate_failed',        'SERVER', 'P0'),
	       ('E42', 'recipe_regenerated',            'CLIENT', 'P1'),
	       ('E43', 'recipe_detail_viewed',          'CLIENT', 'P0'),
	       ('E44', 'recipe_saved',                  'SERVER', 'P0'),
	       ('E45', 'recipe_unsaved',                'CLIENT', 'P1'),
	       ('E46', 'recipe_saved_list_viewed',      'CLIENT', 'P1'),
	       ('E47', 'step_play_started',             'CLIENT', 'P2'),
	       ('E48', 'cook_deduct_viewed',            'CLIENT', 'P1'),
	       ('E49', 'cook_completed',                'SERVER', 'P0'),
	       ('E50', 'cook_feedback_answered',        'CLIENT', 'P0'),
	       ('E77', 'recipe_favorited',              'CLIENT', 'P2'),
	       ('E51', 'meal_plan_setup_viewed',        'CLIENT', 'P0'),
	       ('E52', 'meal_plan_generate_started',    'CLIENT', 'P0'),
	       ('E78', 'meal_plan_overlap_answered',    'CLIENT', 'P1'),
	       ('E53', 'meal_plan_generated',           'SERVER', 'P0'),
	       ('E54', 'meal_plan_generate_failed',     'SERVER', 'P0'),
	       ('E56', 'meal_calendar_viewed',          'CLIENT', 'P1'),
	       ('E57', 'meal_day_viewed',               'CLIENT', 'P1'),
	       ('E58', 'meal_slot_opened',              'CLIENT', 'P0'),
	       ('E79', 'meal_slot_deleted',             'SERVER', 'P1'),
	       ('E80', 'meal_slot_replaced',            'SERVER', 'P1'),
	       ('E81', 'meal_slot_replace_failed',      'SERVER', 'P1'),
	       ('E62', 'cart_item_added',               'SERVER', 'P1'),
	       ('E63', 'cart_viewed',                   'CLIENT', 'P1'),
	       ('E64', 'cart_amount_changed',           'CLIENT', 'P2'),
	       ('E65', 'cart_items_deleted',            'CLIENT', 'P1'),
	       ('E82', 'cart_moved_to_fridge',          'SERVER', 'P1'),
	       ('E66', 'notification_sent',             'SERVER', 'P0'),
	       ('E67', 'notification_banner_clicked',   'CLIENT', 'P0'),
	       ('E68', 'notification_list_viewed',      'CLIENT', 'P1'),
	       ('E69', 'ranking_viewed',                'CLIENT', 'P1'),
	       ('E70', 'shared_recipe_viewed',          'CLIENT', 'P1'),
	       ('E71', 'shared_write_started',          'CLIENT', 'P1'),
	       ('E72', 'shared_recipe_published',       'SERVER', 'P1'),
	       ('E74', 'shared_recipe_reported',        'SERVER', 'P1'),
	       ('E75', 'weekly_reward_granted',         'SERVER', 'P1')
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.user_id, e.event_name, e.source, e.occurred_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
)
SELECT c.event_no, c.event_name, c.source, c.priority,
       COUNT(v.event_name)                                  AS rows,
       COUNT(DISTINCT v.user_id)                            AS users,
       COUNT(v.event_name) FILTER (WHERE v.source <> c.source) AS wrong_source_rows,
       MIN(v.occurred_at)                                   AS first_at,
       MAX(v.occurred_at)                                   AS last_at
FROM catalog c
LEFT JOIN ev v ON v.event_name = c.event_name
GROUP BY c.event_no, c.event_name, c.source, c.priority
UNION ALL
SELECT 'not in contract', v.event_name, MIN(v.source), NULL,
       COUNT(*), COUNT(DISTINCT v.user_id), NULL, MIN(v.occurred_at), MAX(v.occurred_at)
FROM ev v
WHERE v.event_name NOT IN (SELECT event_name FROM catalog)
GROUP BY v.event_name
ORDER BY priority NULLS FIRST, rows, event_no;

-- =============================================================================
-- V2. Duplicate suspects per event (same user, event, source and properties)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to,
	       INTERVAL '2 seconds'               AS near_gap
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ordered AS (
	SELECT e.user_id, e.event_name, e.source, e.occurred_at,
	       LAG(e.occurred_at) OVER (
	           PARTITION BY e.user_id, e.event_name, e.source, e.properties
	           ORDER BY e.occurred_at, e.id) AS prev_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
)
SELECT o.event_name, o.source,
       COUNT(*)                                                                    AS rows,
       COUNT(*) FILTER (WHERE o.occurred_at = o.prev_at)                           AS exact_dup_rows,
       COUNT(*) FILTER (WHERE o.occurred_at > o.prev_at
                          AND o.occurred_at - o.prev_at <= p.near_gap)              AS near_dup_rows,
       COUNT(DISTINCT o.user_id) FILTER (WHERE o.occurred_at - o.prev_at <= p.near_gap) AS dup_users
FROM ordered o, params p
GROUP BY o.event_name, o.source
HAVING COUNT(*) FILTER (WHERE o.occurred_at - o.prev_at <= p.near_gap) > 0
ORDER BY exact_dup_rows DESC, near_dup_rows DESC, o.event_name;

-- =============================================================================
-- V3. Duplicate suspects, one row per case (tester, event, time, gap)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to,
	       INTERVAL '2 seconds'               AS near_gap
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ordered AS (
	SELECT e.id, e.user_id, e.event_name, e.source, e.screen, e.occurred_at, e.created_at,
	       LAG(e.id) OVER w          AS prev_id,
	       LAG(e.occurred_at) OVER w AS prev_at
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
	WINDOW w AS (PARTITION BY e.user_id, e.event_name, e.source, e.properties ORDER BY e.occurred_at, e.id)
)
SELECT t.provider_user_id AS tester, o.event_name, o.source, o.screen,
       o.prev_id, o.id, o.occurred_at,
       ROUND(EXTRACT(EPOCH FROM (o.occurred_at - o.prev_at)) * 1000) AS gap_ms,
       o.created_at
FROM ordered o
JOIN testers t ON t.user_id = o.user_id
CROSS JOIN params p
WHERE o.occurred_at - o.prev_at <= p.near_gap
ORDER BY o.event_name, t.provider_user_id, o.occurred_at
LIMIT 200;

-- =============================================================================
-- V4. Common fields left empty per event
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
-- SERVER events the code records without a screen: scheduled / async jobs, and E89 (refund API passes null)
no_screen_server(event_name) AS (
	VALUES ('meal_plan_generated'), ('meal_plan_generate_failed'), ('notification_sent'), ('ingredient_expired'),
	       ('weekly_reward_granted'), ('subscription_renewed'), ('subscription_payment_failed'),
	       ('subscription_ended'), ('subscription_refunded')
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.event_name, e.source, e.session_id, e.screen, e.platform, e.app_version
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
)
SELECT v.source, v.event_name,
       COUNT(*)                                          AS rows,
       COUNT(*) FILTER (WHERE v.session_id IS NULL)      AS session_null,
       COUNT(*) FILTER (WHERE v.screen IS NULL)          AS screen_null,
       COUNT(*) FILTER (WHERE v.screen IS NULL
                          AND v.source = 'SERVER'
                          AND v.event_name NOT IN (SELECT event_name FROM no_screen_server)) AS screen_null_unexpected,
       COUNT(*) FILTER (WHERE v.screen = 'unknown')      AS screen_unknown,
       COUNT(*) FILTER (WHERE v.platform IS NULL)        AS platform_null,
       COUNT(*) FILTER (WHERE v.app_version IS NULL)     AS app_version_null,
       string_agg(DISTINCT v.platform, ', ')             AS platforms,
       string_agg(DISTINCT v.app_version, ', ')          AS app_versions
FROM ev v
GROUP BY v.source, v.event_name
ORDER BY v.source, v.event_name;

-- =============================================================================
-- V5. Personal data suspects in properties (keys and counts only, no values)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.id, e.event_name, e.source, e.properties
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
	  AND jsonb_typeof(e.properties) = 'object'
),
kv AS (
	SELECT v.id, v.event_name, v.source, p.key, p.value
	FROM ev v
	CROSS JOIN LATERAL jsonb_each(v.properties) AS p(key, value)
),
too_many_keys AS (
	SELECT v.event_name, v.source, COUNT(*) AS rows
	FROM ev v
	WHERE (SELECT COUNT(*) FROM jsonb_object_keys(v.properties)) > 25
	GROUP BY v.event_name, v.source
)
SELECT k.event_name, k.source, k.key,
       COUNT(*) FILTER (WHERE jsonb_typeof(k.value) = 'string' AND k.value #>> '{}' LIKE '%@%')  AS has_at_sign,
       COUNT(*) FILTER (WHERE jsonb_typeof(k.value) = 'string' AND k.value #>> '{}' ~ '[가-힣]')   AS has_hangul,
       COUNT(*) FILTER (WHERE jsonb_typeof(k.value) IN ('object', 'array'))                     AS nested,
       NULL::bigint                                                                             AS over_25_keys_rows,
       MIN(k.id) FILTER (WHERE (jsonb_typeof(k.value) = 'string'
                                AND (k.value #>> '{}' LIKE '%@%' OR k.value #>> '{}' ~ '[가-힣]'))
                               OR jsonb_typeof(k.value) IN ('object', 'array'))                 AS first_event_id
FROM kv k
GROUP BY k.event_name, k.source, k.key
HAVING COUNT(*) FILTER (WHERE (jsonb_typeof(k.value) = 'string'
                               AND (k.value #>> '{}' LIKE '%@%' OR k.value #>> '{}' ~ '[가-힣]'))
                              OR jsonb_typeof(k.value) IN ('object', 'array')) > 0
UNION ALL
SELECT m.event_name, m.source, '(all keys)', NULL, NULL, NULL, m.rows, NULL
FROM too_many_keys m
ORDER BY 1, 3;

-- =============================================================================
-- V6. Send delay per source (created_at - occurred_at, seconds)
-- =============================================================================
WITH params AS (
	SELECT TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
	  -- smoke run on tester21-24: AND u.provider_user_id ~ '^tester2[1-4]$'  (and drop the line above)
),
ev AS (
	SELECT e.source, EXTRACT(EPOCH FROM (e.created_at - e.occurred_at)) AS delay_sec
	FROM events e, params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	  AND e.user_id IN (SELECT user_id FROM testers)
)
SELECT v.source,
       COUNT(*)                                                           AS rows,
       ROUND(percentile_cont(0.5)  WITHIN GROUP (ORDER BY v.delay_sec)::numeric, 1) AS median_sec,
       ROUND(percentile_cont(0.95) WITHIN GROUP (ORDER BY v.delay_sec)::numeric, 1) AS p95_sec,
       ROUND(MAX(v.delay_sec)::numeric, 1)                                AS max_sec,
       COUNT(*) FILTER (WHERE v.delay_sec < 0)                            AS negative_rows,
       COUNT(*) FILTER (WHERE v.delay_sec > 600)                          AS over_10min_rows
FROM ev v
GROUP BY v.source
ORDER BY v.source;
