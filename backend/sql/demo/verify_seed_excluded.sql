-- Verify demo seed events are excluded from real-metric filters (#187).
-- Run after seed_demo.sql. Expect: seed_rows > 0, m00_real_rate IS NULL
-- (same as empty for is_seed = false), and toggling seed does not change real M00.
-- Counts only this script's rows (app_version / session), not other is_seed sources (#376).

WITH params AS (
	SELECT
		(CURRENT_DATE - 7)::timestamp AS period_from,
		CURRENT_DATE::timestamp AS period_to
),
seed_counts AS (
	SELECT
		count(*) FILTER (
			WHERE app_version = 'demo-seed' OR session_id LIKE 'demo-seed-%'
		) AS seed_rows,
		count(*) FILTER (WHERE NOT is_seed) AS real_rows
	FROM events
),
m00_real AS (
	SELECT
		count(*) FILTER (WHERE event_name = 'ingredient_used') AS used_n,
		count(*) FILTER (
			WHERE event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
		) AS denom
	FROM events e
	CROSS JOIN params p
	WHERE e.is_seed = false
	  AND e.occurred_at >= p.period_from
	  AND e.occurred_at < p.period_to
	  AND e.event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
),
m00_seed_only AS (
	SELECT
		count(*) FILTER (WHERE event_name = 'ingredient_used') AS used_n,
		count(*) FILTER (
			WHERE event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
		) AS denom
	FROM events e
	CROSS JOIN params p
	WHERE (e.app_version = 'demo-seed' OR e.session_id LIKE 'demo-seed-%')
	  AND e.occurred_at >= p.period_from
	  AND e.occurred_at < p.period_to
	  AND e.event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
)
SELECT
	s.seed_rows,
	s.real_rows,
	CASE WHEN r.denom = 0 THEN NULL ELSE r.used_n::numeric / r.denom END AS m00_real_rate,
	CASE WHEN k.denom = 0 THEN NULL ELSE k.used_n::numeric / k.denom END AS m00_seed_only_if_counted,
	-- Contract check: metrics SQL uses is_seed = false, so seed-only window looks empty
	CASE WHEN r.denom = 0 THEN NULL ELSE r.used_n::numeric / r.denom END AS m00_with_seed_filter_false,
	(s.seed_rows > 0) AS has_seed_rows,
	(k.denom > 0) AS seed_has_m00_events
FROM seed_counts s
CROSS JOIN m00_real r
CROSS JOIN m00_seed_only k;
