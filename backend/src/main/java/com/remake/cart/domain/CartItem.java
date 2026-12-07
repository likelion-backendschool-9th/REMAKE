package com.remake.cart.domain;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.remake.recipe.domain.RecipeUnit;

/** 장바구니 수량 규칙. 다른 레시피의 항목은 합치지 않고 선택한 행의 잔량만 바꾼다. */
public record CartItem(Long id, Long userId, Long recipeId, Long mealPlanSlotId, Long categoryId,
		String name, BigDecimal amount, RecipeUnit unit, boolean approximate) {

	/** 기존 생성 경로·기존 행은 환산 근거를 추정하지 않는다. */
	public CartItem(Long id, Long userId, Long recipeId, Long mealPlanSlotId, Long categoryId,
			String name, BigDecimal amount, RecipeUnit unit) {
		this(id, userId, recipeId, mealPlanSlotId, categoryId, name, amount, unit, false);
	}

	public static void validateAmount(BigDecimal value) {
		if (value == null || value.signum() <= 0) {
			throw new IllegalArgumentException("수량은 0보다 커야 합니다.");
		}
		BigDecimal stripped = value.stripTrailingZeros();
		if (stripped.scale() > 3 || stripped.precision() - stripped.scale() > 7) {
			throw new IllegalArgumentException("수량은 정수 7자리, 소수 3자리 이내여야 합니다.");
		}
	}

	/** 장보기 기준 단위. 레시피 원본 단위와 식단 출처는 변경하지 않는다. */
	public CartItem normalized() {
		CartFridgeQuantity quantity = CartFridgeQuantity.from(amount, unit);
		return new CartItem(id, userId, recipeId, mealPlanSlotId, categoryId, name,
				quantity.amount(), RecipeUnit.valueOf(quantity.unit().name()), approximate);
	}

	/** ID 순으로 받은 행의 기준 단위 충돌을 가장 이른 ID로 합친 조회 결과. */
	public static List<CartItem> normalizeAll(List<CartItem> items) {
		Map<CanonicalKey, CartItem> result = new LinkedHashMap<>();
		for (CartItem stored : items) {
			CartItem item = stored.normalized();
			var key = new CanonicalKey(item.userId(), item.recipeId(), item.recipeId() == null ? item.id() : null,
					item.name(), item.unit());
			result.merge(key, item, (first, next) -> {
				BigDecimal sum = first.amount().add(next.amount());
				validateAmount(sum);
				return new CartItem(first.id(), first.userId(), first.recipeId(), first.mealPlanSlotId(),
						first.categoryId(), first.name(), sum, first.unit(), first.approximate() || next.approximate());
			});
		}
		return List.copyOf(result.values());
	}

	private record CanonicalKey(Long userId, Long recipeId, Long unlinkedId, String name, RecipeUnit unit) { }

	public CartItem subtract(BigDecimal deduction) {
		validateAmount(deduction);
		if (deduction.compareTo(amount) > 0) {
			throw new IllegalArgumentException("장바구니 잔량보다 많이 뺄 수 없습니다.");
		}
		return new CartItem(id, userId, recipeId, mealPlanSlotId, categoryId, name,
				amount.subtract(deduction), unit, approximate);
	}
}
