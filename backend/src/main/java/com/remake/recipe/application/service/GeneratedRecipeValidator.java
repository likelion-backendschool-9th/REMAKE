package com.remake.recipe.application.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.recipe.application.port.out.GeneratedRecipe;
import com.remake.recipe.application.port.out.RecipeAiRequest;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeUnit;

/**
 * AI 응답을 검증해 저장할 Recipe로 바꾼다. 통과하지 못하면 AI_INVALID_RESPONSE를 던진다(Service가 1회 재시도).
 * <ul>
 * <li>필수 값(이름·조리 시간·재료·단계)이 없거나 Recipe 규칙을 어기면 실패</li>
 * <li>14개 단위 코드에 없는 단위의 재료는 그 줄만 뺀다. 남은 재료가 없으면 실패</li>
 * <li>요청에 없는 냉장고 재료 id는 냉장고에 없는 재료(null)로 본다</li>
 * <li>재료 보충이 꺼져 있으면 냉장고에 없는 재료는 실패. 물({@link #WATER})만 예외이고, 소금·식용유 같은 양념과 꼬집·약간은 예외가 아니다(#158)</li>
 * <li>인분은 AI 값이 아니라 요청한 인분을 쓴다. "약간"(TO_TASTE)은 양을 비우고, 양은 소수 셋째 자리로 반올림한다</li>
 * <li>재료 카테고리(#76, 장바구니 담기용): 사전 이름과 정확히 같으면 사전 카테고리, 아니면 그 줄의 냉장고 재료 카테고리, 아니면 AI가 고른 값.
 * AI 값이 12개 코드에 없으면 비운다(실패로 보지 않음)</li>
 * </ul>
 */
final class GeneratedRecipeValidator {

	/** 재료 보충이 꺼져 있어도 냉장고에 없이 쓸 수 있는 유일한 재료. 물은 냉장고에 등록하는 품목이 아니다(레시피 영역 담당 결정) */
	static final String WATER = "물";

	/**
	 * 제목에 키(키워드)가 있으면 재료 이름 하나에 값 중 하나가 들어 있어야 한다. 값은 키워드 자체와
	 * 같은 재료를 부르는 다른 이름·표기만 둔다(김치찌개에 묵은지, 어묵볶음에 오뎅). 치즈는 종류 이름이 곧 치즈라서
	 * 치즈 종류도 둔다(치즈 오믈렛에 모짜렐라). 깍두기·햄처럼 비슷하지만 다른 재료는 두지 않는다(#597 리뷰).
	 * 오탐이 없도록 키워드는 명확한 식재료·양념 이름만 둔다.
	 */
	private static final Map<String, List<String>> TITLE_KEYWORDS = Map.ofEntries(
			Map.entry("카레", List.of("카레", "커리")),
			// 요리 이름의 김치는 배추김치다. 묵은지는 오래 익힌 배추김치. 배추김치·신김치·갓김치처럼 "김치"가 든 이름은 그대로 맞는다
			Map.entry("김치", List.of("김치", "묵은지")),
			Map.entry("된장", List.of("된장")),
			Map.entry("고추장", List.of("고추장")),
			// 생크림·휘핑크림·쿠킹크림·크림치즈는 "크림"이 들어 있어 그대로 맞는다.
			// 집에서 만드는 크림 소스는 생크림 없이 우유(와 치즈·밀가루)로 만드는 경우가 많아 우유도 둔다(레시피 영역 담당 결정)
			Map.entry("크림", List.of("크림", "우유")),
			// 방울토마토·토마토소스·토마토통조림·홀토마토·토마토페이스트는 그대로 맞는다
			Map.entry("토마토", List.of("토마토")),
			Map.entry("치즈", List.of("치즈", "모짜렐라", "모차렐라", "모짤렐라", "체다", "체더", "파마산", "파르메산",
					"파르미지아노", "그라나파다노", "페코리노", "리코타", "부라타", "보코치니", "마스카포네", "고다", "에담",
					"브리", "까망베르", "카망베르", "고르곤졸라", "에멘탈", "그뤼에르", "페타", "할루미", "코티지", "하바티",
					"몬테레이잭", "프로볼로네")),
			Map.entry("버터", List.of("버터")),
			Map.entry("마요네즈", List.of("마요네즈", "마요")),
			Map.entry("쌈장", List.of("쌈장")),
			Map.entry("굴소스", List.of("굴소스", "오이스터소스")),
			// 참치캔·참치통조림은 그대로 맞는다
			Map.entry("참치", List.of("참치", "튜나")),
			// 스팸은 런천미트 상품 이름이다. 같은 런천미트인 통조림햄·캔햄과 다른 상품 이름만 둔다(햄·햄버거패티는 다른 재료)
			Map.entry("스팸", List.of("스팸", "런천미트", "통조림햄", "캔햄", "리챔", "로스팜")),
			// 어묵탕·사각어묵은 그대로 맞는다. 맛살은 다른 재료
			Map.entry("어묵", List.of("어묵", "오뎅")));

	private static final int AMOUNT_SCALE = 3;

	private GeneratedRecipeValidator() {
	}

