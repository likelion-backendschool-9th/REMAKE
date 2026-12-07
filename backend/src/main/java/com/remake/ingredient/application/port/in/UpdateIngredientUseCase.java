package com.remake.ingredient.application.port.in;

import com.remake.ingredient.domain.IngredientDetail;

/** 재료 수정. 소비기한·보관 위치·가격을 고친다. */
public interface UpdateIngredientUseCase {

	/**
	 * 사용자 본인의 재료만 고친다. 없거나 다른 사용자의 재료면 BusinessException(INGREDIENT_NOT_FOUND),
	 * 규칙을 어기면 BusinessException(INVALID_INPUT). 이름이나 카테고리가 실제로 바뀌면 단위를 서버가 다시 정하고 수량 숫자는 그대로 둔다.
	 * 같은 재료·같은 소비기한으로 묶인 원본이 있으면(#614) 묶음 전체를 고친다: 이름·카테고리·보관 위치·소비기한은 모든 원본에 같이 적용하고,
	 * 양은 묶음 합계 기준이다(줄이면 잘못 넣은 것을 바로잡는 것으로 보고 나중에 등록된 원본부터 줄이며 0이 된 원본은 지움, 늘리면 기록 없는 가장 나중 원본에 더함, 그런 원본이 없으면
	 * INVALID_INPUT·fieldErrors.amount). 가격은 원본마다 달라 묶음에서는 고칠 수 없다(INVALID_INPUT·fieldErrors.price). 결과는 묶음 상세다.
	 */
	IngredientDetail updateIngredient(UpdateIngredientCommand command);
}
