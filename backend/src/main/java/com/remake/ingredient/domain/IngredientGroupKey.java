package com.remake.ingredient.domain;

import java.time.LocalDate;

/**
 * 냉장고 목록에서 한 줄로 묶는 기준(#614). 같은 사용자의 재료 중 이름·카테고리·보관 위치·단위·소비기한 날짜가 모두 같으면 같은 묶음이다.
 * D-day가 아니라 날짜를 비교하고, 단위 환산은 하지 않는다. 원본 재료 행은 합치지 않고 그대로 둔다.
 */
public record IngredientGroupKey(Long userId, String name, Long categoryId, StorageLocation storage,
		IngredientUnit unit, LocalDate expirationDate) {

	public static IngredientGroupKey of(Ingredient ingredient) {
		return new IngredientGroupKey(ingredient.userId(), ingredient.name(), ingredient.categoryId(),
				ingredient.storage(), ingredient.unit(), ingredient.expirationDate());
	}
}