	static Recipe toRecipe(Long userId, RecipeAiRequest request, GeneratedRecipe generated) {
		return toRecipe(userId, request, generated, name -> Optional.empty());
	}

	/** @param catalogCategory 재료 이름이 사전 이름과 정확히 같을 때 그 사전 카테고리 */
	static Recipe toRecipe(Long userId, RecipeAiRequest request, GeneratedRecipe generated,
			Function<String, Optional<IngredientCategoryCode>> catalogCategory) {
		if (generated == null || generated.cookMinutes() == null || generated.ingredients() == null) {
			throw invalid();
		}
		Set<Long> fridgeIds = request.fridgeIngredients().stream()
				.map(RecipeAiRequest.FridgeItem::ingredientId)
				.collect(Collectors.toSet());
		Map<Long, IngredientCategoryCode> fridgeCategories = new HashMap<>();
		request.fridgeIngredients().stream().filter(f -> f.categoryCode() != null)
				.forEach(f -> fridgeCategories.put(f.ingredientId(), f.categoryCode()));

		List<RecipeIngredient> ingredients = new ArrayList<>();
		for (GeneratedRecipe.Ingredient item : generated.ingredients()) {
			if (item == null) {
				continue;
			}
			RecipeUnit unit = parseUnit(item.unit());
			if (unit == null) {
				continue;
			}
			Long ingredientId = fridgeIds.contains(item.fridgeIngredientId()) ? item.fridgeIngredientId() : null;
			if (ingredientId == null && !request.supplementEnabled() && !isWater(item.name())) {
				throw invalid();
			}
			RecipeIngredient line = toIngredient(ingredientId, item.name(), item.amount(), unit);
			IngredientCategoryCode category = catalogCategory.apply(line.name())
					.or(() -> Optional.ofNullable(fridgeCategories.get(ingredientId)))
					.or(() -> Optional.ofNullable(parseCategory(item.categoryCode())))
					.orElse(null);
			ingredients.add(line.withCategoryCode(category));
		}

		if (hasMissingTitleKeyword(generated.title(), ingredients)) {
			throw invalid();
		}

		try {
			return Recipe.create(userId, request.source(), generated.title(), request.servings(),
					generated.cookMinutes(), generated.tips(), request.customOptions(), ingredients,
					generated.steps());
		} catch (IllegalArgumentException e) {
			throw invalid();
		}
	}

	private static RecipeIngredient toIngredient(Long ingredientId, String name, BigDecimal amount, RecipeUnit unit) {
		BigDecimal normalized = unit == RecipeUnit.TO_TASTE || amount == null ? null : normalizeAmount(amount);
		try {
			return new RecipeIngredient(ingredientId, name, normalized, unit);
		} catch (IllegalArgumentException e) {
			throw invalid();
		}
	}

	/** 소수 셋째 자리로 반올림하고 끝의 0을 지운다. 300이 3E+2로 바뀌지 않게 정수는 소수 자리 0으로 둔다. */
	private static BigDecimal normalizeAmount(BigDecimal amount) {
		BigDecimal stripped = amount.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	/**
	 * 제목에 핵심 양념·주재료 키워드가 있는데 최종 재료 이름 어디에도 그 키워드나 같은 재료의 다른 이름이 없는지.
	 * ("돼지고기 카레 볶음"인데 카레가 재료에 없는 응답을 거른다.) "굴 소스"처럼 띄어 쓴 이름도 맞도록 공백은 빼고 비교한다.
	 */
	private static boolean hasMissingTitleKeyword(String title, List<RecipeIngredient> ingredients) {
		if (title == null) {
			return false;
		}
		String compactTitle = withoutSpaces(title);
		List<String> names = ingredients.stream()
				.map(RecipeIngredient::name)
				.filter(name -> name != null)
				.map(GeneratedRecipeValidator::withoutSpaces)
				.toList();
		return TITLE_KEYWORDS.entrySet().stream()
				.filter(entry -> compactTitle.contains(entry.getKey()))
				.anyMatch(entry -> names.stream()
						.noneMatch(name -> entry.getValue().stream().anyMatch(name::contains)));
	}

	private static String withoutSpaces(String text) {
		return text.replaceAll("\\s+", "");
	}

	/** 물인지. 물은 냉장고에 없어도 부족한 재료로 세지 않는다(장바구니에도 담지 않는다) */
	static boolean isWater(String name) {
		return name != null && WATER.equals(name.strip());
	}

	/** AI가 고른 카테고리 코드. 앞뒤 공백·대소문자는 맞춰 주고, 12개 코드에 없으면 null */
	private static IngredientCategoryCode parseCategory(String code) {
		if (code == null || code.isBlank()) {
			return null;
		}
		try {
			return IngredientCategoryCode.valueOf(code.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** 앞뒤 공백·대소문자는 맞춰 주고, 14개 코드에 없으면 null */
	private static RecipeUnit parseUnit(String unit) {
		if (unit == null || unit.isBlank()) {
			return null;
		}
		try {
			return RecipeUnit.valueOf(unit.strip().toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static BusinessException invalid() {
		return new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
	}
}
