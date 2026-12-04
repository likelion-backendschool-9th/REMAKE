package com.remake.ingredient.application.service;

import com.remake.global.error.InvalidFieldException;
import com.remake.ingredient.domain.IngredientUnit;

/**
 * 화면이 수량과 함께 보여 준 단위(confirmedUnit)와 서버가 저장할 단위를 견준다(#607).
 * 다르면 영수증 등록(ReceiptQuantity)과 같은 문구로 INVALID_INPUT + fieldErrors.confirmedUnit을 낸다.
 * 값이 없으면(이전 앱 버전 요청) 확인하지 않는다.
 */
final class IngredientUnitConfirmation {

	static final String FIELD = "confirmedUnit";
	static final String MESSAGE = "등록 단위가 변경되었습니다. 수량을 다시 확인해 주세요.";

	private IngredientUnitConfirmation() {
	}

	static void check(IngredientUnit confirmedUnit, IngredientUnit unit) {
		if (confirmedUnit != null && confirmedUnit != unit) {
			throw new InvalidFieldException(FIELD, MESSAGE);
		}
	}
}
