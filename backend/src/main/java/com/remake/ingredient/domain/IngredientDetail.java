package com.remake.ingredient.domain;

import java.math.BigDecimal;
import java.util.List;

/**
 * 재료 상세·수정 결과(API 13·15·16). 냉장고 한 건에 "단위를 다시 정하는 재료인지"를 더했다.
 * unitFollowsName은 지금 단위가 지금 이름·카테고리의 사전 단위와 같아, 이름이나 카테고리를 고치면 단위도 다시 정해지는지다(#233).
 * 장바구니·영수증 예외로 사전과 다른 단위를 가진 재료는 false이고 수정해도 단위가 그대로다.
 * amountEditable은 수량을 처음 등록량까지 고칠 수 있는지다(#607 리뷰). 사용·폐기 기록이 있으면 false이고, 수정(API 16)으로 남은 양을 지금보다 줄이는 것만 된다(#609).
 * 목록(API 12)과 다른 모듈이 받는 {@link FridgeIngredient}에는 넣지 않는다(목록에서는 계산하지 않아 값이 거짓일 수 있다).
 * 같은 재료·같은 소비기한으로 묶인 원본(#614)을 한꺼번에 보일 때 fridgeIngredient는 가장 먼저 등록된 원본, amount는 남은 양의 합,
 * ingredientIds는 원본 id(등록 순)이다. 묶음의 amountEditable은 기록 없는 원본이 하나라도 있어 양을 늘릴 수 있는지다. 원본 하나면 ingredientIds는 [id]다.
 */
public record IngredientDetail(FridgeIngredient fridgeIngredient, boolean unitFollowsName, boolean amountEditable,
		BigDecimal amount, List<Long> ingredientIds) {

	public IngredientDetail {
		ingredientIds = List.copyOf(ingredientIds);
	}

	/** 원본 하나의 상세 */
	public IngredientDetail(FridgeIngredient fridgeIngredient, boolean unitFollowsName, boolean amountEditable) {
		this(fridgeIngredient, unitFollowsName, amountEditable, fridgeIngredient.ingredient().amount(),
				List.of(fridgeIngredient.ingredient().id()));
	}

	/** 원본 여러 개를 묶어 보이는지. 이때 가격은 원본마다 달라 내보내지 않는다 */
	public boolean grouped() {
		return ingredientIds.size() > 1;
	}
}
