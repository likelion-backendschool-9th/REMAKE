package com.remake.event.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * events 집계. 공식은 backend/sql/metrics/core_metrics_m00_m20.sql 과 같다.
 * 구간은 [from, to). excludeSeed가 true면 is_seed = false만 센다.
 * D1·D7·D14 분모는 확인할 날이 asOf보다 이전인 가입만 포함한다.
 */
public interface LoadEventMetricsUseCase {

	/** 집계 구간. [from, to) 이고 시각은 한국 로컬 타임스탬프다. */
	record TimeWindow(LocalDateTime from, LocalDateTime to) {
	}

	CountRatio northStar(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	List<CountRatio> northStarByWindow(List<TimeWindow> windows, boolean excludeSeed);

	DiscardedCost discarded(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio onboarding(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio firstIngredient(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio ocrSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	AmountRatio ocrEdit(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	/** 영수증 1건당 중앙값 / 수기 등록 중앙값. 수기 중앙값이 없으면 null. */
	AmountRatio receiptTime(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio notificationView(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio expiringUse(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio cookRate(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio aiSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	/** recipe, meal_plan, slot_replace. 없는 종류는 빠질 수 있다. */
	List<KindStats> aiByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	List<Latency> latency(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio mealSlotOpen(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	AmountRatio cartConversion(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio sharedWrite(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	SharedCounts sharedCounts(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	RetentionStats retention(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf);

	CallStats calls(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	Map<String, Long> distinctUsers(LocalDateTime from, LocalDateTime to, boolean excludeSeed, List<String> eventNames);

	List<CategoryUsage> usageByCategory(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	List<NamedCount> scanResults(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	List<Long> countByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName);

	List<Long> distinctUsersByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName);

	List<BigDecimal> discardedAmountByWindow(List<TimeWindow> windows, boolean excludeSeed);

	List<BigDecimal> movedCountByWindow(List<TimeWindow> windows, boolean excludeSeed);

	Map<String, Long> generationsByPurpose(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	Map<String, Long> countsByEvent(LocalDateTime from, LocalDateTime to, boolean excludeSeed, List<String> eventNames);

	List<SharedTop> topViewed(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit);

	List<CohortRow> cohorts(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf);

	/** recipe, regeneration, meal_plan, slot_replace, ocr. 없는 종류는 빠질 수 있다. */
	List<KindStats> callsByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	CountRatio errorExposure(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	List<ErrorExposureRow> errorsByScreen(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit);

	FrequentError mostFrequent(LocalDateTime from, LocalDateTime to, boolean excludeSeed);

	/** numerator는 실패 건수, denominator는 성공+실패. */
	List<CountRatio> ocrFailByWindow(List<TimeWindow> windows, boolean excludeSeed);

	record CountRatio(long numerator, long denominator) {
	}

	record AmountRatio(BigDecimal numerator, BigDecimal denominator) {
	}

	record DiscardedCost(BigDecimal amount, long noPriceCount) {
	}

	record KindStats(String kind, long success, long failure, long noIngredientFailures, long callingUsers) {
	}

	record Latency(String kind, long samples, BigDecimal p50Ms, BigDecimal p95Ms) {
	}

	record SharedCounts(long viewed, long saves, long reports) {
	}

	/** d1Eligible·d7Eligible는 확인할 날이 asOf보다 이전인 가입 수다. */
	record RetentionStats(long d1Eligible, long d1Retained, long d7Eligible, long d7Retained, long wau) {
	}

	record CallStats(long successCalls, long failureCalls, long callingUsers, long quotaExceededUsers, long rewardEvents) {
	}

	record CategoryUsage(String categoryCode, long used, long discarded, long expired) {
	}

	record NamedCount(String name, long count) {
	}

	record SharedTop(String sharedRecipeId, long saves, long views, long reports) {
	}

	/** d1·d7·d14는 각 확인할 날이 지난 가입 가운데 다시 연 수다. */
	record CohortRow(LocalDate weekStart, long users, long d1Eligible, long d1, long d7Eligible, long d7,
			long d14Eligible, long d14) {
	}

	record ErrorExposureRow(String errorCode, String screenName, long errorCount, long screenViewed) {
	}

	record FrequentError(String errorCode, long errorCount, String screenName, long screenCount) {
	}
}
