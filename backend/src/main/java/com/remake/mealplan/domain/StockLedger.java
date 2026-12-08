package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.mealplan.domain.StockUnits.BaseAmount;
import com.remake.recipe.domain.UnitConversion;

/**
 * 냉장고 재료별 남은 양 장부. 같은 재료 양을 여러 칸에 배정하지 않게 한다(domain-rules 5장).
 *
 * <p>재료마다 냉장고 양에서 칸들이 쓰기로 한 양을 뺀다.
 * <ul>
 * <li>칸 재료가 냉장고 재료와 같은 종류의 단위면 기준 단위로 바꿔 뺀다.</li>
 * <li>부피↔무게는 그 냉장고 재료의 g/ml(계량 환산표, #610)이 있으면 바꿔 뺀다(냉장고 다진마늘 200g, 레시피 1큰술 → 12g).
 * 근사값이지만 배정은 남은 양을 가늠하는 데만 쓰고 실제 차감은 요리 완료 때 따로 하므로 정확한 환산과 구분하지 않는다.</li>
 * <li>양이 없거나 꼬집·약간인 재료는 빼지 않는다.</li>
 * </ul>
 * 소비기한이 지난 재료는 처음부터 넣지 않는다(오늘까지인 재료는 쓴다). 새 칸은 그 칸 날짜까지 소비기한이 남은 재료만 쓴다
 * (기한 날 칸까지 된다, reserveSlot). 양이 없는 줄(꼬집·약간)도 기한은 본다.
 * 장부는 바꾸지 않고, 칸을 더할 때마다 새 장부를 돌려준다.
 *
 * <p>이미 저장된 칸(of의 allocated)은 단위를 바꿀 수 없으면 그 칸이 재료를 통째로 쓴 것으로 보고(냉장고 2팩, 레시피 300g),
 * 양념은 양을 세지 않는다(12-04 E4, Stock.ignoresAmount). 새 칸(reserveSlot)은 바꿀 수 없으면 배정하지 않는다.
 *
 * <p>덮어쓰기는 장부가 모른다. 덮어써서 지울 칸은 부르는 쪽이 처음부터 배정 목록에서 빼고 넘긴다
 * (요청 기간 전체를 바꾸므로 그 칸들의 재료는 이번 생성이 모두 쓸 수 있다, #78 11-24).
 */
public final class StockLedger {

	private final Map<Long, Stock> stocks;

	private StockLedger(Map<Long, Stock> stocks) {
		this.stocks = stocks;
	}

	/**
	 * 냉장고 재료에서 남는 칸들의 배정량을 뺀 장부를 만든다.
	 *
	 * @param allocated 이번 생성 뒤에도 남는 칸들: 다른 식단표의 오늘 이후·요리 안 한 칸 중 덮어써서 지울 칸을 뺀 것
	 * @param today     소비기한이 지났는지 볼 오늘 날짜
	 */
	public static StockLedger of(List<FridgeStock> fridgeStocks, List<AllocatedSlot> allocated, LocalDate today) {
		if (today == null) {
			throw new IllegalArgumentException("오늘 날짜가 필요합니다.");
		}
		Map<Long, Stock> stocks = new LinkedHashMap<>();
		for (FridgeStock fridgeStock : fridgeStocks) {
			if (!fridgeStock.expirationDate().isBefore(today)) {
				stocks.put(fridgeStock.ingredientId(), Stock.of(fridgeStock));
			}
		}
		StockLedger ledger = new StockLedger(stocks);
		for (AllocatedSlot slot : allocated) {
			ledger.claim(slot.ingredients());
		}
		return ledger;
	}

	/**
	 * 이번 생성·교체에서 쓸 수 있는 냉장고 재료와 남은 양(냉장고 단위). 남은 양이 0이면 뺀다.
	 */
	public List<FridgeStock> available() {
		List<FridgeStock> result = new ArrayList<>();
		for (Stock stock : stocks.values()) {
			BigDecimal remaining = stock.remaining();
			if (remaining.signum() > 0) {
				FridgeStock source = stock.source();
				result.add(new FridgeStock(source.ingredientId(), source.name(),
						StockUnits.fromBase(remaining, source.unit()), source.unit(), source.expirationDate(),
						source.categoryCode(), source.gramsPerMl()));
			}
		}
		return result;
	}

	/**
	 * 칸 재료를 적힌 냉장고 줄 그대로 배정한 새 장부(#707 구조2). 한 줄이라도 배정할 수 없으면 비어 있다(장부는 그대로).
	 * 고르기(MealPlanDishSelector)와 양념 넣기(MealPlanSeasonings)가 재료 줄마다 어느 냉장고 줄에 붙일지 물을 때 쓴다.
	 * <ul>
	 * <li>칸마다 냉장고 재료를 1개 이상 써야 한다는 규칙(#78)은 보지 않는다. 고르기가 후보를 거를 때 본다.</li>
	 * <li>같은 이름 다른 줄로 넘기지 않는다. 어느 줄을 쓸지는 부르는 쪽이 정한다(기한이 빠른 줄부터).</li>
	 * <li>양을 그 냉장고 단위로 바꿀 수 없으면 배정할 수 없다(통째로 쓰거나, 양념이면 양을 보지 않는 처리는 하지 않음).
	 * 부르는 쪽이 연결하지 않고 살 재료로 둔다(#707 Q2·U1).</li>
	 * </ul>
	 * 양이 없거나 꼬집·약간인 줄은 기한만 본다. 냉장고와 이어지지 않은 줄은 보지 않는다.
	 */
	public Optional<StockLedger> reserveSlot(LocalDate slotDate, List<SlotIngredient> ingredients) {
		StockLedger next = copy();
		for (SlotIngredient ingredient : ingredients) {
			if (!ingredient.usesFridge()) {
				continue;
			}
			Stock stock = next.stocks.get(ingredient.fridgeIngredientId());
			if (stock == null || stock.expiresBefore(slotDate)) {
				return Optional.empty();
			}
			if (!ingredient.isMeasured()) {
				continue;
			}
			Optional<BigDecimal> need = stock.neededBase(ingredient);
			if (need.isEmpty() || stock.remaining().compareTo(need.get()) < 0) {
				return Optional.empty();
			}
			stock.claim(ingredient);
		}
		return Optional.of(next);
	}

