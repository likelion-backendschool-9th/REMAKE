package com.remake.auth.domain;

import java.math.BigDecimal;
import java.util.List;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.StorageLocation;

/**
 * 테스트 계정이 처음 로그인할 때 냉장고에 넣는 재료 15개(식재료 10개 + 기본 양념 5개). 모든 계정이 같은 재료로 시작해서 과제 ②(AI 레시피)·③(AI 식단표)가
 * 과제 ①(영수증 등록) 결과와 상관없이 돌아가고, 테스터끼리 조건이 같다(2026-11-29 사용자 결정).
 * <p>
 * 이름은 모두 재료 사전(ingredient_catalog)에 있는 이름이라 서버가 사전 단위로 정한다. amount는 그 단위 기준이다
 * (돼지고기·닭가슴살·김치·소금·설탕·고추장 G, 대파 BUNCH, 간장·식용유 ML, 나머지 EA). 소비기한은 로그인한 날 기준 일수로,
 * 임박(D-3 이내) 3개를 섞었다. 양념은 집에 늘 있는 것이라 넣었고(2026-12-02 사용자 결정), 레시피 생성의 주재료 수에는 세지 않는다.
 */
public record TestAccountFridgeSeed(
		String name,
		IngredientCategoryCode categoryCode,
		StorageLocation storage,
		BigDecimal amount,
		int expiresInDays) {

	public static final List<TestAccountFridgeSeed> ITEMS = List.of(
			new TestAccountFridgeSeed("돼지고기", IngredientCategoryCode.MEAT, StorageLocation.FRIDGE, new BigDecimal("600"), 2),
			new TestAccountFridgeSeed("두부", IngredientCategoryCode.BEAN_TOFU, StorageLocation.FRIDGE, new BigDecimal("1"), 1),
			new TestAccountFridgeSeed("애호박", IngredientCategoryCode.VEGETABLE, StorageLocation.FRIDGE, new BigDecimal("1"), 3),
			new TestAccountFridgeSeed("달걀", IngredientCategoryCode.DAIRY_EGG, StorageLocation.FRIDGE, new BigDecimal("10"), 14),
			new TestAccountFridgeSeed("양파", IngredientCategoryCode.VEGETABLE, StorageLocation.PANTRY, new BigDecimal("3"), 20),
			new TestAccountFridgeSeed("대파", IngredientCategoryCode.VEGETABLE, StorageLocation.FRIDGE, new BigDecimal("1"), 7),
			new TestAccountFridgeSeed("감자", IngredientCategoryCode.VEGETABLE, StorageLocation.PANTRY, new BigDecimal("4"), 20),
			new TestAccountFridgeSeed("당근", IngredientCategoryCode.VEGETABLE, StorageLocation.FRIDGE, new BigDecimal("2"), 10),
			new TestAccountFridgeSeed("김치", IngredientCategoryCode.SIDE_DISH, StorageLocation.FRIDGE, new BigDecimal("500"), 30),
			new TestAccountFridgeSeed("닭가슴살", IngredientCategoryCode.MEAT, StorageLocation.FREEZER, new BigDecimal("400"), 30),
			new TestAccountFridgeSeed("소금", IngredientCategoryCode.SEASONING, StorageLocation.PANTRY, new BigDecimal("500"), 365),
			new TestAccountFridgeSeed("설탕", IngredientCategoryCode.SEASONING, StorageLocation.PANTRY, new BigDecimal("1000"), 365),
			new TestAccountFridgeSeed("간장", IngredientCategoryCode.SEASONING, StorageLocation.PANTRY, new BigDecimal("500"), 180),
			new TestAccountFridgeSeed("식용유", IngredientCategoryCode.SEASONING, StorageLocation.PANTRY, new BigDecimal("900"), 180),
			new TestAccountFridgeSeed("고추장", IngredientCategoryCode.SEASONING, StorageLocation.FRIDGE, new BigDecimal("500"), 180));
}
