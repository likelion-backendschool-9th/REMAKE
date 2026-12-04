package com.remake.cart.application.port.in;

/** 저장 취소 호출자의 트랜잭션에서 해당 원본 레시피의 본인 장바구니 행만 정리한다. */
public interface RemoveRecipeCartItemsUseCase {
	int remove(Long userId, Long recipeId);
}