	/** 그 칸 날짜까지 쓸 수 있고 남은 양이 있는 냉장고 재료(냉장고 단위, 소비기한이 빠른 순, 같으면 id 순). */
	public List<FridgeStock> usableOn(LocalDate slotDate) {
		return available().stream()
				.filter(stock -> !stock.expirationDate().isBefore(slotDate))
				.sorted(Comparator.comparing(FridgeStock::expirationDate).thenComparing(FridgeStock::ingredientId))
				.toList();
	}

	/** 이미 있는 칸의 배정량을 뺀다. 남은 양을 넘어도 그대로 뺀다(남은 양은 0 아래로 내려가지 않는다). */
	private void claim(List<SlotIngredient> ingredients) {
		for (SlotIngredient ingredient : ingredients) {
			if (!ingredient.usesFridge() || !ingredient.isMeasured()) {
				continue;
			}
			Stock stock = stocks.get(ingredient.fridgeIngredientId());
			if (stock != null && !stock.ignoresAmount(ingredient)) {
				stock.claim(ingredient);
			}
		}
	}

	private StockLedger copy() {
		Map<Long, Stock> copied = new LinkedHashMap<>();
		stocks.forEach((id, stock) -> copied.put(id, stock.copy()));
		return new StockLedger(copied);
	}

	/**
	 * 재료 하나의 장부. claimed는 기준 단위로 바꿔 쓰기로 한 양의 합(neededBase), wholeClaims는 통째로 쓴 칸 수다.
	 * 통째로 쓴 칸이 하나라도 있으면 남은 양은 0이다.
	 */
	private static final class Stock {

		private final FridgeStock source;
		private final BaseAmount base;
		private BigDecimal claimed;
		private int wholeClaims;

		private Stock(FridgeStock source, BaseAmount base, BigDecimal claimed, int wholeClaims) {
			this.source = source;
			this.base = base;
			this.claimed = claimed;
			this.wholeClaims = wholeClaims;
		}

		static Stock of(FridgeStock source) {
			return new Stock(source, StockUnits.toBase(source.amount(), source.unit()), BigDecimal.ZERO, 0);
		}

		FridgeStock source() {
			return source;
		}

		BigDecimal remaining() {
			if (wholeClaims > 0) {
				return BigDecimal.ZERO;
			}
			return base.amount().subtract(claimed).max(BigDecimal.ZERO);
		}

		/** 칸 날짜 전에 소비기한이 끝나는지(기한 날 칸은 쓸 수 있다). */
		boolean expiresBefore(LocalDate slotDate) {
			return source.expirationDate().isBefore(slotDate);
		}

		/**
		 * 이미 저장된 칸의 줄을 남은 양에서 빼지 않는지: 양념(SEASONING)인데 냉장고 단위로 바꿀 수 없을 때만(12-04 E4).
		 * 구조2 이전에 저장된 칸은 단위를 바꿀 수 없는 양념 줄이 냉장고에 붙어 있을 수 있어, 통째로 쓴 것으로 보지 않게 한다.
		 */
		boolean ignoresAmount(SlotIngredient ingredient) {
			return isSeasoning() && neededBase(ingredient).isEmpty();
		}

		/** 양념(SEASONING)인지. */
		boolean isSeasoning() {
			return source.categoryCode() == IngredientCategoryCode.SEASONING;
		}

		void claim(SlotIngredient ingredient) {
			neededBase(ingredient).ifPresentOrElse(need -> claimed = claimed.add(need), () -> wholeClaims++);
		}

		/**
		 * 기준 단위로 바꾼 필요량, 계산할 수 없으면 비어 있다. 같은 종류 단위면 그대로 모으고, 부피↔무게는 이 재료의 g/ml이 있을 때만
		 * 냉장고 단위로 바꾼 뒤 모은다(#610, 소수 셋째 자리 반올림은 UnitConversion과 같음).
		 */
		Optional<BigDecimal> neededBase(SlotIngredient ingredient) {
			Optional<BaseAmount> need = StockUnits.toBase(ingredient.amount(), ingredient.unit());
			if (need.isEmpty()) {
				return Optional.empty();
			}
			if (need.get().dimension() == base.dimension()) {
				return Optional.of(need.get().amount());
			}
			return UnitConversion.convertWithGramsPerMl(ingredient.amount(), ingredient.unit(), source.unit(),
					source.gramsPerMl())
					.map(converted -> StockUnits.toBase(converted.amount(), source.unit()).amount());
		}

		Stock copy() {
			return new Stock(source, base, claimed, wholeClaims);
		}
	}
}
