package com.remake.ingredient.application.service;

import com.remake.global.error.InvalidFieldException;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitPolicy;

/**
 * 화면이 수량과 함께 보여 준 단위(confirmedUnit)와 서버가 저장할 단위를 견준다(#607).
 * 다르면 영수증 등록(ReceiptQuantity)과 같은 문구로 INVALID_INPUT + fieldErrors.confirmedUnit을 낸다.
 * 값이 없으면 확인하지 않는다. 재료 추가(API 15)와 이름·카테고리를 바꾸는 수정(API 16)은 요청 단계에서 값을 꼭 받는다(#608).
 * 재료 추가에서 사전에 없어 기본값으로 정한 단위는 호출한 쪽이 먼저 confirmedUnit으로 정해 두므로 여기서 같다(#642).
 * 재료 수정에는 이 예외가 없다. 이미 쌓인 기록·지출·장바구니 연결이 옛 단위로 남아 있어 단위를 바꾸지 않는다.
 */
final class IngredientUnitConfirmation {

	static final String FIELD = "confirmedUnit";
	static final String MESSAGE = IngredientUnitPolicy.UNIT_CHANGED_MESSAGE;

	private IngredientUnitConfirmation() {
	}

	static void check(IngredientUnit confirmedUnit, IngredientUnit unit) {
		if (confirmedUnit != null && confirmedUnit != unit) {
			throw new InvalidFieldException(FIELD, MESSAGE);
		}
	}
}
