package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

/**
 * 식단표 계산에 쓰는 냉장고 재료 한 줄(냉장고 기능에서 읽은 값).
 *
 * @param categoryCode 그 냉장고 재료의 카테고리. 이 재료로 만든 레시피 줄의 카테고리가 된다(#91, 레시피 생성 #76과 같은 기준).
 *                     AI에는 보내지 않는다. 모르면 null
 * @param gramsPerMl   그 냉장고 재료의 "1ml에 몇 g"(계량 환산표, #610). 있으면 레시피의 큰술·작은술·컵·ml과 냉장고의 g·kg을
 *                     서로 바꿔 남은 양에서 뺀다(UnitConversion.convertWithGramsPerMl). AI에는 보내지 않는다. 없으면 null
 */
public record FridgeStock(Long ingredientId, String name, BigDecimal amount, IngredientUnit unit,
		LocalDate expirationDate, IngredientCategoryCode categoryCode, BigDecimal gramsPerMl) {

	/** g/ml을 모를 때. */
	public FridgeStock(Long ingredientId, String name, BigDecimal amount, IngredientUnit unit,
			LocalDate expirationDate, IngredientCategoryCode categoryCode) {
		this(ingredientId, name, amount, unit, expirationDate, categoryCode, null);
	}

	/** 카테고리를 모를 때(테스트 등). */
	public FridgeStock(Long ingredientId, String name, BigDecimal amount, IngredientUnit unit,
			LocalDate expirationDate) {
		this(ingredientId, name, amount, unit, expirationDate, null, null);
	}

	public FridgeStock {
		if (ingredientId == null || name == null || amount == null || unit == null || expirationDate == null) {
			throw new IllegalArgumentException("냉장고 재료의 id·이름·양·단위·소비기한이 필요합니다.");
		}
		if (amount.signum() < 0) {
			throw new IllegalArgumentException("냉장고 재료 양은 0 이상이어야 합니다.");
		}
	}

	/** 냉장고 재료를 id로 찾는 표. 같은 id가 두 번 오면 앞의 것을 쓴다(PR #665 리뷰 B3: 네 곳에 복사돼 있던 것). */
	public static Map<Long, FridgeStock> byId(Collection<FridgeStock> stocks) {
		return stocks.stream()
				.collect(Collectors.toMap(FridgeStock::ingredientId, Function.identity(), (first, second) -> first));
	}

	/** 같은 줄에 g/ml만 붙인다. */
	public FridgeStock withGramsPerMl(BigDecimal value) {
		return new FridgeStock(ingredientId, name, amount, unit, expirationDate, categoryCode, value);
	}
}
