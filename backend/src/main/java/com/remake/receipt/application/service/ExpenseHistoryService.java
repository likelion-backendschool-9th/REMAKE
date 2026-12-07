package com.remake.receipt.application.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetDiscardedIngredientLogsUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.DiscardedIngredientLog;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.receipt.application.port.in.ExpenseHistoryUseCase;
import com.remake.receipt.application.port.out.LoadExpenseHistoryPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ExpenseHistoryService implements ExpenseHistoryUseCase {

	private static final int QUERY_MONTHS = 6;
	private static final int RATIO_SCALE = 8;

	private final LoadExpenseHistoryPort expenses;
	private final GetDiscardedIngredientLogsUseCase discardedLogs;
	private final GetIngredientCatalogUseCase catalog;
	private final GetIngredientCategoriesUseCase categories;
	private final Clock clock;

	@Override
	public MonthlyPattern patterns(Long userId, YearMonth month) {
		YearMonth current = YearMonth.now(clock);
		YearMonth selected = month == null ? current : month;
		validateMonth(selected, current);

		var categories = new EnumMap<IngredientCategoryCode, BigInteger>(IngredientCategoryCode.class);
		var dailyTotals = new TreeMap<LocalDate, BigInteger>();
		var monthlyTotals = new TreeMap<YearMonth, BigInteger>();
		for (var entry : expenses.findTotals(userId, earliestMonth(current).atDay(1),
				current.plusMonths(1).atDay(1), selected)) {
			monthlyTotals.merge(entry.month(), entry.amount(), BigInteger::add);
			if (entry.date() != null) {
				categories.merge(entry.category(), entry.amount(), BigInteger::add);
				dailyTotals.merge(entry.date(), entry.amount(), BigInteger::add);
			}
		}

		BigInteger total = monthlyTotals.getOrDefault(selected, BigInteger.ZERO);
		return new MonthlyPattern(selected, total, differenceFromAverage(monthlyTotals, current, total),
				discardedAmount(userId, selected),
				categories.entrySet().stream().filter(entry -> entry.getValue().signum() > 0)
						.map(entry -> new Category(entry.getKey(), entry.getValue(),
								new BigDecimal(entry.getValue()).divide(new BigDecimal(total), RATIO_SCALE, RoundingMode.HALF_UP)))
						.toList(),
				dailyTotals.entrySet().stream().map(entry -> new DailyTotal(entry.getKey(), entry.getValue())).toList());
	}

	@Override
	public DailyItems dailyItems(Long userId, LocalDate date) {
		validateMonth(YearMonth.from(date), YearMonth.now(clock));
		var stored = expenses.findBetween(userId, date, date.plusDays(1)).stream()
				.map(LoadExpenseHistoryPort.Entry::item).toList();
		// 장바구니와 같이 이름이 정확히 같은 사전 재료 이미지를 쓰고, 없으면 조회한 카테고리 이미지를 그대로 둔다.
		Map<String, String> images = catalog.getImageUrlsByNames(stored.stream().map(Item::name).toList());
		var items = stored.stream()
				.map(item -> new Item(item.name(), item.categoryCode(),
						images.getOrDefault(item.name().strip(), item.imageUrl()), item.storage(), item.amount(),
						item.unit(), item.price()))
				.toList();
		BigInteger total = items.stream().map(item -> BigInteger.valueOf(item.price()))
				.reduce(BigInteger.ZERO, BigInteger::add);
		return new DailyItems(date, total, items);
	}

	@Override
	public DiscardedItems discardedItems(Long userId, YearMonth month) {
		YearMonth current = YearMonth.now(clock);
		YearMonth selected = month == null ? current : month;
		validateMonth(selected, current);

		var logs = discardedLogs.getDiscardedLogs(userId, monthStart(selected), monthStart(selected.plusMonths(1)));
		// 버린 기록에는 이미지가 없으니 다른 목록과 같이 이름이 정확히 같은 사전 이미지, 없으면 카테고리 이미지를 쓴다.
		Map<String, String> images = catalog.getImageUrlsByNames(logs.stream().map(DiscardedIngredientLog::name).toList());
		Map<IngredientCategoryCode, String> categoryImages = categories.getIngredientCategories().stream()
				.collect(Collectors.toMap(IngredientCategory::code, IngredientCategory::imageUrl));
		List<DiscardedItem> items = logs.stream()
				.map(log -> new DiscardedItem(log.name(), log.categoryCode(),
						images.getOrDefault(log.name().strip(), categoryImages.get(log.categoryCode())),
						log.discardedAt().toLocalDate(), log.costAmount()))
				.toList();
		return new DiscardedItems(selected, sumAmounts(items), items);
	}

	private BigInteger discardedAmount(Long userId, YearMonth month) {
		return discardedLogs.getDiscardedLogs(userId, monthStart(month), monthStart(month.plusMonths(1))).stream()
				.map(DiscardedIngredientLog::costAmount)
				.filter(amount -> amount != null)
				.map(BigInteger::valueOf)
				.reduce(BigInteger.ZERO, BigInteger::add);
	}

	private static BigInteger sumAmounts(List<DiscardedItem> items) {
		return items.stream()
				.map(DiscardedItem::amount)
				.filter(amount -> amount != null)
				.map(BigInteger::valueOf)
				.reduce(BigInteger.ZERO, BigInteger::add);
	}

	private static LocalDateTime monthStart(YearMonth month) {
		return month.atDay(1).atStartOfDay();
	}

	private static BigInteger differenceFromAverage(TreeMap<YearMonth, BigInteger> monthlyTotals,
			YearMonth current, BigInteger selectedTotal) {
		// API 22와 같이 기록이 있는 달만 사용하고 현재 달은 비교 기준에서 제외한다.
		var history = monthlyTotals.headMap(current).values();
		if (history.isEmpty()) {
			return null;
		}
		BigInteger historicalTotal = history.stream().reduce(BigInteger.ZERO, BigInteger::add);
		BigInteger average = new BigDecimal(historicalTotal)
				.divide(BigDecimal.valueOf(history.size()), 0, RoundingMode.HALF_UP).toBigIntegerExact();
		return selectedTotal.subtract(average);
	}

	private static YearMonth earliestMonth(YearMonth current) {
		return current.minusMonths(QUERY_MONTHS - 1);
	}

	private static void validateMonth(YearMonth month, YearMonth current) {
		if (month.isBefore(earliestMonth(current)) || month.isAfter(current)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "최근 6개월의 소비 기록만 조회할 수 있어요.");
		}
	}
}
