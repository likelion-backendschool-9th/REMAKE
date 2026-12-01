package com.remake.event.adapter.out.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.event.application.port.out.LoadEventMetricsPort;

import lombok.RequiredArgsConstructor;

/**
 * events 집계. 식은 sql/metrics/core_metrics_m00_m20.sql 과 같다.
 * NamedParameterJdbcTemplate은 :: 캐스트를 파라미터로 보므로 CAST만 쓴다.
 */
@Component
@RequiredArgsConstructor
class EventMetricsPersistenceAdapter implements LoadEventMetricsPort {

	private static final String PERIOD = """
			e.occurred_at >= :from AND e.occurred_at < :to
			  AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)""";

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public CountRatio northStar(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return northStarByWindow(List.of(new TimeWindow(from, to)), excludeSeed).get(0);
	}

	@Override
	public List<CountRatio> northStarByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return ratiosByWindow(windows, excludeSeed,
				List.of("ingredient_used", "ingredient_discarded", "ingredient_expired"), "ingredient_used");
	}

	@Override
	public DiscardedCost discarded(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.queryForObject("""
				SELECT COALESCE(SUM(CAST(e.properties->>'cost_amount' AS numeric))
				         FILTER (WHERE CAST(e.properties->>'has_price' AS boolean) IS TRUE), 0) AS amount,
				       COUNT(*) FILTER (WHERE CAST(e.properties->>'has_price' AS boolean) IS NOT TRUE
				                          OR e.properties->>'has_price' IS NULL) AS no_price_count
				FROM events e
				WHERE e.event_name = 'ingredient_discarded'
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed), (rs, row) -> new DiscardedCost(
				rs.getBigDecimal("amount"), rs.getLong("no_price_count")));
	}

	@Override
	public CountRatio onboarding(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				WITH signups AS (
				    SELECT e.user_id, MIN(e.occurred_at) AS signed_up_at
				    FROM events e
				    WHERE e.event_name = 'signup_completed'
				      AND e.user_id IS NOT NULL
				      AND %s
				    GROUP BY e.user_id
				),
				completed AS (
				    SELECT s.user_id
				    FROM signups s
				    JOIN events o ON o.user_id = s.user_id
				                 AND o.event_name = 'onboarding_completed'
				                 AND (CAST(:excludeSeed AS boolean) = false OR o.is_seed = false)
				                 AND o.occurred_at >= s.signed_up_at
				                 AND o.occurred_at < s.signed_up_at + INTERVAL '24 hours'
				    GROUP BY s.user_id
				)
				SELECT (SELECT COUNT(*) FROM completed) AS numerator,
				       (SELECT COUNT(*) FROM signups) AS denominator
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio firstIngredient(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				WITH signups AS (
				    SELECT e.user_id, MIN(e.occurred_at) AS signed_up_at
				    FROM events e
				    WHERE e.event_name = 'signup_completed'
				      AND e.user_id IS NOT NULL
				      AND %s
				    GROUP BY e.user_id
				),
				added AS (
				    SELECT s.user_id
				    FROM signups s
				    JOIN events a ON a.user_id = s.user_id
				                 AND a.event_name = 'ingredient_added'
				                 AND (CAST(:excludeSeed AS boolean) = false OR a.is_seed = false)
				                 AND a.occurred_at >= s.signed_up_at
				                 AND a.occurred_at < s.signed_up_at + INTERVAL '24 hours'
				    GROUP BY s.user_id
				)
				SELECT (SELECT COUNT(*) FROM added) AS numerator,
				       (SELECT COUNT(*) FROM signups) AS denominator
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio ocrSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				SELECT COUNT(*) FILTER (WHERE e.event_name = 'receipt_scan_succeeded') AS numerator,
				       COUNT(*) AS denominator
				FROM events e
				WHERE e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed')
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public AmountRatio ocrEdit(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return amount("""
				SELECT COALESCE(SUM(
				           %s + %s
				       ), 0) AS numerator,
				       COALESCE(SUM(%s), 0) AS denominator
				FROM events e
				WHERE e.event_name IN ('receipt_saved', 'receipt_result_abandoned')
				  AND %s
				""".formatted(numericProperty("edited_item_count"), numericProperty("deleted_item_count"),
				numericProperty("ocr_item_count"), PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public AmountRatio receiptTime(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return amount("""
				WITH receipt_per_item AS (
				    SELECT CAST(e.properties->>'duration_sec' AS numeric)
				             / NULLIF(CAST(e.properties->>'registered_count' AS numeric), 0) AS sec_per_item
				    FROM events e
				    WHERE e.event_name = 'receipt_saved'
				      AND e.properties->>'duration_sec' IS NOT NULL
				      AND e.properties->>'registered_count' IS NOT NULL
				      AND %s
				),
				manual_sec AS (
				    SELECT CAST(e.properties->>'duration_sec' AS numeric) AS duration_sec
				    FROM events e
				    WHERE e.event_name = 'ingredient_added'
				      AND e.properties->>'add_source' = 'manual'
				      AND e.properties->>'duration_sec' IS NOT NULL
				      AND %s
				)
				SELECT CAST((SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY sec_per_item)
				             FROM receipt_per_item WHERE sec_per_item IS NOT NULL) AS numeric) AS numerator,
				       CAST((SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_sec)
				             FROM manual_sec) AS numeric) AS denominator
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio notificationView(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				WITH sent AS (
				    SELECT DISTINCT e.user_id, CAST(e.occurred_at AS date) AS day
				    FROM events e
				    WHERE e.event_name = 'notification_sent'
				      AND e.properties->>'notification_type' = 'expiry_soon'
				      AND e.user_id IS NOT NULL
				      AND %s
				),
				viewed AS (
				    SELECT DISTINCT e.user_id, CAST(e.occurred_at AS date) AS day
				    FROM events e
				    WHERE e.event_name IN ('notification_banner_clicked', 'notification_list_viewed')
				      AND e.user_id IS NOT NULL
				      AND %s
				)
				SELECT COUNT(*) FILTER (WHERE v.user_id IS NOT NULL) AS numerator,
				       COUNT(*) AS denominator
				FROM sent s
				LEFT JOIN viewed v ON v.user_id = s.user_id AND v.day = s.day
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio expiringUse(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				SELECT COUNT(*) FILTER (WHERE e.event_name = 'ingredient_used') AS numerator,
				       COUNT(*) AS denominator
				FROM events e
				WHERE (
				        (e.event_name IN ('ingredient_used', 'ingredient_discarded')
				         AND e.properties->>'expiry_status' IN ('danger', 'soon'))
				     OR e.event_name = 'ingredient_expired'
				      )
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio cookRate(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				WITH generated AS (
				    SELECT DISTINCT e.properties->>'recipe_id' AS recipe_id
				    FROM events e
				    WHERE e.event_name = 'recipe_generated'
				      AND e.properties->>'recipe_id' IS NOT NULL
				      AND %s
				),
				cooked AS (
				    SELECT DISTINCT e.properties->>'recipe_id' AS recipe_id
				    FROM events e
				    WHERE e.event_name = 'cook_completed'
				      AND e.properties->>'recipe_id' IS NOT NULL
				      AND %s
				)
				SELECT (SELECT COUNT(*) FROM generated g
				        JOIN cooked c ON c.recipe_id = g.recipe_id) AS numerator,
				       (SELECT COUNT(*) FROM generated) AS denominator
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio aiSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				SELECT COUNT(*) FILTER (WHERE e.event_name IN (
				           'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced')) AS numerator,
				       COUNT(*) AS denominator
				FROM events e
				WHERE e.event_name IN (
				          'recipe_generated', 'recipe_generate_failed',
				          'meal_plan_generated', 'meal_plan_generate_failed',
				          'meal_slot_replaced', 'meal_slot_replace_failed')
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public List<KindStats> aiByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.query("""
				SELECT kind,
				       COUNT(*) FILTER (WHERE event_name IN (
				           'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced')) AS success,
				       COUNT(*) FILTER (WHERE event_name IN (
				           'recipe_generate_failed', 'meal_plan_generate_failed', 'meal_slot_replace_failed')) AS failure,
				       COUNT(*) FILTER (WHERE error_code IN ('NO_INGREDIENTS', 'MEAL_PLAN_NO_INGREDIENTS')) AS no_ingredients,
				       COUNT(DISTINCT user_id) AS calling_users
				FROM (
				    SELECT e.event_name,
				           e.user_id,
				           e.properties->>'error_code' AS error_code,
				           CASE
				               WHEN e.event_name IN ('recipe_generated', 'recipe_generate_failed') THEN 'recipe'
				               WHEN e.event_name IN ('meal_plan_generated', 'meal_plan_generate_failed') THEN 'meal_plan'
				               WHEN e.event_name IN ('meal_slot_replaced', 'meal_slot_replace_failed') THEN 'slot_replace'
				           END AS kind
				    FROM events e
				    WHERE e.event_name IN (
				              'recipe_generated', 'recipe_generate_failed',
				              'meal_plan_generated', 'meal_plan_generate_failed',
				              'meal_slot_replaced', 'meal_slot_replace_failed')
				      AND %s
				) rows
				GROUP BY kind
				ORDER BY kind
				""".formatted(PERIOD), period(from, to, excludeSeed), (rs, row) -> kind(rs));
	}

	@Override
	public List<Latency> latency(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.query("""
				SELECT kind,
				       COUNT(*) AS samples,
				       CAST(percentile_cont(0.5) WITHIN GROUP (ORDER BY duration_ms) AS numeric) AS p50,
				       CAST(percentile_cont(0.95) WITHIN GROUP (ORDER BY duration_ms) AS numeric) AS p95
				FROM (
				    SELECT CASE
				               WHEN e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed') THEN 'ocr'
				               WHEN e.event_name IN ('recipe_generated', 'recipe_generate_failed') THEN 'recipe'
				               WHEN e.event_name IN ('meal_plan_generated', 'meal_plan_generate_failed') THEN 'meal_plan'
				               WHEN e.event_name IN ('meal_slot_replaced', 'meal_slot_replace_failed') THEN 'slot_replace'
				           END AS kind,
				           CAST(e.properties->>'duration_ms' AS numeric) AS duration_ms
				    FROM events e
				    WHERE e.event_name IN (
				              'receipt_scan_succeeded', 'receipt_scan_failed',
				              'recipe_generated', 'recipe_generate_failed',
				              'meal_plan_generated', 'meal_plan_generate_failed',
				              'meal_slot_replaced', 'meal_slot_replace_failed')
				      AND e.properties->>'duration_ms' IS NOT NULL
				      AND %s
				) rows
				GROUP BY kind
				ORDER BY kind
				""".formatted(PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new Latency(rs.getString("kind"), rs.getLong("samples"),
						rs.getBigDecimal("p50"), rs.getBigDecimal("p95")));
	}

	@Override
	public CountRatio mealSlotOpen(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				WITH plans AS (
				    SELECT e.user_id, MIN(e.occurred_at) AS generated_at
				    FROM events e
				    WHERE e.event_name = 'meal_plan_generated'
				      AND e.user_id IS NOT NULL
				      AND %s
				    GROUP BY e.user_id
				),
				opened AS (
				    SELECT p.user_id
				    FROM plans p
				    JOIN events s ON s.user_id = p.user_id
				                 AND s.event_name = 'meal_slot_opened'
				                 AND (CAST(:excludeSeed AS boolean) = false OR s.is_seed = false)
				                 AND s.occurred_at >= p.generated_at
				                 AND s.occurred_at < p.generated_at + INTERVAL '7 days'
				    GROUP BY p.user_id
				)
				SELECT (SELECT COUNT(*) FROM opened) AS numerator,
				       (SELECT COUNT(*) FROM plans) AS denominator
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public AmountRatio cartConversion(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return amount("""
				SELECT (
				    SELECT COALESCE(SUM(CAST(e.properties->>'moved_count' AS numeric)), 0)
				    FROM events e
				    WHERE e.event_name = 'cart_moved_to_fridge' AND %s
				) + (
				    SELECT COALESCE(SUM(CAST(e.properties->>'cart_removed_count' AS numeric)), 0)
				    FROM events e
				    WHERE e.event_name = 'receipt_saved' AND %s
				) AS numerator,
				(
				    SELECT COALESCE(SUM(CAST(e.properties->>'item_count' AS numeric)), 0)
				    FROM events e
				    WHERE e.event_name = 'cart_item_added' AND %s
				) AS denominator
				""".formatted(PERIOD, PERIOD, PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public CountRatio sharedWrite(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				SELECT COUNT(*) FILTER (WHERE e.event_name = 'shared_recipe_published') AS numerator,
				       COUNT(*) FILTER (WHERE e.event_name = 'shared_write_started') AS denominator
				FROM events e
				WHERE e.event_name IN ('shared_write_started', 'shared_recipe_published')
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public SharedCounts sharedCounts(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.queryForObject("""
				SELECT
				    (SELECT COUNT(*) FROM events e
				     WHERE e.event_name = 'shared_recipe_viewed' AND %s) AS viewed,
				    (SELECT COUNT(*) FROM events e
				     WHERE e.event_name = 'recipe_saved'
				       AND e.properties->>'save_source' = 'shared' AND %s) AS saves,
				    (SELECT COUNT(*) FROM events e
				     WHERE e.event_name = 'shared_recipe_reported' AND %s) AS reports
				""".formatted(PERIOD, PERIOD, PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new SharedCounts(rs.getLong("viewed"), rs.getLong("saves"), rs.getLong("reports")));
	}

	@Override
	public RetentionStats retention(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf) {
		return jdbc.queryForObject("""
				WITH signups AS (
				    SELECT e.user_id, MIN(CAST(e.occurred_at AS date)) AS signup_day
				    FROM events e
				    WHERE e.event_name = 'signup_completed'
				      AND e.user_id IS NOT NULL
				      AND %s
				    GROUP BY e.user_id
				),
				opens AS (
				    SELECT e.user_id, CAST(e.occurred_at AS date) AS open_day
				    FROM events e
				    WHERE e.event_name = 'app_opened'
				      AND e.user_id IS NOT NULL
				      AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)
				)
				SELECT
				    (SELECT COUNT(*) FROM signups s
				     WHERE s.signup_day + 1 < CAST(:asOf AS date)) AS d1_eligible,
				    (SELECT COUNT(*) FROM signups s
				     WHERE s.signup_day + 1 < CAST(:asOf AS date)
				       AND EXISTS (
				           SELECT 1 FROM opens o WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 1
				       )) AS d1_retained,
				    (SELECT COUNT(*) FROM signups s
				     WHERE s.signup_day + 7 < CAST(:asOf AS date)) AS d7_eligible,
				    (SELECT COUNT(*) FROM signups s
				     WHERE s.signup_day + 7 < CAST(:asOf AS date)
				       AND EXISTS (
				           SELECT 1 FROM opens o WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 7
				       )) AS d7_retained,
				    (SELECT COUNT(DISTINCT e.user_id) FROM events e
				     WHERE e.event_name = 'app_opened' AND e.user_id IS NOT NULL AND %s) AS wau
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed).addValue("asOf", asOf),
				(rs, row) -> new RetentionStats(rs.getLong("d1_eligible"), rs.getLong("d1_retained"),
						rs.getLong("d7_eligible"), rs.getLong("d7_retained"), rs.getLong("wau")));
	}

	@Override
	public CallStats calls(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.queryForObject("""
				SELECT
				    COUNT(*) FILTER (WHERE e.event_name IN (
				        'receipt_scan_succeeded', 'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced'
				    )) AS success_calls,
				    COUNT(*) FILTER (WHERE e.event_name IN (
				        'receipt_scan_failed', 'recipe_generate_failed', 'meal_plan_generate_failed',
				        'meal_slot_replace_failed'
				    )) AS failure_calls,
				    COUNT(DISTINCT e.user_id) FILTER (WHERE e.event_name IN (
				        'receipt_scan_succeeded', 'receipt_scan_failed',
				        'recipe_generated', 'recipe_generate_failed',
				        'meal_plan_generated', 'meal_plan_generate_failed',
				        'meal_slot_replaced', 'meal_slot_replace_failed'
				    )) AS calling_users,
				    COUNT(DISTINCT e.user_id) FILTER (WHERE e.event_name = 'quota_exceeded') AS quota_users,
				    COUNT(*) FILTER (WHERE e.event_name = 'weekly_reward_granted') AS reward_events
				FROM events e
				WHERE e.event_name IN (
				          'receipt_scan_succeeded', 'receipt_scan_failed',
				          'recipe_generated', 'recipe_generate_failed',
				          'meal_plan_generated', 'meal_plan_generate_failed',
				          'meal_slot_replaced', 'meal_slot_replace_failed',
				          'quota_exceeded', 'weekly_reward_granted')
				  AND %s
				""".formatted(PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new CallStats(rs.getLong("success_calls"), rs.getLong("failure_calls"),
						rs.getLong("calling_users"), rs.getLong("quota_users"), rs.getLong("reward_events")));
	}

	@Override
	public Map<String, Long> distinctUsers(LocalDateTime from, LocalDateTime to, boolean excludeSeed,
			List<String> eventNames) {
		Map<String, Long> counts = new LinkedHashMap<>();
		jdbc.query("""
				SELECT e.event_name, COUNT(DISTINCT e.user_id) AS user_count
				FROM events e
				WHERE e.user_id IS NOT NULL
				  AND e.event_name IN (:names)
				  AND %s
				GROUP BY e.event_name
				""".formatted(PERIOD), period(from, to, excludeSeed).addValue("names", eventNames), rs -> {
			counts.put(rs.getString("event_name"), rs.getLong("user_count"));
		});
		return counts;
	}

	@Override
	public List<CategoryUsage> usageByCategory(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.query("""
				SELECT e.properties->>'category_code' AS category_code,
				       COUNT(*) FILTER (WHERE e.event_name = 'ingredient_used') AS used_count,
				       COUNT(*) FILTER (WHERE e.event_name = 'ingredient_discarded') AS discarded_count,
				       COUNT(*) FILTER (WHERE e.event_name = 'ingredient_expired') AS expired_count
				FROM events e
				WHERE e.event_name IN ('ingredient_used', 'ingredient_discarded', 'ingredient_expired')
				  AND %s
				GROUP BY e.properties->>'category_code'
				ORDER BY e.properties->>'category_code' NULLS FIRST
				""".formatted(PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new CategoryUsage(rs.getString("category_code"), rs.getLong("used_count"),
						rs.getLong("discarded_count"), rs.getLong("expired_count")));
	}

	@Override
	public List<NamedCount> scanResults(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.query("""
				SELECT CASE
				           WHEN e.event_name = 'receipt_scan_succeeded' THEN 'SUCCESS'
				           ELSE COALESCE(e.properties->>'error_code', 'UNKNOWN')
				       END AS name,
				       COUNT(*) AS count
				FROM events e
				WHERE e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed')
				  AND %s
				GROUP BY 1
				ORDER BY COUNT(*) DESC, 1
				""".formatted(PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new NamedCount(rs.getString("name"), rs.getLong("count")));
	}

	@Override
	public List<Long> countByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName) {
		return ratiosByWindow(windows, excludeSeed, List.of(eventName), eventName).stream()
				.map(CountRatio::numerator)
				.toList();
	}

	@Override
	public List<Long> distinctUsersByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName) {
		if (windows.isEmpty()) {
			return List.of();
		}
		Windows sqlWindows = windows(windows, excludeSeed);
		sqlWindows.params().addValue("eventName", eventName);
		return longs(sqlWindows, """
				SELECT w.ord, COUNT(DISTINCT e.user_id) AS value
				FROM (VALUES %s) AS w(from_at, to_at, ord)
				LEFT JOIN events e
				  ON e.occurred_at >= w.from_at
				 AND e.occurred_at < w.to_at
				 AND e.event_name = :eventName
				 AND e.user_id IS NOT NULL
				 AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)
				GROUP BY w.ord
				ORDER BY w.ord
				""".formatted(sqlWindows.values()));
	}

	@Override
	public List<BigDecimal> discardedAmountByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return sumByWindow(windows, excludeSeed, "ingredient_discarded", "cost_amount",
				"AND CAST(e.properties->>'has_price' AS boolean) IS TRUE");
	}

	@Override
	public List<BigDecimal> movedCountByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return sumByWindow(windows, excludeSeed, "cart_moved_to_fridge", "moved_count", "");
	}

	@Override
	public Map<String, Long> generationsByPurpose(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		Map<String, Long> counts = new LinkedHashMap<>();
		jdbc.query("""
				SELECT COALESCE(e.properties->>'meal_purpose', '') AS purpose, COUNT(*) AS n
				FROM events e
				WHERE e.event_name = 'meal_plan_generated'
				  AND %s
				GROUP BY 1
				""".formatted(PERIOD), period(from, to, excludeSeed), rs -> {
			counts.put(rs.getString("purpose"), rs.getLong("n"));
		});
		return counts;
	}

	@Override
	public Map<String, Long> countsByEvent(LocalDateTime from, LocalDateTime to, boolean excludeSeed,
			List<String> eventNames) {
		Map<String, Long> counts = new LinkedHashMap<>();
		jdbc.query("""
				SELECT e.event_name, COUNT(*) AS n
				FROM events e
				WHERE e.event_name IN (:names)
				  AND %s
				GROUP BY e.event_name
				""".formatted(PERIOD), period(from, to, excludeSeed).addValue("names", eventNames), rs -> {
			counts.put(rs.getString("event_name"), rs.getLong("n"));
		});
		return counts;
	}

	@Override
	public List<SharedTop> topViewed(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit) {
		return jdbc.query("""
				WITH saves AS (
				    SELECT e.properties->>'shared_recipe_id' AS shared_recipe_id, COUNT(*) AS saves
				    FROM events e
				    WHERE e.event_name = 'recipe_saved'
				      AND e.properties->>'save_source' = 'shared'
				      AND e.properties->>'shared_recipe_id' IS NOT NULL
				      AND %s
				    GROUP BY 1
				),
				views AS (
				    SELECT e.properties->>'shared_recipe_id' AS shared_recipe_id, COUNT(*) AS views
				    FROM events e
				    WHERE e.event_name = 'shared_recipe_viewed'
				      AND e.properties->>'shared_recipe_id' IS NOT NULL
				      AND %s
				    GROUP BY 1
				),
				reports AS (
				    SELECT e.properties->>'shared_recipe_id' AS shared_recipe_id, COUNT(*) AS reports
				    FROM events e
				    WHERE e.event_name = 'shared_recipe_reported'
				      AND e.properties->>'shared_recipe_id' IS NOT NULL
				      AND %s
				    GROUP BY 1
				)
				SELECT s.shared_recipe_id, s.saves, COALESCE(v.views, 0) AS views,
				       COALESCE(r.reports, 0) AS reports
				FROM saves s
				LEFT JOIN views v ON v.shared_recipe_id = s.shared_recipe_id
				LEFT JOIN reports r ON r.shared_recipe_id = s.shared_recipe_id
				ORDER BY s.saves DESC, s.shared_recipe_id
				LIMIT :limit
				""".formatted(PERIOD, PERIOD, PERIOD), period(from, to, excludeSeed).addValue("limit", limit),
				(rs, row) -> new SharedTop(rs.getString("shared_recipe_id"), rs.getLong("saves"),
						rs.getLong("views"), rs.getLong("reports")));
	}

	@Override
	public List<CohortRow> cohorts(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf) {
		return jdbc.query("""
				WITH signups AS (
				    SELECT e.user_id, MIN(CAST(e.occurred_at AS date)) AS signup_day
				    FROM events e
				    WHERE e.event_name = 'signup_completed'
				      AND e.user_id IS NOT NULL
				      AND %s
				    GROUP BY e.user_id
				),
				opens AS (
				    SELECT DISTINCT e.user_id, CAST(e.occurred_at AS date) AS open_day
				    FROM events e
				    WHERE e.event_name = 'app_opened'
				      AND e.user_id IS NOT NULL
				      AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)
				)
				SELECT CAST(date_trunc('week', CAST(s.signup_day AS timestamp)) AS date) AS week_start,
				       COUNT(*) AS users,
				       COUNT(*) FILTER (WHERE s.signup_day + 1 < CAST(:asOf AS date)) AS d1_eligible,
				       COUNT(*) FILTER (WHERE s.signup_day + 1 < CAST(:asOf AS date) AND EXISTS (
				           SELECT 1 FROM opens o
				           WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 1
				       )) AS d1,
				       COUNT(*) FILTER (WHERE s.signup_day + 7 < CAST(:asOf AS date)) AS d7_eligible,
				       COUNT(*) FILTER (WHERE s.signup_day + 7 < CAST(:asOf AS date) AND EXISTS (
				           SELECT 1 FROM opens o
				           WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 7
				       )) AS d7,
				       COUNT(*) FILTER (WHERE s.signup_day + 14 < CAST(:asOf AS date)) AS d14_eligible,
				       COUNT(*) FILTER (WHERE s.signup_day + 14 < CAST(:asOf AS date) AND EXISTS (
				           SELECT 1 FROM opens o
				           WHERE o.user_id = s.user_id AND o.open_day = s.signup_day + 14
				       )) AS d14
				FROM signups s
				GROUP BY 1
				ORDER BY 1
				""".formatted(PERIOD), period(from, to, excludeSeed).addValue("asOf", asOf), (rs, row) -> new CohortRow(
				rs.getObject("week_start", LocalDate.class), rs.getLong("users"), rs.getLong("d1_eligible"),
				rs.getLong("d1"), rs.getLong("d7_eligible"), rs.getLong("d7"), rs.getLong("d14_eligible"),
				rs.getLong("d14")));
	}

	@Override
	public List<KindStats> callsByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return jdbc.query("""
				SELECT kind,
				       COUNT(*) FILTER (WHERE success) AS success,
				       COUNT(*) FILTER (WHERE NOT success) AS failure,
				       0 AS no_ingredients,
				       COUNT(DISTINCT user_id) AS calling_users
				FROM (
				    SELECT e.user_id,
				           e.event_name IN (
				               'receipt_scan_succeeded', 'recipe_generated', 'meal_plan_generated', 'meal_slot_replaced'
				           ) AS success,
				           CASE
				               WHEN e.event_name IN ('receipt_scan_succeeded', 'receipt_scan_failed') THEN 'ocr'
				               WHEN e.event_name IN ('meal_plan_generated', 'meal_plan_generate_failed') THEN 'meal_plan'
				               WHEN e.event_name IN ('meal_slot_replaced', 'meal_slot_replace_failed') THEN 'slot_replace'
				               WHEN e.event_name IN ('recipe_generated', 'recipe_generate_failed')
				                    AND CAST(e.properties->>'is_regenerated' AS boolean) IS TRUE THEN 'regeneration'
				               ELSE 'recipe'
				           END AS kind
				    FROM events e
				    WHERE e.event_name IN (
				              'receipt_scan_succeeded', 'receipt_scan_failed',
				              'recipe_generated', 'recipe_generate_failed',
				              'meal_plan_generated', 'meal_plan_generate_failed',
				              'meal_slot_replaced', 'meal_slot_replace_failed')
				      AND %s
				) rows
				GROUP BY kind
				ORDER BY kind
				""".formatted(PERIOD), period(from, to, excludeSeed), (rs, row) -> kind(rs));
	}

	@Override
	public CountRatio errorExposure(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return ratio("""
				SELECT
				    (SELECT COUNT(*) FROM events e WHERE e.event_name = 'error_shown' AND %s) AS numerator,
				    (SELECT COUNT(*) FROM events e WHERE e.event_name = 'screen_viewed' AND %s) AS denominator
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed));
	}

	@Override
	public List<ErrorExposureRow> errorsByScreen(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit) {
		return jdbc.query("""
				WITH views AS (
				    SELECT e.properties->>'screen_name' AS screen_name, COUNT(*) AS n
				    FROM events e
				    WHERE e.event_name = 'screen_viewed'
				      AND %s
				    GROUP BY 1
				),
				errors AS (
				    SELECT e.properties->>'error_code' AS error_code,
				           e.properties->>'screen_name' AS screen_name,
				           COUNT(*) AS error_count
				    FROM events e
				    WHERE e.event_name = 'error_shown'
				      AND %s
				    GROUP BY 1, 2
				)
				SELECT er.error_code, er.screen_name, er.error_count, COALESCE(v.n, 0) AS screen_viewed
				FROM errors er
				LEFT JOIN views v ON v.screen_name IS NOT DISTINCT FROM er.screen_name
				ORDER BY er.error_count DESC, er.error_code, er.screen_name
				LIMIT :limit
				""".formatted(PERIOD, PERIOD), period(from, to, excludeSeed).addValue("limit", limit),
				(rs, row) -> new ErrorExposureRow(rs.getString("error_code"), rs.getString("screen_name"),
						rs.getLong("error_count"), rs.getLong("screen_viewed")));
	}

	@Override
	public FrequentError mostFrequent(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		NamedCount error = topErrorProperty(from, to, excludeSeed, "error_code");
		NamedCount screen = topErrorProperty(from, to, excludeSeed, "screen_name");
		return new FrequentError(error == null ? null : error.name(), error == null ? 0 : error.count(),
				screen == null ? null : screen.name(), screen == null ? 0 : screen.count());
	}

	@Override
	public List<CountRatio> ocrFailByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return ratiosByWindow(windows, excludeSeed,
				List.of("receipt_scan_succeeded", "receipt_scan_failed"), "receipt_scan_failed");
	}

	private NamedCount topErrorProperty(LocalDateTime from, LocalDateTime to, boolean excludeSeed, String property) {
		List<NamedCount> rows = jdbc.query("""
				SELECT e.properties->>'%s' AS name, COUNT(*) AS count
				FROM events e
				WHERE e.event_name = 'error_shown'
				  AND %s
				GROUP BY 1
				ORDER BY COUNT(*) DESC, 1
				LIMIT 1
				""".formatted(property, PERIOD), period(from, to, excludeSeed),
				(rs, row) -> new NamedCount(rs.getString("name"), rs.getLong("count")));
		return rows.isEmpty() ? null : rows.get(0);
	}

	private List<CountRatio> ratiosByWindow(List<TimeWindow> windows, boolean excludeSeed, List<String> events,
			String numeratorEvent) {
		if (windows.isEmpty()) {
			return List.of();
		}
		Windows sqlWindows = windows(windows, excludeSeed);
		sqlWindows.params().addValue("events", events).addValue("numerator", numeratorEvent);
		String sql = """
				SELECT w.ord,
				       COUNT(e.id) FILTER (WHERE e.event_name = :numerator) AS numerator,
				       COUNT(e.id) AS denominator
				FROM (VALUES %s) AS w(from_at, to_at, ord)
				LEFT JOIN events e
				  ON e.occurred_at >= w.from_at
				 AND e.occurred_at < w.to_at
				 AND e.event_name IN (:events)
				 AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)
				GROUP BY w.ord
				ORDER BY w.ord
				""".formatted(sqlWindows.values());
		return jdbc.query(sql, sqlWindows.params(), rs -> {
			CountRatio[] rows = new CountRatio[windows.size()];
			while (rs.next()) {
				rows[rs.getInt("ord")] = new CountRatio(rs.getLong("numerator"), rs.getLong("denominator"));
			}
			List<CountRatio> result = new ArrayList<>(windows.size());
			for (CountRatio row : rows) {
				result.add(row == null ? new CountRatio(0, 0) : row);
			}
			return result;
		});
	}

	private List<BigDecimal> sumByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName,
			String property, String extraOn) {
		if (windows.isEmpty()) {
			return List.of();
		}
		Windows sqlWindows = windows(windows, excludeSeed);
		sqlWindows.params().addValue("eventName", eventName);
		String sql = """
				SELECT w.ord,
				       COALESCE(SUM(CAST(e.properties->>'%s' AS numeric)), 0) AS amount
				FROM (VALUES %s) AS w(from_at, to_at, ord)
				LEFT JOIN events e
				  ON e.occurred_at >= w.from_at
				 AND e.occurred_at < w.to_at
				 AND e.event_name = :eventName
				 AND (CAST(:excludeSeed AS boolean) = false OR e.is_seed = false)
				 %s
				GROUP BY w.ord
				ORDER BY w.ord
				""".formatted(property, sqlWindows.values(), extraOn);
		return jdbc.query(sql, sqlWindows.params(), rs -> {
			BigDecimal[] rows = new BigDecimal[windows.size()];
			while (rs.next()) {
				rows[rs.getInt("ord")] = rs.getBigDecimal("amount");
			}
			List<BigDecimal> result = new ArrayList<>(windows.size());
			for (BigDecimal row : rows) {
				result.add(row == null ? BigDecimal.ZERO : row);
			}
			return result;
		});
	}

	private List<Long> longs(Windows sqlWindows, String sql) {
		int size = sqlWindows.size();
		return jdbc.query(sql, sqlWindows.params(), rs -> {
			long[] rows = new long[size];
			while (rs.next()) {
				rows[rs.getInt("ord")] = rs.getLong("value");
			}
			List<Long> result = new ArrayList<>(size);
			for (long row : rows) {
				result.add(row);
			}
			return result;
		});
	}

	private CountRatio ratio(String sql, MapSqlParameterSource params) {
		CountRatio row = jdbc.queryForObject(sql, params,
				(rs, number) -> new CountRatio(rs.getLong("numerator"), rs.getLong("denominator")));
		return row == null ? new CountRatio(0, 0) : row;
	}

	private AmountRatio amount(String sql, MapSqlParameterSource params) {
		AmountRatio row = jdbc.queryForObject(sql, params,
				(rs, number) -> new AmountRatio(rs.getBigDecimal("numerator"), rs.getBigDecimal("denominator")));
		return row == null ? new AmountRatio(BigDecimal.ZERO, BigDecimal.ZERO) : row;
	}

	private KindStats kind(ResultSet rs) throws SQLException {
		return new KindStats(rs.getString("kind"), rs.getLong("success"), rs.getLong("failure"),
				rs.getLong("no_ingredients"), rs.getLong("calling_users"));
	}

	/** 숫자가 아닌 값은 0이다. true나 문자열이 저장돼도 조회가 실패하지 않는다. */
	private static String numericProperty(String key) {
		return "CASE WHEN jsonb_typeof(e.properties->'" + key + "') = 'number' THEN CAST(e.properties->>'" + key
				+ "' AS numeric) ELSE 0 END";
	}

	private MapSqlParameterSource period(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return new MapSqlParameterSource()
				.addValue("from", from)
				.addValue("to", to)
				.addValue("excludeSeed", excludeSeed);
	}

	private Windows windows(List<TimeWindow> ranges, boolean excludeSeed) {
		MapSqlParameterSource params = new MapSqlParameterSource("excludeSeed", excludeSeed);
		StringBuilder values = new StringBuilder();
		for (int i = 0; i < ranges.size(); i++) {
			if (i > 0) {
				values.append(", ");
			}
			values.append("(CAST(:from").append(i).append(" AS timestamp), CAST(:to").append(i)
					.append(" AS timestamp), ").append(i).append(')');
			params.addValue("from" + i, ranges.get(i).from());
			params.addValue("to" + i, ranges.get(i).to());
		}
		return new Windows(values.toString(), params, ranges.size());
	}

	private record Windows(String values, MapSqlParameterSource params, int size) {
	}
}
