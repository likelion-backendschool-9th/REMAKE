package com.remake.recipe.application.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.domain.ExpiryStatus;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.IngredientGroupKey;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.recipe.application.port.out.RecipeAiRequest.FridgeItem;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;

/**
 * 생성에 쓸 냉장고 재료를 고르고, 재료 보충이 꺼져 있을 때 재료가 충분한지 판단한다.
 * <ul>
 * <li>소비기한이 지난 재료는 생성에 쓰지 않는다</li>
 * <li>식단표 F1(#288) 기준에 맞춰 비조리 음료·간식과 사전에 없는 음료(BEVERAGE)는 생성에 쓰지 않는다.
 * 와인·맥주·소주·막걸리·탄산수·주스·커피 등 요리에 쓰이는 사전 음료는 허용한다(#597)</li>
 * <li>커스텀에서 재료를 골랐으면 고른 재료만, 아니면 냉장고 전체를 쓴다. 고른 id는 냉장고 목록 한 줄(묶음, #614)로 보고 같은 묶음의 원본을
 * 모두 쓴다. 내 진행 중 재료가 아니면 INGREDIENT_NOT_FOUND</li>
 * <li>재료 보충 OFF: 양념(SEASONING)을 뺀 재료가 {@link #MIN_MAIN_INGREDIENTS}개 미만이면 NO_INGREDIENTS(AI를 부르지 않음, 차감 없음)</li>
 * <li>재료 보충 OFF: AI 결과가 양념 밖 냉장고 재료를 {@link #MIN_MAIN_INGREDIENTS}개 미만 쓰면 NO_INGREDIENTS(저장·차감 없음)</li>
 * </ul>
 * 기준 2개는 레시피 영역 담당이 정한 값이다(정책 문서의 "너무 적으면"에 숫자가 없음).
 */
final class GenerationIngredients {

	/** 재료 보충 OFF일 때 필요한 양념 밖 재료 수 */
	static final int MIN_MAIN_INGREDIENTS = 2;

	/**
	 * BEVERAGE 카테고리 중 실제 요리에 쓰이는 사전 음료(식단표 #288 F1의 허용 음료와 동일: 물 제외 2글자 이상).
	 * 사전에 없는 BEVERAGE(예: 포카리스웨트·단백질 쉐이크)는 식단표 F1과 같이 제외한다.
	 */
	private static final List<String> COOKING_BEVERAGES = List.of("생수", "탄산수", "사이다", "주스", "오렌지주스",
			"사과주스", "커피", "녹차", "맥주", "소주", "막걸리", "와인", "코코아");

	/**
	 * 카테고리와 무관하게 일반 가정 요리 재료로 부적합한 비조리 음료·간식 키워드.
	 * 식단표 #288 F1 제외 18종(콜라는 채소 "콜라비" 오탐 방지를 위해 정확 일치 + 브랜드명으로 별도 처리)과
	 * 실사용 비조리 키워드를 포함한다. 공백 제거·소문자 기준으로 검사한다.
	 */
	private static final List<String> NON_COOKING_KEYWORDS = List.of("코카콜라", "제로콜라", "펩시", "탄산음료",
			"단백질쉐이크", "프로틴", "캔커피", "아메리카노", "믹스커피", "홍차", "보리차", "옥수수차", "이온음료",
			"에너지드링크", "요구르트음료", "두유음료", "식혜", "초콜릿", "아이스크림", "젤리", "사탕", "과자", "감자칩",
			"케이크", "쿠키", "잼");

	private GenerationIngredients() {
	}

	/** 냉장고 목록(진행 중 재료)에서 생성에 쓸 재료를 고른다. 순서는 받은 순서(소비기한 빠른 순)를 지킨다. */
	static List<FridgeIngredient> select(List<FridgeIngredient> fridge, List<Long> chosenIds) {
		if (chosenIds.isEmpty()) {
			return fridge.stream().filter(GenerationIngredients::usable).toList();
		}
		Set<Long> chosen = Set.copyOf(expandGroups(fridge, chosenIds));
		return fridge.stream()
				.filter(f -> chosen.contains(f.ingredient().id()))
				.filter(GenerationIngredients::usable)
				.toList();
	}

