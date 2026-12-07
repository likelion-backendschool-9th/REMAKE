package com.remake.recipe.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;

class GenerationIngredientsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);

	@Test
	void 비조리_음료_간식과_사전에_없는_음료는_생성_대상에서_제외한다() {
		List<FridgeIngredient> fridge = List.of(
				fridgeItem(1L, "돼지고기", IngredientCategoryCode.MEAT, 3),
				fridgeItem(2L, "양파", IngredientCategoryCode.VEGETABLE, 5),
				fridgeItem(3L, "콜라", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(4L, "캔커피", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(5L, "포카리스웨트", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(6L, "단백질 쉐이크", IngredientCategoryCode.ETC, 30),
				fridgeItem(7L, "제로 콜라", IngredientCategoryCode.ETC, 30),
				fridgeItem(8L, "아이스크림", IngredientCategoryCode.PROCESSED, 30),
				fridgeItem(9L, "케이크", IngredientCategoryCode.ETC, 3),
				fridgeItem(10L, "딸기잼", IngredientCategoryCode.ETC, 30));

		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, List.of());

		assertThat(selected).extracting(f -> f.ingredient().name())
				.containsExactly("돼지고기", "양파");
	}

	@Test
	void 요리에_쓰이는_사전_음료는_BEVERAGE_카테고리여도_생성_대상에_남긴다() {
		List<FridgeIngredient> fridge = List.of(
				fridgeItem(1L, "와인", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(2L, "맥주", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(3L, "소주", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(4L, "막걸리", IngredientCategoryCode.BEVERAGE, 7),
				fridgeItem(5L, "탄산수", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(6L, "오렌지주스", IngredientCategoryCode.BEVERAGE, 7),
				fridgeItem(7L, "커피", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(8L, "아메리카노", IngredientCategoryCode.BEVERAGE, 3),
				fridgeItem(9L, "두유", IngredientCategoryCode.DAIRY_EGG, 7),
				fridgeItem(10L, "두유음료", IngredientCategoryCode.BEVERAGE, 7));

		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, List.of());

		assertThat(selected).extracting(f -> f.ingredient().name())
				.containsExactly("와인", "맥주", "소주", "막걸리", "탄산수", "오렌지주스", "커피", "두유");
	}

	@Test
	void 커스텀에서_음료나_단백질_쉐이크를_직접_골라도_생성_대상에서_제외한다() {
		List<FridgeIngredient> fridge = List.of(
				fridgeItem(1L, "콜라", IngredientCategoryCode.BEVERAGE, 30),
				fridgeItem(2L, "단백질 쉐이크", IngredientCategoryCode.ETC, 30),
				fridgeItem(3L, "감자", IngredientCategoryCode.VEGETABLE, 5));

		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, List.of(1L, 2L, 3L));

		assertThat(selected).extracting(f -> f.ingredient().name())
				.containsExactly("감자");
		assertThat(GenerationIngredients.enoughWithoutSupplement(selected)).isFalse();
	}

	@Test
	void 콜라비_같은_정상_채소는_콜라_키워드에_오탐되지_않는다() {
		List<FridgeIngredient> fridge = List.of(
				fridgeItem(1L, "콜라비", IngredientCategoryCode.VEGETABLE, 5),
				fridgeItem(2L, "콜라", IngredientCategoryCode.ETC, 30),
				fridgeItem(3L, "당근", IngredientCategoryCode.VEGETABLE, 5));

		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, List.of());

		assertThat(selected).extracting(f -> f.ingredient().name())
				.containsExactly("콜라비", "당근");
	}

	@Test
	void 소비기한이_지난_재료는_제외한다() {
		List<FridgeIngredient> fridge = List.of(
				fridgeItem(1L, "만료 계란", IngredientCategoryCode.DAIRY_EGG, -1),
				fridgeItem(2L, "신선 계란", IngredientCategoryCode.DAIRY_EGG, 2));

		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, List.of());

		assertThat(selected).extracting(f -> f.ingredient().name())
				.containsExactly("신선 계란");
	}

	private static FridgeIngredient fridgeItem(Long id, String name, IngredientCategoryCode code, long dDayOffset) {
		Ingredient ingredient = Ingredient.restore(id, 1L, 1L, null, name, StorageLocation.FRIDGE,
				TODAY.plusDays(dDayOffset), BigDecimal.ONE, BigDecimal.ONE, IngredientUnit.EA, null, null);
		IngredientCategory category = new IngredientCategory(1L, code, code.name(), null, StorageLocation.FRIDGE,
				7);
		return FridgeIngredient.of(ingredient, category, TODAY);
	}
}
