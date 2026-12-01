package com.remake.admin.application.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.admin.application.port.in.GetAdminDashboardUseCase;
import com.remake.admin.application.port.in.GetAdminFunnelsUseCase;
import com.remake.admin.application.port.in.GetAdminMetricsUseCase;
import com.remake.admin.application.port.in.SearchAdminEventsUseCase;
import com.remake.event.application.port.in.LoadEventMetricsUseCase;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.AmountRatio;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.CallStats;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.CategoryUsage;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.CohortRow;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.CountRatio;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.ErrorExposureRow;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.FrequentError;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.KindStats;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.Latency;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.NamedCount;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.RetentionStats;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.SharedCounts;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.SharedTop;
import com.remake.event.application.port.in.LoadEventMetricsUseCase.TimeWindow;
import com.remake.event.application.port.in.SearchEventsUseCase;
import com.remake.share.application.port.in.CountPendingSharedRecipeReportsUseCase;
import com.remake.admin.domain.AdminPeriod;
import com.remake.admin.domain.AdminTimeRange;
import com.remake.admin.domain.MetricValue;
import com.remake.admin.domain.MetricsTab;
import com.remake.event.domain.EventSource;
import com.remake.global.common.PageResponse;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 운영 모니터링 API 61–64.
 * 카드 공식은 core_metrics SQL을 따른다. 일별 시계열은 오늘을 포함한 최근 7일이고,
 * 북극성·WAU 주차는 이번 주 월요일을 끝으로 한 8주다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class AdminMonitoringService implements GetAdminDashboardUseCase, GetAdminFunnelsUseCase, GetAdminMetricsUseCase,
		SearchAdminEventsUseCase {

	private static final int WEEKS = 8;
	private static final int DAYS = 7;
	private static final int MAX_PAGE_SIZE = 100;
	private static final int ERROR_ROW_LIMIT = 20;
	private static final int TOP_SHARED = 5;

	private static final BigDecimal T70 = new BigDecimal("0.7");
	private static final BigDecimal T60 = new BigDecimal("0.6");
	private static final BigDecimal T90 = new BigDecimal("0.9");
	private static final BigDecimal T20 = new BigDecimal("0.2");
	private static final BigDecimal T25 = new BigDecimal("0.25");
	private static final BigDecimal T30 = new BigDecimal("0.3");
	private static final BigDecimal T95 = new BigDecimal("0.95");
	private static final BigDecimal T50 = new BigDecimal("0.5");
	private static final BigDecimal T01 = new BigDecimal("0.01");

	private static final List<String> CORE = List.of("login_succeeded", "signup_completed", "onboarding_completed",
			"ingredient_added", "recipe_generated", "cook_completed");
	private static final List<String> RECEIPT = List.of("receipt_scan_started", "receipt_saved", "ingredient_added");
	private static final List<String> MEAL_PURPOSES = List.of("balanced", "diet", "high_protein", "simple", "saving");
	private static final List<String> AI_KINDS = List.of("recipe", "meal_plan", "slot_replace");
	private static final List<String> LATENCY_KINDS = List.of("recipe", "meal_plan", "slot_replace", "ocr");
	private static final List<String> COST_KINDS = List.of("recipe", "regeneration", "meal_plan", "slot_replace", "ocr");
	private static final List<String> SLOT_EVENTS = List.of("meal_slot_opened", "meal_slot_deleted", "meal_slot_replaced");

	private final LoadEventMetricsUseCase metrics;
	private final SearchEventsUseCase events;
	private final CountPendingSharedRecipeReportsUseCase pendingReports;
	private final Clock clock;

	@Override
	public Dashboard getDashboard(String period, boolean excludeSeed) {
		AdminTimeRange range = periodOf(period).range(clock);
		CountRatio current = metrics.northStar(range.from(), range.to(), excludeSeed);
		CountRatio before = metrics.northStar(range.previous().from(), range.previous().to(), excludeSeed);
		BigDecimal rate = MetricValue.rate(current.numerator(), current.denominator());
		BigDecimal previousRate = MetricValue.rate(before.numerator(), before.denominator());
		List<AdminTimeRange> weeks = weeks(WEEKS);
		List<CountRatio> weeklyRates = metrics.northStarByWindow(windows(weeks), excludeSeed);
		List<WeekRate> weekly = new ArrayList<>();
		for (int i = 0; i < weeks.size(); i++) {
			CountRatio ratio = weeklyRates.get(i);
			weekly.add(new WeekRate(weeks.get(i).startDate(), MetricValue.rate(ratio.numerator(), ratio.denominator())));
		}
		var discarded = metrics.discarded(range.from(), range.to(), excludeSeed);
		return new Dashboard(
				new NorthStar(rate, MetricValue.diff(rate, previousRate), weekly),
				pendingReports.countPendingPosts(),
				new DiscardedAmount(MetricValue.money(discarded.amount()), discarded.noPriceCount()),
				kpis(range, excludeSeed),
				anomalies(excludeSeed));
	}

	@Override
	public Funnels getFunnels(String period, boolean excludeSeed) {
		AdminTimeRange range = periodOf(period).range(clock);
		List<String> names = new ArrayList<>(CORE);
		names.addAll(RECEIPT);
		Map<String, Long> counts = metrics.distinctUsers(range.from(), range.to(), excludeSeed, names);
		return new Funnels(steps(CORE, counts), steps(RECEIPT, counts));
	}

	@Override
	public Metrics getMetrics(String tab, String period, boolean excludeSeed) {
		MetricsTab metricsTab = tabOf(tab);
		AdminTimeRange range = periodOf(period).range(clock);
		List<AdminTimeRange> days = days(DAYS);
		return switch (metricsTab) {
			case REGISTRATION -> registration(range, days, excludeSeed);
			case CONSUMPTION -> consumption(range, days, excludeSeed);
			case AI -> ai(range, days, excludeSeed);
			case MEAL_PLAN_CART -> mealPlanCart(range, days, excludeSeed);
			case SHARED -> shared(range, days, excludeSeed);
			case RETENTION -> retention(range, days, excludeSeed);
			case COST -> cost(range, days, excludeSeed);
			case ERROR -> error(range, days, excludeSeed);
		};
	}

	@Override
	public PageResponse<EventItem> search(String name, Long userId, String source, boolean excludeSeed, int page,
			int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE || (userId != null && userId <= 0)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String eventName = blankToNull(name);
		var result = events.search(eventName, userId, sourceOf(source), excludeSeed, page, size);
		List<EventItem> content = result.getContent().stream()
				.map(row -> new EventItem(row.id(), row.occurredAt(), row.eventName(), row.userId(), row.screen(),
						row.source(), row.sessionId(), row.platform(), row.appVersion(), row.seed(), row.properties()))
				.toList();
		return new PageResponse<>(content, page, size, result.getTotalElements(), result.hasNext());
	}

	private List<Kpi> kpis(AdminTimeRange range, boolean excludeSeed) {
		LocalDateTime from = range.from();
		LocalDateTime to = range.to();
		// 최근 7일에는 확인할 D7이 아직 안 지나 카드가 항상 빈다. 대시보드 카드만 최근 30일을 본다.
		AdminTimeRange retentionWindow = AdminPeriod.LAST_30_DAYS.range(clock);
		RetentionStats retention = metrics.retention(retentionWindow.from(), retentionWindow.to(), excludeSeed,
				retentionWindow.to().toLocalDate());
		return List.of(
				kpi("M01", "온보딩 완료율", rate(metrics.onboarding(from, to, excludeSeed)), T70, false),
				kpi("M02", "가입 24시간 내 첫 재료", rate(metrics.firstIngredient(from, to, excludeSeed)), T60, false),
				kpi("M03", "영수증 OCR 성공률", rate(metrics.ocrSuccess(from, to, excludeSeed)), T90, false),
				kpi("M04", "OCR 항목 수정률", amountRate(metrics.ocrEdit(from, to, excludeSeed)), T20, true),
				kpi("M06", "소비기한 알림 확인율", rate(metrics.notificationView(from, to, excludeSeed)), T25, false),
				kpi("M08", "레시피 요리 전환율", rate(metrics.cookRate(from, to, excludeSeed)), T30, false),
				kpi("M09", "AI 생성 성공률", rate(metrics.aiSuccess(from, to, excludeSeed)), T95, false),
				kpi("M15", "D7 리텐션 · 최근 30일", MetricValue.rate(retention.d7Retained(), retention.d7Eligible()), T25,
						false));
	}

	private List<Anomaly> anomalies(boolean excludeSeed) {
		List<AdminTimeRange> hours = hours();
		List<Anomaly> anomalies = new ArrayList<>();
		addRateAnomaly(anomalies, "ocrFailRate", "최근 1시간 OCR 실패율이 직전 7일 같은 시간대 평균의 2배 이상입니다.",
				metrics.ocrFailByWindow(windows(hours), excludeSeed));
		addCountAnomaly(anomalies, "reportCount", "최근 1시간 신고 수가 직전 7일 같은 시간대 평균의 2배 이상입니다.",
				metrics.countByWindow(windows(hours), excludeSeed, "shared_recipe_reported"), 3);
		return anomalies;
	}

	private void addRateAnomaly(List<Anomaly> anomalies, String metric, String message, List<CountRatio> buckets) {
		BigDecimal recent = MetricValue.rate(buckets.get(0).numerator(), buckets.get(0).denominator());
		BigDecimal sum = BigDecimal.ZERO;
		int counted = 0;
		for (int i = 1; i < buckets.size(); i++) {
			BigDecimal rate = MetricValue.rate(buckets.get(i).numerator(), buckets.get(i).denominator());
			if (rate != null) {
				sum = sum.add(rate);
				counted++;
			}
		}
		BigDecimal usual = MetricValue.average(sum, counted);
		if (recent != null && usual != null && recent.signum() > 0
				&& recent.compareTo(usual.multiply(MetricValue.TWO)) >= 0) {
			anomalies.add(new Anomaly(metric, recent, MetricValue.scale(usual), message));
		}
	}

	private void addCountAnomaly(List<Anomaly> anomalies, String metric, String message, List<Long> counts,
			long minimum) {
		long recent = counts.get(0);
		BigDecimal sum = BigDecimal.ZERO;
		for (int i = 1; i < counts.size(); i++) {
			sum = sum.add(BigDecimal.valueOf(counts.get(i)));
		}
		BigDecimal usual = MetricValue.average(sum, counts.size() - 1);
		if (recent >= minimum && usual != null
				&& BigDecimal.valueOf(recent).compareTo(usual.multiply(MetricValue.TWO)) >= 0) {
			anomalies.add(new Anomaly(metric, BigDecimal.valueOf(recent), MetricValue.scale(usual), message));
		}
	}

	private Metrics registration(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		List<NamedCount> scans = metrics.scanResults(range.from(), range.to(), excludeSeed);
		long total = scans.stream().mapToLong(NamedCount::count).sum();
		List<Map<String, Object>> rows = new ArrayList<>();
		for (NamedCount scan : scans) {
			rows.add(row("errorCode", scan.name(), "count", scan.count(), "ratio",
					MetricValue.rate(scan.count(), total)));
		}
		return new Metrics(List.of(
				card("M03", "영수증 OCR 성공률", rate(metrics.ocrSuccess(range.from(), range.to(), excludeSeed)), T90, false),
				card("M04", "OCR 항목 수정률", amountRate(metrics.ocrEdit(range.from(), range.to(), excludeSeed)), T20, true),
				card("M05", "영수증 등록 시간 비율", amountRate(metrics.receiptTime(range.from(), range.to(), excludeSeed)), T50, true)),
				List.of(new Table("scanResults", rows)),
				dailyCounts(days, metrics.countByWindow(windows(days), excludeSeed, "receipt_saved")));
	}

	private Metrics consumption(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		List<Map<String, Object>> rows = new ArrayList<>();
		for (CategoryUsage usage : metrics.usageByCategory(range.from(), range.to(), excludeSeed)) {
			long denominator = usage.used() + usage.discarded() + usage.expired();
			rows.add(row("categoryCode", usage.categoryCode(), "used", usage.used(), "discarded", usage.discarded(),
					"expired", usage.expired(), "rate", MetricValue.rate(usage.used(), denominator)));
		}
		return new Metrics(List.of(
				card("M00", "소비기한 내 사용률", rate(metrics.northStar(range.from(), range.to(), excludeSeed)), null, false),
				card("M07", "임박 재료 사용률", rate(metrics.expiringUse(range.from(), range.to(), excludeSeed)), T70, false),
				card("M06", "소비기한 알림 확인율", rate(metrics.notificationView(range.from(), range.to(), excludeSeed)), T25, false)),
				List.of(new Table("byCategory", rows)),
				dailyAmounts(days, metrics.discardedAmountByWindow(windows(days), excludeSeed), true));
	}

	private Metrics ai(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		Map<String, KindStats> kinds = index(metrics.aiByKind(range.from(), range.to(), excludeSeed));
		Map<String, Latency> latency = new LinkedHashMap<>();
		for (Latency item : metrics.latency(range.from(), range.to(), excludeSeed)) {
			latency.put(item.kind(), item);
		}
		CallStats calls = metrics.calls(range.from(), range.to(), excludeSeed);
		List<Map<String, Object>> attemptRows = new ArrayList<>();
		for (String kind : AI_KINDS) {
			KindStats stat = kinds.get(kind);
			long success = stat == null ? 0 : stat.success();
			long failure = stat == null ? 0 : stat.failure();
			long shortage = stat == null ? 0 : stat.noIngredientFailures();
			attemptRows.add(row("kind", kind, "success", success, "failure", failure, "attempts", success + failure,
					"successRate", MetricValue.rate(success, success + failure), "noIngredientFailures", shortage));
		}
		List<Map<String, Object>> latencyRows = new ArrayList<>();
		for (String kind : LATENCY_KINDS) {
			Latency item = latency.get(kind);
			latencyRows.add(row("kind", kind, "samples", item == null ? 0 : item.samples(), "p50Ms",
					item == null ? null : MetricValue.scale(item.p50Ms()), "p95Ms",
					item == null ? null : MetricValue.scale(item.p95Ms())));
		}
		List<String> callEvents = List.of("receipt_scan_succeeded", "receipt_scan_failed", "recipe_generated",
				"recipe_generate_failed", "meal_plan_generated", "meal_plan_generate_failed", "meal_slot_replaced",
				"meal_slot_replace_failed");
		return new Metrics(List.of(
				card("M09", "레시피 생성 성공률", kindRate(kinds, "recipe"), T95, false),
				card("M09", "식단표 생성 성공률", kindRate(kinds, "meal_plan"), T95, false),
				card("M09", "식단 칸 교체 성공률", kindRate(kinds, "slot_replace"), T95, false),
				card("M16", "한도 초과 비율", MetricValue.rate(calls.quotaExceededUsers(), calls.callingUsers()), null, false)),
				List.of(new Table("byKind", attemptRows), new Table("latency", latencyRows)),
				dailyEventSum(days, excludeSeed, callEvents));
	}

	private Metrics mealPlanCart(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		Map<String, Long> purposes = metrics.generationsByPurpose(range.from(), range.to(), excludeSeed);
		List<Map<String, Object>> purposeRows = new ArrayList<>();
		for (String purpose : MEAL_PURPOSES) {
			purposeRows.add(row("mealPurpose", purpose, "generated", purposes.getOrDefault(purpose, 0L)));
		}
		Map<String, Long> actions = metrics.countsByEvent(range.from(), range.to(), excludeSeed, SLOT_EVENTS);
		List<Map<String, Object>> actionRows = new ArrayList<>();
		for (String eventName : SLOT_EVENTS) {
			actionRows.add(row("eventName", eventName, "count", actions.getOrDefault(eventName, 0L)));
		}
		Map<String, KindStats> kinds = index(metrics.aiByKind(range.from(), range.to(), excludeSeed));
		return new Metrics(List.of(
				card("M11", "식단 칸 열람률", rate(metrics.mealSlotOpen(range.from(), range.to(), excludeSeed)), T60, false),
				card("M12", "장바구니 냉장고 전환율", amountRate(metrics.cartConversion(range.from(), range.to(), excludeSeed)), null, false),
				card("M09", "식단표 생성 성공률", kindRate(kinds, "meal_plan"), T95, false)),
				List.of(new Table("byMealPurpose", purposeRows), new Table("slotActions", actionRows)),
				dailyAmounts(days, metrics.movedCountByWindow(windows(days), excludeSeed), false));
	}

	private Metrics shared(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		SharedCounts counts = metrics.sharedCounts(range.from(), range.to(), excludeSeed);
		AdminTimeRange week = weeks(1).get(0);
		List<Map<String, Object>> rows = new ArrayList<>();
		for (SharedTop top : metrics.topViewed(week.from(), week.to(), excludeSeed, TOP_SHARED)) {
			rows.add(row("sharedRecipeId", top.sharedRecipeId(), "saves", top.saves(), "views", top.views(), "reports",
					top.reports()));
		}
		return new Metrics(List.of(
				card("M13", "공유 글 작성 완료율", rate(metrics.sharedWrite(range.from(), range.to(), excludeSeed)), T50, false),
				card("M14", "공유 레시피 저장률", MetricValue.rate(counts.saves(), counts.viewed()), null, false),
				card("M14", "공유 레시피 신고율", MetricValue.rate(counts.reports(), counts.viewed()), T01, true)),
				List.of(new Table("topViewed", rows)),
				dailyCounts(days, metrics.countByWindow(windows(days), excludeSeed, "shared_recipe_published")));
	}

	private Metrics retention(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		LocalDate asOf = LocalDate.now(clock);
		RetentionStats stats = metrics.retention(range.from(), range.to(), excludeSeed, asOf);
		List<Map<String, Object>> cohortRows = new ArrayList<>();
		for (CohortRow cohort : metrics.cohorts(range.from(), range.to(), excludeSeed, asOf)) {
			cohortRows.add(row("weekStart", cohort.weekStart().toString(), "users", cohort.users(), "d1",
					MetricValue.rate(cohort.d1(), cohort.d1Eligible()), "d7",
					MetricValue.rate(cohort.d7(), cohort.d7Eligible()), "d14",
					MetricValue.rate(cohort.d14(), cohort.d14Eligible())));
		}
		List<AdminTimeRange> weeks = weeks(WEEKS);
		List<Long> wau = metrics.distinctUsersByWindow(windows(weeks), excludeSeed, "app_opened");
		List<Map<String, Object>> wauRows = new ArrayList<>();
		for (int i = 0; i < weeks.size(); i++) {
			wauRows.add(row("weekStart", weeks.get(i).startDate().toString(), "wau", wau.get(i)));
		}
		return new Metrics(List.of(
				card("M15", "D1 리텐션", MetricValue.rate(stats.d1Retained(), stats.d1Eligible()), null, false),
				card("M15", "D7 리텐션", MetricValue.rate(stats.d7Retained(), stats.d7Eligible()), T25, false),
				card("M15", "주간 활성 사용자", BigDecimal.valueOf(stats.wau()), null, false)),
				List.of(new Table("cohorts", cohortRows), new Table("weeklyWau", wauRows)),
				dailyCounts(days, metrics.distinctUsersByWindow(windows(days), excludeSeed, "app_opened")));
	}

	private Metrics cost(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		CallStats calls = metrics.calls(range.from(), range.to(), excludeSeed);
		Map<String, KindStats> kinds = index(metrics.callsByKind(range.from(), range.to(), excludeSeed));
		List<Map<String, Object>> rows = new ArrayList<>();
		for (String kind : COST_KINDS) {
			KindStats stat = kinds.get(kind);
			rows.add(row("kind", kind, "success", stat == null ? 0 : stat.success(), "failure",
					stat == null ? 0 : stat.failure(), "callingUsers", stat == null ? 0 : stat.callingUsers()));
		}
		List<String> callEvents = List.of("receipt_scan_succeeded", "receipt_scan_failed", "recipe_generated",
				"recipe_generate_failed", "meal_plan_generated", "meal_plan_generate_failed", "meal_slot_replaced",
				"meal_slot_replace_failed");
		return new Metrics(List.of(
				card("M16", "AI·OCR 호출 수", BigDecimal.valueOf(calls.successCalls() + calls.failureCalls()), null, false),
				card("M16", "한도 초과 비율", MetricValue.rate(calls.quotaExceededUsers(), calls.callingUsers()), null, false),
				card("M16", "주간 보상 지급 수", BigDecimal.valueOf(calls.rewardEvents()), null, false)),
				List.of(new Table("byKind", rows)),
				dailyEventSum(days, excludeSeed, callEvents));
	}

	private Metrics error(AdminTimeRange range, List<AdminTimeRange> days, boolean excludeSeed) {
		List<Map<String, Object>> rows = new ArrayList<>();
		for (ErrorExposureRow item : metrics.errorsByScreen(range.from(), range.to(), excludeSeed, ERROR_ROW_LIMIT)) {
			rows.add(row("errorCode", item.errorCode(), "screenName", item.screenName(), "errorCount", item.errorCount(),
					"screenViewed", item.screenViewed(), "exposureRate",
					MetricValue.rate(item.errorCount(), item.screenViewed())));
		}
		FrequentError frequent = metrics.mostFrequent(range.from(), range.to(), excludeSeed);
		List<Map<String, Object>> frequentRows = new ArrayList<>();
		if (frequent.errorCode() != null || frequent.screenName() != null) {
			frequentRows.add(row("errorCode", frequent.errorCode(), "errorCount", frequent.errorCount(), "screenName",
					frequent.screenName(), "screenCount", frequent.screenCount()));
		}
		return new Metrics(List.of(
				card("M20", "오류 노출률", rate(metrics.errorExposure(range.from(), range.to(), excludeSeed)), null, true)),
				List.of(new Table("mostFrequent", frequentRows), new Table("byErrorAndScreen", rows)),
				dailyCounts(days, metrics.countByWindow(windows(days), excludeSeed, "error_shown")));
	}

	private List<DailyPoint> dailyEventSum(List<AdminTimeRange> days, boolean excludeSeed, List<String> eventNames) {
		long[] totals = new long[days.size()];
		for (String eventName : eventNames) {
			List<Long> counts = metrics.countByWindow(windows(days), excludeSeed, eventName);
			for (int i = 0; i < counts.size(); i++) {
				totals[i] += counts.get(i);
			}
		}
		List<Long> values = new ArrayList<>();
		for (long total : totals) {
			values.add(total);
		}
		return dailyCounts(days, values);
	}

	private List<Step> steps(List<String> names, Map<String, Long> counts) {
		List<Step> steps = new ArrayList<>();
		Long previous = null;
		for (int i = 0; i < names.size(); i++) {
			long users = counts.getOrDefault(names.get(i), 0L);
			BigDecimal rateFromPrev = previous == null ? null : MetricValue.rate(users, previous);
			boolean dropHigh = rateFromPrev != null && rateFromPrev.compareTo(MetricValue.DROP_HIGH) < 0;
			steps.add(new Step(i + 1, names.get(i), users, rateFromPrev, dropHigh));
			previous = users;
		}
		return steps;
	}

	private List<DailyPoint> dailyCounts(List<AdminTimeRange> days, List<Long> values) {
		List<DailyPoint> points = new ArrayList<>();
		for (int i = 0; i < days.size(); i++) {
			points.add(new DailyPoint(days.get(i).startDate(), BigDecimal.valueOf(values.get(i))));
		}
		return points;
	}

	private List<DailyPoint> dailyAmounts(List<AdminTimeRange> days, List<BigDecimal> values, boolean money) {
		List<DailyPoint> points = new ArrayList<>();
		for (int i = 0; i < days.size(); i++) {
			BigDecimal value = money ? MetricValue.money(values.get(i)) : MetricValue.scale(values.get(i));
			points.add(new DailyPoint(days.get(i).startDate(), value == null ? BigDecimal.ZERO : value));
		}
		return points;
	}

	private Map<String, KindStats> index(List<KindStats> stats) {
		Map<String, KindStats> map = new LinkedHashMap<>();
		for (KindStats stat : stats) {
			map.put(stat.kind(), stat);
		}
		return map;
	}

	private BigDecimal kindRate(Map<String, KindStats> kinds, String kind) {
		KindStats stat = kinds.get(kind);
		if (stat == null) {
			return null;
		}
		return MetricValue.rate(stat.success(), stat.success() + stat.failure());
	}

	private BigDecimal rate(CountRatio ratio) {
		return MetricValue.rate(ratio.numerator(), ratio.denominator());
	}

	private BigDecimal amountRate(AmountRatio ratio) {
		return MetricValue.rate(ratio.numerator(), ratio.denominator());
	}

	private Kpi kpi(String id, String name, BigDecimal value, BigDecimal target, boolean lowerIsBetter) {
		return new Kpi(id, name, value, target, MetricValue.achieved(value, target, lowerIsBetter));
	}

	private Card card(String id, String name, BigDecimal value, BigDecimal target, boolean lowerIsBetter) {
		return new Card(id, name, value, target, MetricValue.achieved(value, target, lowerIsBetter));
	}

	private Map<String, Object> row(Object... pairs) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) {
			map.put((String) pairs[i], pairs[i + 1]);
		}
		return map;
	}

	private static List<TimeWindow> windows(List<AdminTimeRange> ranges) {
		return ranges.stream().map(range -> new TimeWindow(range.from(), range.to())).toList();
	}

	private List<AdminTimeRange> weeks(int count) {
		LocalDate monday = LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		LocalDate first = monday.minusWeeks(count - 1L);
		List<AdminTimeRange> ranges = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			LocalDate start = first.plusWeeks(i);
			ranges.add(new AdminTimeRange(start.atStartOfDay(), start.plusWeeks(1).atStartOfDay()));
		}
		return ranges;
	}

	private List<AdminTimeRange> days(int count) {
		LocalDate today = LocalDate.now(clock);
		LocalDate start = today.minusDays(count - 1L);
		List<AdminTimeRange> ranges = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			LocalDate day = start.plusDays(i);
			ranges.add(new AdminTimeRange(day.atStartOfDay(), day.plusDays(1).atStartOfDay()));
		}
		return ranges;
	}

	private List<AdminTimeRange> hours() {
		LocalDateTime hourEnd = LocalDateTime.now(clock).truncatedTo(ChronoUnit.HOURS);
		LocalDateTime hourStart = hourEnd.minusHours(1);
		List<AdminTimeRange> ranges = new ArrayList<>();
		for (int daysAgo = 0; daysAgo <= 7; daysAgo++) {
			ranges.add(new AdminTimeRange(hourStart.minusDays(daysAgo), hourEnd.minusDays(daysAgo)));
		}
		return ranges;
	}

	private AdminPeriod periodOf(String raw) {
		if (raw == null || raw.isBlank()) {
			return AdminPeriod.LAST_7_DAYS;
		}
		try {
			return AdminPeriod.valueOf(raw.trim());
		} catch (IllegalArgumentException ex) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}

	private MetricsTab tabOf(String raw) {
		try {
			return MetricsTab.fromWire(raw);
		} catch (IllegalArgumentException ex) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}

	private String sourceOf(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		try {
			return EventSource.valueOf(raw.trim()).name();
		} catch (IllegalArgumentException ex) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}

	private String blankToNull(String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		return raw.trim();
	}
}