	/**
	 * 커스텀에서 고른 id를 냉장고 목록 한 줄(묶음, #614)의 원본 id 전부로 펼친다(소비기한 빠른 순). 화면은 고른 줄의 대표 id만 보내므로
	 * 요청의 id 수는 고른 줄 수와 같고(요청 상한 100), 묶음의 양 전체가 AI에 간다. 같은 묶음의 원본 id를 여럿 보내도 결과는 같다.
	 * 내 진행 중 재료가 아닌 id가 있으면 INGREDIENT_NOT_FOUND. 고른 것이 없으면 빈 목록이다.
	 */
	static List<Long> expandGroups(List<FridgeIngredient> fridge, List<Long> chosenIds) {
		if (chosenIds.isEmpty()) {
			return List.of();
		}
		Map<Long, FridgeIngredient> byId = fridge.stream()
				.collect(Collectors.toMap(f -> f.ingredient().id(), Function.identity()));
		if (!byId.keySet().containsAll(chosenIds)) {
			throw new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND);
		}
		Set<IngredientGroupKey> groups = chosenIds.stream()
				.map(id -> IngredientGroupKey.of(byId.get(id).ingredient()))
				.collect(Collectors.toSet());
		return fridge.stream()
				.filter(f -> groups.contains(IngredientGroupKey.of(f.ingredient())))
				.map(f -> f.ingredient().id())
				.toList();
	}

	/**
	 * 다시 받기용. 원래 고른 재료 중 아직 냉장고에 있는 것만 쓴다(그 사이 다 쓰거나 지운 재료는 조용히 뺀다).
	 * 원래 고른 재료가 없었으면 냉장고 전체를 쓴다.
	 */
	static List<FridgeIngredient> selectRemaining(List<FridgeIngredient> fridge, List<Long> chosenIds) {
		if (chosenIds.isEmpty()) {
			return select(fridge, chosenIds);
		}
		Set<Long> chosen = Set.copyOf(chosenIds);
		return fridge.stream()
				.filter(f -> chosen.contains(f.ingredient().id()))
				.filter(GenerationIngredients::usable)
				.toList();
	}

	/** 재료 보충 OFF일 때 재료가 충분한지. 양념은 세지 않는다. */
	static boolean enoughWithoutSupplement(List<FridgeIngredient> selected) {
		// 같은 재료가 냉장고에 여러 행(소비기한·등록이 다름, 목록에서 묶인 줄 #614)으로 있어도 재료 하나로 센다. 화면도 이름으로 센다
		long main = selected.stream()
				.filter(f -> f.category().code() != IngredientCategoryCode.SEASONING)
				.map(f -> f.ingredient().name())
				.distinct()
				.count();
		return main >= MIN_MAIN_INGREDIENTS;
	}

	/**
	 * 재료 보충 OFF일 때 AI가 만든 레시피가 양념 밖 냉장고 재료를 {@link #MIN_MAIN_INGREDIENTS}개 이상 썼는지.
	 * 미리 하는 검사({@link #enoughWithoutSupplement})는 고른 재료 수만 센다. 알레르기(설정·커스텀 칩)는 AI에 지시로만 가므로
	 * AI가 고른 재료 일부를 빼면 실제로 쓴 재료가 모자랄 수 있다(예: 돼지고기·감자 + PORK → 감자만). 그래서 결과로 다시 센다.
	 * 줄은 냉장고 재료 이름으로 센다(같은 재료를 두 줄로 쓰거나, 같은 재료의 냉장고 행 두 개(#614)를 써도 1개). 물·보충 재료(id 없음)와 양념은 세지 않는다.
	 */
	static boolean usesEnoughWithoutSupplement(Recipe draft, List<FridgeItem> fridgeItems) {
		Map<Long, String> mainNames = fridgeItems.stream()
				.filter(f -> f.categoryCode() != IngredientCategoryCode.SEASONING)
				.collect(Collectors.toMap(FridgeItem::ingredientId, FridgeItem::name, (a, b) -> a));
		long used = draft.ingredients().stream()
				.map(RecipeIngredient::ingredientId)
				.filter(mainNames::containsKey)
				.map(mainNames::get)
				.distinct()
				.count();
		return used >= MIN_MAIN_INGREDIENTS;
	}

	static List<FridgeItem> toAiItems(List<FridgeIngredient> selected) {
		return selected.stream()
				.map(f -> new FridgeItem(f.ingredient().id(), f.ingredient().name(), f.ingredient().amount(),
						f.ingredient().unit().name(), f.ingredient().expirationDate(), f.status() != ExpiryStatus.OK,
						f.category().code()))
				.toList();
	}

	private static boolean usable(FridgeIngredient f) {
		if (f.dDay() < 0) {
			return false;
		}
		String name = f.ingredient().name();
		if (isNonCookingItem(name)) {
			return false;
		}
		if (f.category().code() == IngredientCategoryCode.BEVERAGE) {
			return isCookingBeverage(name);
		}
		return true;
	}

	private static boolean isCookingBeverage(String name) {
		if (name == null) {
			return false;
		}
		String normalized = name.replaceAll("\\s+", "").toLowerCase();
		if (normalized.equals("물")) {
			return true;
		}
		return COOKING_BEVERAGES.stream().anyMatch(normalized::contains);
	}

	private static boolean isNonCookingItem(String name) {
		if (name == null) {
			return false;
		}
		String normalized = name.replaceAll("\\s+", "").toLowerCase();
		if (normalized.equals("콜라")) {
			return true;
		}
		return NON_COOKING_KEYWORDS.stream().anyMatch(normalized::contains);
	}
}
