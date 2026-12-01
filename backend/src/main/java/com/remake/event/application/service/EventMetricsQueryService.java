package com.remake.event.application.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.in.LoadEventMetricsUseCase;
import com.remake.event.application.port.out.LoadEventMetricsPort;

import lombok.RequiredArgsConstructor;

/**
 * events 집계. 운영 모니터링은 이 UseCase만 호출한다.
 * 조회 포트가 같은 메서드를 상속하므로, 다른 기능이 주입하는 빈은 이 서비스다.
 */
@Service
@Primary
@RequiredArgsConstructor
@Transactional(readOnly = true)
class EventMetricsQueryService implements LoadEventMetricsUseCase {

	private final LoadEventMetricsPort metrics;

	@Override
	public CountRatio northStar(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.northStar(from, to, excludeSeed);
	}

	@Override
	public List<CountRatio> northStarByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return metrics.northStarByWindow(windows, excludeSeed);
	}

	@Override
	public DiscardedCost discarded(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.discarded(from, to, excludeSeed);
	}

	@Override
	public CountRatio onboarding(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.onboarding(from, to, excludeSeed);
	}

	@Override
	public CountRatio firstIngredient(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.firstIngredient(from, to, excludeSeed);
	}

	@Override
	public CountRatio ocrSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.ocrSuccess(from, to, excludeSeed);
	}

	@Override
	public AmountRatio ocrEdit(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.ocrEdit(from, to, excludeSeed);
	}

	@Override
	public AmountRatio receiptTime(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.receiptTime(from, to, excludeSeed);
	}

	@Override
	public CountRatio notificationView(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.notificationView(from, to, excludeSeed);
	}

	@Override
	public CountRatio expiringUse(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.expiringUse(from, to, excludeSeed);
	}

	@Override
	public CountRatio cookRate(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.cookRate(from, to, excludeSeed);
	}

	@Override
	public CountRatio aiSuccess(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.aiSuccess(from, to, excludeSeed);
	}

	@Override
	public List<KindStats> aiByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.aiByKind(from, to, excludeSeed);
	}

	@Override
	public List<Latency> latency(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.latency(from, to, excludeSeed);
	}

	@Override
	public CountRatio mealSlotOpen(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.mealSlotOpen(from, to, excludeSeed);
	}

	@Override
	public AmountRatio cartConversion(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.cartConversion(from, to, excludeSeed);
	}

	@Override
	public CountRatio sharedWrite(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.sharedWrite(from, to, excludeSeed);
	}

	@Override
	public SharedCounts sharedCounts(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.sharedCounts(from, to, excludeSeed);
	}

	@Override
	public RetentionStats retention(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf) {
		return metrics.retention(from, to, excludeSeed, asOf);
	}

	@Override
	public CallStats calls(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.calls(from, to, excludeSeed);
	}

	@Override
	public Map<String, Long> distinctUsers(LocalDateTime from, LocalDateTime to, boolean excludeSeed,
			List<String> eventNames) {
		return metrics.distinctUsers(from, to, excludeSeed, eventNames);
	}

	@Override
	public List<CategoryUsage> usageByCategory(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.usageByCategory(from, to, excludeSeed);
	}

	@Override
	public List<NamedCount> scanResults(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.scanResults(from, to, excludeSeed);
	}

	@Override
	public List<Long> countByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName) {
		return metrics.countByWindow(windows, excludeSeed, eventName);
	}

	@Override
	public List<Long> distinctUsersByWindow(List<TimeWindow> windows, boolean excludeSeed, String eventName) {
		return metrics.distinctUsersByWindow(windows, excludeSeed, eventName);
	}

	@Override
	public List<BigDecimal> discardedAmountByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return metrics.discardedAmountByWindow(windows, excludeSeed);
	}

	@Override
	public List<BigDecimal> movedCountByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return metrics.movedCountByWindow(windows, excludeSeed);
	}

	@Override
	public Map<String, Long> generationsByPurpose(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.generationsByPurpose(from, to, excludeSeed);
	}

	@Override
	public Map<String, Long> countsByEvent(LocalDateTime from, LocalDateTime to, boolean excludeSeed,
			List<String> eventNames) {
		return metrics.countsByEvent(from, to, excludeSeed, eventNames);
	}

	@Override
	public List<SharedTop> topViewed(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit) {
		return metrics.topViewed(from, to, excludeSeed, limit);
	}

	@Override
	public List<CohortRow> cohorts(LocalDateTime from, LocalDateTime to, boolean excludeSeed, LocalDate asOf) {
		return metrics.cohorts(from, to, excludeSeed, asOf);
	}

	@Override
	public List<KindStats> callsByKind(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.callsByKind(from, to, excludeSeed);
	}

	@Override
	public CountRatio errorExposure(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.errorExposure(from, to, excludeSeed);
	}

	@Override
	public List<ErrorExposureRow> errorsByScreen(LocalDateTime from, LocalDateTime to, boolean excludeSeed, int limit) {
		return metrics.errorsByScreen(from, to, excludeSeed, limit);
	}

	@Override
	public FrequentError mostFrequent(LocalDateTime from, LocalDateTime to, boolean excludeSeed) {
		return metrics.mostFrequent(from, to, excludeSeed);
	}

	@Override
	public List<CountRatio> ocrFailByWindow(List<TimeWindow> windows, boolean excludeSeed) {
		return metrics.ocrFailByWindow(windows, excludeSeed);
	}
}
