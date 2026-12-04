package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

/**
 * 곁재료 n인분 양(#556, 12-04 E3). 냉장고 채소를 곁재료로 쓸 때 한 끼에 쓸 양을 서버가 계산해 AI에 보낸다.
 * <p>
 * 12-04 실측: 5일치 냉장고(주재료 18끼)인데 AI가 3인분 한 끼에 대파 1단·양파 1개·당근 1개씩 써서 곁재료가 2일 만에
 * 떨어져 2일로 잘렸다. 지시문의 1인분 기준량(대파 0.05~0.1단 등)만으로는 지키지 않아, 주재료 양({@link MealPlanMainPortion})처럼
 * 계산값으로 준다. 서버는 이 양을 검사하지 않는다(곁재료가 떨어지면 지금처럼 그날부터 자른다, #78).
 * <p>
 * 1인분 양은 지시문 1인분 기준량의 위쪽 값이다: g 50, 단(대파·부추 등) 0.1, 팩(버섯 등) 0.25,
 * 개는 감자·고구마 0.5, 양배추·배추·무·단호박 0.1, 그 밖(양파·당근·애호박 등) 0.3. 채소(VEGETABLE)만 본다.
 */
public final class MealPlanSidePortion {

	private static final BigDecimal G = BigDecimal.valueOf(50);
	private static final BigDecimal BUNCH = new BigDecimal("0.1");
	private static final BigDecimal PACK = new BigDecimal("0.25");
	private static final BigDecimal EA = new BigDecimal("0.3");
	private static final BigDecimal EA_ROOT = new BigDecimal("0.5");
	private static final BigDecimal EA_LARGE = new BigDecimal("0.1");
	private static final BigDecimal G_PER_KG = BigDecimal.valueOf(1000);
	private static final List<String> ROOT_NAMES = List.of("감자", "고구마");
	private static final List<String> LARGE_NAMES = List.of("양배추", "배추", "무", "단호박");

	private MealPlanSidePortion() {
	}

	/** n인분 한 끼에 곁재료로 쓸 양(그 냉장고 재료의 단위). 채소가 아니거나 단위를 정할 수 없으면 비어 있다. */
	public static Optional<BigDecimal> perMeal(FridgeStock stock, int servings) {
		return perServing(stock).map(amount -> amount.multiply(BigDecimal.valueOf(servings)));
	}

	/** 남은 양으로 곁재료 n인분 끼니를 몇 번 쓸 수 있는지(내림). 채소가 아니거나 단위를 정할 수 없으면 비어 있다. */
	public static Optional<Integer> mealsPossible(FridgeStock stock, int servings) {
		return perMeal(stock, servings).map(perMeal -> stock.amount().divide(perMeal, 0, RoundingMode.DOWN).intValue());
	}

	private static Optional<BigDecimal> perServing(FridgeStock stock) {
		if (stock.categoryCode() != IngredientCategoryCode.VEGETABLE) {
			return Optional.empty();
		}
		IngredientUnit unit = stock.unit();
		String name = stock.name();
		return switch (unit) {
			case G -> Optional.of(G);
			case KG -> Optional.of(G.divide(G_PER_KG));
			case BUNCH -> Optional.of(BUNCH);
			case PACK -> Optional.of(PACK);
			case EA -> Optional.of(LARGE_NAMES.stream().anyMatch(name::contains) ? EA_LARGE
					: ROOT_NAMES.stream().anyMatch(name::contains) ? EA_ROOT : EA);
			default -> Optional.empty();
		};
	}
}
