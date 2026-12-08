package com.remake.ingredient.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.remake.ingredient.domain.ExpiryStatus;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientDetail;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 재료 한 건 응답(API 13·15·16). 목록 한 줄(API 12)에 price를 더한 모양이다.
 * imageUrl은 등록 때 저장한 재료 이미지이고 없으면 카테고리 이미지이며, dDay는 오늘부터 소비기한까지 남은 일수(지났으면 음수), status는 DANGER/SOON/OK이다.
 * unitFollowsName이 true면 이름이나 카테고리를 고칠 때 단위도 다시 정해지므로 화면이 단위 조회(API 14)로 미리 볼 수 있고,
 * false면 장바구니·영수증 예외로 들어온 단위라 수정해도 지금 단위가 그대로다(#233).
 * amountEditable이 false면 사용·폐기 기록이 있어 처음 등록량은 고칠 수 없고, 수정(API 16)으로 남은 양을 지금보다 줄이는 것만 된다(#609).
 * 같은 재료·같은 소비기한으로 묶인 원본이 있으면(#614, 상세·수정 응답) id는 가장 먼저 등록된 원본, amount는 남은 양의 합,
 * ingredientIds는 원본 id(등록 순)이고, price는 원본마다 달라 null이다. amountEditable은 기록 없는 원본이 있어 양을 늘릴 수 있는지다.
 * 원본이 하나면 ingredientIds는 [id]다.
 * 도메인 객체를 그대로 내보내지 않고 이 모양으로 바꾼다. enum은 이름 그대로 나간다.
 */
public record IngredientResponse(
		Long id,
		String name,
		IngredientCategoryCode categoryCode,
		String imageUrl,
		StorageLocation storage,
		BigDecimal amount,
		IngredientUnit unit,
		LocalDate expirationDate,
		long dDay,
		ExpiryStatus status,
		@Schema(nullable = true) Long price,
		boolean unitFollowsName,
		boolean amountEditable,
		List<Long> ingredientIds) {

	public static IngredientResponse from(IngredientDetail detail) {
		FridgeIngredient item = detail.fridgeIngredient();
		Ingredient i = item.ingredient();
		return new IngredientResponse(i.id(), i.name(), item.category().code(), item.imageUrl(),
				i.storage(), detail.amount(), i.unit(), i.expirationDate(), item.dDay(), item.status(),
				detail.grouped() ? null : i.price(), detail.unitFollowsName(), detail.amountEditable(),
				detail.ingredientIds());
	}
}
