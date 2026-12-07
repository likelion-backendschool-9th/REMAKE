package com.remake.ingredient.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;

/**
 * 재료 등록 요청. 직접 추가 API와 영수증 확정이 함께 쓴다.
 *
 * @param expirationDate      소비기한. null이면 재료 쪽이 카테고리 기본 보관 일수로 추정한다
 * @param expirationBaseDate  소비기한을 추정할 때의 기준일. 영수증은 구매일, null이면 오늘(등록일)
 * @param unit                정해 줄 단위. null이면 서버가 재료명·카테고리로 정한다(직접 추가). 장바구니 수량 보존·영수증의 PACK 예외처럼
 *                            호출한 기능이 직접 정해야 하는 경우에만 넣는다
 * @param receiptItemId       영수증에서 등록한 것이면 receipt_items의 id, 직접 추가면 null
 * @param confirmedUnit       화면이 수량과 함께 보여 준 단위(직접 추가, #607). 서버가 정한 단위와 다르면 저장하지 않고
 *                            INVALID_INPUT(fieldErrors.confirmedUnit)으로 거절한다. null이면 확인하지 않는다(이전 앱 버전)
 */
public record RegisterIngredientCommand(
		Long userId,
		String name,
		IngredientCategoryCode categoryCode,
		StorageLocation storage,
		LocalDate expirationDate,
		LocalDate expirationBaseDate,
		BigDecimal amount,
		IngredientUnit unit,
		Long price,
		Long receiptItemId,
		IngredientUnit confirmedUnit) {

	public RegisterIngredientCommand(Long userId, String name, IngredientCategoryCode categoryCode,
			StorageLocation storage, LocalDate expirationDate, LocalDate expirationBaseDate, BigDecimal amount,
			IngredientUnit unit, Long price, Long receiptItemId) {
		this(userId, name, categoryCode, storage, expirationDate, expirationBaseDate, amount, unit, price,
				receiptItemId, null);
	}
}
