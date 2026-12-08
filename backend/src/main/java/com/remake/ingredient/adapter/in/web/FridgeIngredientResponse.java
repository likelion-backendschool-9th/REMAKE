package com.remake.ingredient.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.remake.ingredient.domain.ExpiryStatus;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.FridgeIngredientGroup;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;

/**
 * 냉장고 목록 한 줄(API 12). imageUrl은 등록 때 저장한 재료 이미지이고 없으면 카테고리 이미지이며, dDay는 오늘부터 소비기한까지 남은 일수(지났으면 음수),
 * status는 DANGER/SOON/OK이다.
 * 이름·카테고리·보관 위치·단위·소비기한 날짜가 같은 재료는 한 줄로 묶는다(#614). id는 가장 먼저 등록된 원본, amount는 원본 남은 양의 합,
 * ingredientIds는 원본 id 전부(등록 순, 첫 번째가 id)이다. 원본이 하나면 ingredientIds는 [id]이다.
 * 상세·수정·삭제·사용·폐기(API 13·16·17·18)는 id(원본 id 어느 것이든)로 묶음 전체를 다룬다: 사용·폐기는 먼저 등록된 원본부터 빼고,
 * 수정으로 양을 줄이면 나중에 등록된 원본부터 줄이며, 삭제는 원본을 모두 지운다. 맞춤 레시피 생성(API 28)도 id만 보내면 서버가 원본 전부로 펼친다.
 */
public record FridgeIngredientResponse(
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
		List<Long> ingredientIds) {

	public static FridgeIngredientResponse from(FridgeIngredientGroup group) {
		FridgeIngredient item = group.representative();
		Ingredient i = item.ingredient();
		return new FridgeIngredientResponse(i.id(), i.name(), item.category().code(), item.imageUrl(),
				i.storage(), group.amount(), i.unit(), i.expirationDate(), item.dDay(), item.status(),
				group.ingredientIds());
	}
}
