-- Usability test bug reports (issue #460, 1st and 2nd round).
-- Read-only SELECTs on `test_bug_reports` + `users`. Testers send these from the "버그 신고" sheet during the test.
-- This file does not replace usability_test_tasks.sql (#378) or usability_test_satisfaction.sql (#441).
--
-- Who is counted
-- - users.provider = 'TEST' and provider_user_id tester01..tester20 only.
--   Group 개발자 = tester01-10, group 일반인 = tester11-20. tester21-24 (smoke/spare) are never counted.
-- - One round per block: set `round_no` (1 = 12/2, 2 = 12/7 onward). The server decides the round from the date.
--
-- How to run
-- 1. In every block, edit round_no (default 1).
-- 2. Run one block at a time (psql, DBeaver).
--
-- Reading the results
-- - severity: critical 앱을 못 쓰겠어요, high 이 기능을 못 끝냈어요, medium 되기는 하는데 이상해요, low 글자나 모양이 이상해요 (#369).
--   The tester picks it, so the team re-checks it before filing an issue.
-- - content is free text. A tester may type personal data by mistake, so read it in the SQL client and
--   do not paste it into issues or chats as it is. Rewrite the symptom in your own words when filing an issue.
-- - A tester may send the same problem twice (every send is a row). B1 shows them next to each other by tester and time.
-- - If the server save failed, the report stays only on that device's /test list, marked "서버 저장 안 됨".
--   Before a device is reset, open /test on it and copy only those reports (the others are already here).
-- - Run B0 before 12/2: reports sent by tester01-20 before the test starts would count as round 1.

-- =============================================================================
-- B0. Before the test: reports tester01-20 already have (should be 0 before 12/2)
-- Delete them only after the team agrees (see the cleanup note in metrics-sql.md).
-- =============================================================================
SELECT u.provider_user_id, b.round, COUNT(*) AS reports, MIN(b.created_at) AS first_sent_at, MAX(b.created_at) AS last_sent_at
FROM test_bug_reports b
JOIN users u ON u.id = b.user_id
WHERE u.provider = 'TEST' AND u.provider_user_id ~ '^tester(0[1-9]|1[0-9]|20)$'
GROUP BY u.provider_user_id, b.round
ORDER BY 1, 2;

-- =============================================================================
-- B1. Every report of the round, most severe first, then by tester and time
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
SELECT b.id,
       b.created_at,
       t.provider_user_id,
       t.grp,
       b.severity,
       b.page_path,
       b.content
FROM test_bug_reports b
JOIN testers t ON t.user_id = b.user_id
CROSS JOIN params p
WHERE b.round = p.round_no
ORDER BY array_position(ARRAY['critical', 'high', 'medium', 'low']::varchar[], b.severity),
         t.provider_user_id, b.created_at;

-- =============================================================================
-- B2. Reports per severity and group (how many testers sent at least one)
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
SELECT b.severity,
       t.grp,
       COUNT(*)                  AS reports,
       COUNT(DISTINCT b.user_id) AS testers
FROM test_bug_reports b
JOIN testers t ON t.user_id = b.user_id
CROSS JOIN params p
WHERE b.round = p.round_no
GROUP BY b.severity, t.grp
ORDER BY array_position(ARRAY['critical', 'high', 'medium', 'low']::varchar[], b.severity), t.grp;

-- =============================================================================
-- B3. Reports per page (path without the query), to find where problems gather
-- =============================================================================
WITH params AS (
	SELECT 1 AS round_no
),
testers AS (
	SELECT u.id AS user_id
	FROM users u
	WHERE u.provider = 'TEST'
	  AND u.provider_user_id ~ '^tester[0-9]{2}$'
	  AND substring(u.provider_user_id FROM 7)::int BETWEEN 1 AND 20
)
SELECT split_part(b.page_path, '?', 1)                   AS page,
       COUNT(*)                                          AS reports,
       COUNT(DISTINCT b.user_id)                         AS testers,
       COUNT(*) FILTER (WHERE b.severity = 'critical')   AS critical,
       COUNT(*) FILTER (WHERE b.severity = 'high')       AS high,
       COUNT(*) FILTER (WHERE b.severity = 'medium')     AS medium,
       COUNT(*) FILTER (WHERE b.severity = 'low')        AS low
FROM test_bug_reports b
JOIN testers t ON t.user_id = b.user_id
CROSS JOIN params p
WHERE b.round = p.round_no
GROUP BY split_part(b.page_path, '?', 1)
ORDER BY reports DESC, page;
