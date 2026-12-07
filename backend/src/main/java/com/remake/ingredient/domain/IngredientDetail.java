package com.remake.ingredient.domain;

/**
 * 재료 상세·수정 결과(API 13·15·16). 냉장고 한 건에 "단위를 다시 정하는 재료인지"를 더했다.
 * unitFollowsName은 지금 단위가 지금 이름·카테고리의 사전 단위와 같아, 이름이나 카테고리를 고치면 단위도 다시 정해지는지다(#233).
 * 장바구니·영수증 예외로 사전과 다른 단위를 가진 재료는 false이고 수정해도 단위가 그대로다.
 * unitSource는 지금 이름·카테고리로 단위를 정할 때의 출처다(#642, API 14의 unitSource와 같음). DEFAULT면 사전에 없는 재료라
 * 화면이 단위 칩을 켤 수 있다(수정에서는 amountEditable도 true일 때만). 지금 저장된 단위가 어디서 왔는지가 아니다.
 * amountEditable은 수량을 고칠 수 있는지다. 사용·폐기 기록이 있으면 false이고 수정(API 16)에서 수량을 바꾸면 거절된다(#607 리뷰).
 * 목록(API 12)과 다른 모듈이 받는 {@link FridgeIngredient}에는 넣지 않는다(목록에서는 계산하지 않아 값이 거짓일 수 있다).
 */
public record IngredientDetail(FridgeIngredient fridgeIngredient, boolean unitFollowsName, IngredientUnitSource unitSource,
		boolean amountEditable) {
}
