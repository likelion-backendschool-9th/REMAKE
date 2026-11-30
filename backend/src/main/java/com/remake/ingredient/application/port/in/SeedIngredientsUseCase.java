package com.remake.ingredient.application.port.in;

import java.util.List;

/**
 * 시드 재료 등록(1·2차 테스트 계정의 냉장고 미리 채우기). 사용자가 직접 넣은 재료가 아니므로
 * 직접 등록 지출(소비 패턴)을 남기지 않고, ingredient_added 이벤트는 is_seed=true로 남겨 실제 지표에서 빠지게 한다.
 */
public interface SeedIngredientsUseCase {

	/** 하나라도 실패하면 예외를 던진다. 만든 재료의 id를 입력 순서대로 돌려준다. */
	List<Long> seedIngredients(List<RegisterIngredientCommand> commands);
}
