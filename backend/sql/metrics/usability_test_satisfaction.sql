-- Usability test satisfaction scores (issue #441, 1st and 2nd round).
-- Read-only SELECTs on `test_satisfaction_scores`, `test_satisfaction_reviews` + `users`. Question codes come from SatisfactionQuestion (12 codes, scale 1-5).
-- This file does not replace usability_test_tasks.sql (#378, task success from events).
--
-- Who is counted
-- - users.provider = 'TEST' and provider_user_id tester01..tester20 only.
--   Group 개발자 = tester01-10, group 일반인 = tester11-20. tester21-24 (smoke/spare) are never counted.
-- - One round per block: set `round_no` (1 = 12/2, 2 = 12/7 onward). The server decides the round from the date.
--
-- How to run
-- 1. In every block, edit round_no (default 1). S6 also has period_from / period_to: for round 2 set them to 2026-12-07 ~ 2026-12-08 too.
-- 2. Run one block at a time (psql, DBeaver). Write results as "N명 중 평균 X.X점" (10 per group, small gaps mean nothing).
--
-- Reading the numbers
-- - Scale: 1 전혀 아니에요, 2 아니에요, 3 보통이에요, 4 그래요, 5 아주 그래요. Higher is better.
-- - answered = testers who saved that question. A tester who skipped the form has no rows, so check S2 first.
-- - Questions are grouped by task, in the order testers do them (2026-12-01): recipe_* (task 1), receipt_* (task 2), meal_* (task 3).
-- - Scores are saved from the screen only, so a tester who did not finish a task can still have scores. Run S6 to see who has the success events.
-- - Run S0 before 12/2: rows saved by tester01-20 before the test starts would count as round 1.

-- =============================================================================
-- S0. Before the test: rows tester01-20 already have (should be 0 before 12/2)
-- If someone opened the rating screen early, that score counts as round 1 and the real tester is sent to the "already finished" notice (/test/rating/finished, #472) instead of the input screen.
-- Check this on the production DB before the test starts, and delete those rows only after the team agrees (see the cleanup note in metrics-sql.md).
-- =============================================================================
SELECT 'scores' AS kind, u.provider_user_id, COUNT(*) AS saved_rows, MIN(s.created_at) AS first_saved_at, MAX(s.updated_at) AS last_saved_at
FROM test_satisfaction_scores s
JOIN users u ON u.id = s.user_id
WHERE u.provider = 'TEST' AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
GROUP BY u.provider_user_id
UNION ALL
SELECT 'reviews', u.provider_user_id, COUNT(*), MIN(r.created_at), MAX(r.updated_at)
FROM test_satisfaction_reviews r
JOIN users u ON u.id = r.user_id
WHERE u.provider = 'TEST' AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
GROUP BY u.provider_user_id
ORDER BY 1, 2;

-- =============================================================================
-- S1. Per question and group: answered / average / distribution
-- =============================================================================
WITH params AS (
	SELECT 1 AS round_no
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
)
SELECT split_part(s.question_code, '_', 1) AS task_key,
       s.question_code,
       t.grp,
       COUNT(*)                                  AS answered_users,
       ROUND(AVG(s.score), 2)                    AS avg_score,
       COUNT(*) FILTER (WHERE s.score = 1)       AS score_1,
       COUNT(*) FILTER (WHERE s.score = 2)       AS score_2,
       COUNT(*) FILTER (WHERE s.score = 3)       AS score_3,
       COUNT(*) FILTER (WHERE s.score = 4)       AS score_4,
       COUNT(*) FILTER (WHERE s.score = 5)       AS score_5
FROM test_satisfaction_scores s
JOIN testers t ON t.user_id = s.user_id
CROSS JOIN params p
WHERE s.round = p.round_no
GROUP BY split_part(s.question_code, '_', 1), s.question_code, t.grp
ORDER BY CASE split_part(s.question_code, '_', 1) WHEN 'recipe' THEN 1 WHEN 'receipt' THEN 2 ELSE 3 END, s.question_code, t.grp;

-- =============================================================================
-- S2. Per tester: how many of the 12 questions were answered, and the average
-- =============================================================================
WITH params AS (
	SELECT 1 AS round_no
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
)
SELECT t.provider_user_id,
       t.grp,
       COUNT(s.question_code)      AS answered_questions,
       12 - COUNT(s.question_code) AS missing_questions,
       ROUND(AVG(s.score), 2)      AS avg_score,
       MAX(s.updated_at)           AS last_saved_at
FROM testers t
CROSS JOIN params p
LEFT JOIN test_satisfaction_scores s ON s.user_id = t.user_id AND s.round = p.round_no
GROUP BY t.provider_user_id, t.grp
ORDER BY t.provider_user_id;

-- =============================================================================
-- S3. Per task and group: average of the task's questions (testers who answered all 4 of that task)
-- =============================================================================
WITH params AS (
	SELECT 1 AS round_no
),
testers AS (
	SELECT u.id AS user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
),
per_user AS (
	SELECT s.user_id, split_part(s.question_code, '_', 1) AS task_key,
	       COUNT(*) AS answered, AVG(s.score) AS avg_score
	FROM test_satisfaction_scores s
	CROSS JOIN params p
	WHERE s.round = p.round_no
	GROUP BY s.user_id, split_part(s.question_code, '_', 1)
)
SELECT CASE pu.task_key WHEN 'recipe' THEN '① AI 레시피' WHEN 'receipt' THEN '② 영수증' ELSE '③ AI 식단표' END AS task,
       t.grp,
       COUNT(*)                   AS testers_all_answered,
       ROUND(AVG(pu.avg_score), 2) AS avg_score
FROM per_user pu
JOIN testers t ON t.user_id = pu.user_id
WHERE pu.answered = 4
GROUP BY pu.task_key, t.grp
ORDER BY CASE pu.task_key WHEN 'recipe' THEN 1 WHEN 'receipt' THEN 2 ELSE 3 END, t.grp;

-- =============================================================================
-- S4. Rows with a question code outside the 12 (should be empty; the server rejects unknown codes)
-- =============================================================================
SELECT s.question_code, COUNT(*) AS cnt
FROM test_satisfaction_scores s
WHERE s.question_code NOT IN ('receipt_read', 'receipt_amount', 'receipt_fix', 'receipt_fridge',
                              'recipe_start', 'recipe_fridge', 'recipe_steps', 'recipe_wait',
                              'meal_setup', 'meal_notice', 'meal_fit', 'meal_open')
GROUP BY s.question_code;

-- =============================================================================
-- S5. Per-task reviews (free text) with the tester and group, newest first within a task
-- (reviews can contain personal data a tester typed by mistake: read them, do not paste them into issues or chats as they are)
-- =============================================================================
WITH params AS (
	SELECT 1 AS round_no
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
)
SELECT CASE r.task_key WHEN 'recipe' THEN '① AI 레시피' WHEN 'receipt' THEN '② 영수증' ELSE '③ AI 식단표' END AS task,
       t.provider_user_id,
       t.grp,
       r.content,
       r.updated_at
FROM test_satisfaction_reviews r
JOIN testers t ON t.user_id = r.user_id
CROSS JOIN params p
WHERE r.round = p.round_no
ORDER BY CASE r.task_key WHEN 'recipe' THEN 1 WHEN 'receipt' THEN 2 ELSE 3 END, r.updated_at DESC;

-- =============================================================================
-- S6. Scores vs. task success: did each tester who saved scores also succeed at the three tasks?
-- The screen does not stop a tester who did not finish a task from saving scores (the "완료" check is theirs to press),
-- so use this to separate scores from testers who finished all three tasks (all_tasks_succeeded = true) from the rest.
-- Task success events come from usability_test_tasks.sql: recipe_generated, receipt_saved, meal_plan_generated (is_seed = false, inside the window).
-- =============================================================================
-- When round_no = 2, also change the period to 2026-12-07 ~ 2026-12-08, or round-2 scores get round-1 task results.
WITH params AS (
	SELECT 1 AS round_no,
	       TIMESTAMP '2026-12-02 00:00:00' AS period_from,
	       TIMESTAMP '2026-12-03 00:00:00' AS period_to
),
testers AS (
	SELECT u.id AS user_id, u.provider_user_id,
	       CASE WHEN substring(u.provider_user_id FROM 7)::int <= 10 THEN '개발자' ELSE '일반인' END AS grp
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
),
done AS (
	SELECT e.user_id,
	       BOOL_OR(e.event_name = 'recipe_generated')    AS recipe_ok,
	       BOOL_OR(e.event_name = 'receipt_saved')       AS receipt_ok,
	       BOOL_OR(e.event_name = 'meal_plan_generated') AS meal_ok
	FROM events e
	CROSS JOIN params p
	WHERE e.event_name IN ('recipe_generated', 'receipt_saved', 'meal_plan_generated')
	  AND e.is_seed = false
	  AND e.occurred_at >= p.period_from AND e.occurred_at < p.period_to
	GROUP BY e.user_id
),
scored AS (
	SELECT s.user_id, COUNT(*) AS answered_questions, ROUND(AVG(s.score), 2) AS avg_score
	FROM test_satisfaction_scores s
	CROSS JOIN params p
	WHERE s.round = p.round_no
	GROUP BY s.user_id
)
SELECT t.provider_user_id,
       t.grp,
       COALESCE(sc.answered_questions, 0)       AS answered_questions,
       sc.avg_score,
       COALESCE(d.recipe_ok, false)             AS recipe_ok,
       COALESCE(d.receipt_ok, false)            AS receipt_ok,
       COALESCE(d.meal_ok, false)               AS meal_ok,
       COALESCE(d.recipe_ok AND d.receipt_ok AND d.meal_ok, false) AS all_tasks_succeeded
FROM testers t
LEFT JOIN scored sc ON sc.user_id = t.user_id
LEFT JOIN done d ON d.user_id = t.user_id
ORDER BY t.provider_user_id;
