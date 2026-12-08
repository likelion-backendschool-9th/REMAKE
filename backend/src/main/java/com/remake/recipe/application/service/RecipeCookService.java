package com.remake.recipe.application.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.ConsumeIngredientCommand;
import com.remake.ingredient.application.port.in.ConsumeIngredientGroupUseCase;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.domain.ConsumeVia;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.FridgeIngredientGroup;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientLogType;
import com.remake.mealplan.application.port.in.MarkMealSlotCookedUseCase;
import com.remake.recipe.application.port.in.CookRecipeUseCase;
import com.remake.recipe.application.port.in.GetRecipeUseCase;
import com.remake.recipe.domain.ConvertedAmount;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;

import lombok.RequiredArgsConstructor;

/**
 * 요리 후 재료 차감 미리보기(API 31)와 요리 완료(API 32).
 * 차감·기록·E25는 냉장고 영역의 ConsumeIngredientGroupUseCase가 하고(이 트랜잭션에 합류), 여기서는 E49 cook_completed만 남긴다.
 * 냉장고 재료는 냉장고 목록(API 12)과 같은 묶음 단위로 다룬다(#614): ingredientId는 묶음 대표(가장 먼저 등록된 원본) id,
 * remainingAmount는 묶음 남은 양의 합이고, 차감은 묶음의 원본을 먼저 등록된 것부터 뺀다.
 */
@Service
@RequiredArgsConstructor
class RecipeCookService implements CookRecipeUseCase {

	private final GetRecipeUseCase getRecipeUseCase;
	private final GetFridgeUseCase getFridgeUseCase;
	private final GetIngredientVolumeWeightUseCase getIngredientVolumeWeightUseCase;
	private final ConsumeIngredientGroupUseCase consumeIngredientGroupUseCase;
	private final MarkMealSlotCookedUseCase markMealSlotCookedUseCase;
	private final EventTracker eventTracker;

	@Override
	@Transactional(readOnly = true)
	public List<PreviewItem> preview(Long userId, Long recipeId) {
		return previewOf(userId, getRecipeUseCase.getRecipe(userId, recipeId).recipe());
	}

	@Override
	@Transactional
	public int cook(Long userId, Long recipeId, List<CookItem> items, Long mealPlanSlotId) {
		if (items == null || items.stream().anyMatch(i -> i == null || i.ingredientId() == null || i.amount() == null)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		Recipe recipe = getRecipeUseCase.getRecipe(userId, recipeId).recipe();
		// 내 냉장고에 지금 있는 재료인지 먼저 본다(다른 사용자의 재료, 이미 다 써서 지운 재료). 확인 뒤 다른 요청이 먼저 다 쓰면
		// 차감 때 INGREDIENT_NOT_FOUND가 난다(errors.md "Cook deduction pressed twice").
		// 원본 id 어느 것이 와도 그 묶음의 대표 id로 바꿔 보고, 같은 묶음이 두 번 오면 거절한다(#614)
		Map<Long, Long> representativeOf = new HashMap<>();
		for (FridgeIngredientGroup group : getFridgeUseCase.getFridgeIngredientGroups(userId, null, null, null)) {
			Long representativeId = group.representative().ingredient().id();
			group.ingredientIds().forEach(id -> representativeOf.put(id, representativeId));
		}
		Set<Long> groups = new HashSet<>();
		for (CookItem item : items) {
			if (item.amount().signum() <= 0) {
				throw new BusinessException(ErrorCode.COOK_ITEM_INVALID);
			}
			Long representativeId = representativeOf.get(item.ingredientId());
			if (representativeId == null || !groups.add(representativeId)) {
				throw new BusinessException(ErrorCode.COOK_ITEM_INVALID);
			}
		}

		// adjusted_count: 미리보기가 정한 양과 다르게 차감한 재료 수(미리보기가 양을 정하지 못한 재료 포함)
		Map<Long, BigDecimal> suggested = previewOf(userId, recipe).stream()
				.filter(p -> p.amount() != null)
				.collect(Collectors.toMap(PreviewItem::ingredientId, PreviewItem::amount));
		long adjusted = items.stream()
				.filter(i -> !suggested.containsKey(representativeOf.get(i.ingredientId()))
						|| suggested.get(representativeOf.get(i.ingredientId())).compareTo(i.amount()) != 0)
				.count();

		// 식단 칸을 재료보다 먼저 잠근다. 식단표 덮어쓰기 저장은 칸을 잠근 뒤 새 레시피 재료로 냉장고 재료 행을 참조하므로,
		// 재료를 먼저 잠그면 두 트랜잭션이 서로를 기다릴 수 있다(교착)
		if (mealPlanSlotId != null) {
			markMealSlotCookedUseCase.markCooked(userId, mealPlanSlotId, recipe.id());
		}
		// 여러 요청이 같은 재료를 잠글 때 순서가 엇갈리지 않게 묶음 대표 id 순으로 뺀다(묶음 안의 원본은 id 순으로 잠근다)
		items.stream().sorted(Comparator.comparing(item -> representativeOf.get(item.ingredientId()))).forEach(item ->
				consumeIngredientGroupUseCase.consumeIngredientGroup(new ConsumeIngredientCommand(userId,
						item.ingredientId(), IngredientLogType.USED, item.amount(), ConsumeVia.COOK)));
		eventTracker.track(EventName.COOK_COMPLETED, Screen.COOK_DEDUCT, Map.of(
				"recipe_id", recipe.id(),
				"deducted_count", items.size(),
				"adjusted_count", adjusted,
				"from_meal_plan", mealPlanSlotId != null), EventTrackCommand.ofUser(userId));
		return items.size();
	}

	/**
	 * 레시피 재료마다 냉장고 목록의 한 줄(묶음, #614)과 짝짓는다. 같은 이름의 소비기한 안 묶음이 여러 개면 단위를 환산할 수 있는 묶음을
	 * 우선 고르고(여럿이면 소비기한이 가장 빠른 것), 환산 가능한 묶음이 없으면 소비기한이 가장 빠른 묶음을 고른다(#588).
	 * 부피↔무게는 재료 계량 환산표(g/ml, #610)가 있으면 근사 환산한다. 같은 냉장고 재료에 두 줄이 걸리면 양을 더한다(하나라도 못 바꾸면 null).
	 */
	private List<PreviewItem> previewOf(Long userId, Recipe recipe) {
		// 소비기한이 빠른 순(GetFridgeUseCase 정렬)을 유지해 이름별로 모은다. 지난 재료는 없는 것으로 본다("바로 가능"과 같음)
		Map<String, List<FridgeIngredientGroup>> byName = new LinkedHashMap<>();
		for (FridgeIngredientGroup group : getFridgeUseCase.getFridgeIngredientGroups(userId, null, null, null)) {
			if (group.representative().dDay() < 0) {
				continue;
			}
			byName.computeIfAbsent(group.representative().ingredient().name().strip(), ignored -> new ArrayList<>())
					.add(group);
		}
		Set<String> matchedNames = recipe.ingredients().stream()
				.filter(RecipeCookService::deductible)
				.map(line -> line.name().strip())
				.filter(byName::containsKey)
				.collect(Collectors.toSet());
		Map<String, BigDecimal> gramsPerMlByName = matchedNames.isEmpty() ? Map.of()
				: getIngredientVolumeWeightUseCase.findGramsPerMl(matchedNames);

		Map<Long, PreviewItem> items = new LinkedHashMap<>();
		for (RecipeIngredient line : recipe.ingredients()) {
			if (!deductible(line)) {
				continue;
			}
			String name = line.name().strip();
			List<FridgeIngredientGroup> candidates = byName.get(name);
			if (candidates == null || candidates.isEmpty()) {
				continue;
			}
			PreviewItem item = toPreviewItem(candidates, line, gramsPerMlByName.get(name));
			items.merge(item.ingredientId(), item, RecipeCookService::sum);
		}
		return items.values().stream().map(RecipeCookService::capped).toList();
	}

	private static PreviewItem toPreviewItem(List<FridgeIngredientGroup> candidates, RecipeIngredient line,
			BigDecimal gramsPerMl) {
		for (FridgeIngredientGroup group : candidates) {
			FridgeIngredient candidate = group.representative();
			Ingredient ingredient = candidate.ingredient();
			Optional<ConvertedAmount> converted = UnitConversion.convertWithGramsPerMl(line.amount(), line.unit(),
					ingredient.unit(), gramsPerMl);
			if (converted.isPresent()) {
				return new PreviewItem(ingredient.id(), ingredient.name(), candidate.category().code(),
						candidate.imageUrl(), converted.get().amount(), ingredient.unit(),
						group.amount(), converted.get().approximate());
			}
		}
		FridgeIngredientGroup group = candidates.getFirst();
		FridgeIngredient fallback = group.representative();
		Ingredient ingredient = fallback.ingredient();
		return new PreviewItem(ingredient.id(), ingredient.name(), fallback.category().code(),
				fallback.imageUrl(), null, ingredient.unit(), group.amount(), false);
	}

	/** 물(#158)·꼬집·약간·양 없는 재료는 차감하지 않는다(domain-rules "Units"). */
	private static boolean deductible(RecipeIngredient line) {
		return line.amount() != null && line.unit() != RecipeUnit.PINCH && line.unit() != RecipeUnit.TO_TASTE
				&& !GeneratedRecipeValidator.isWater(line.name());
	}

	private static PreviewItem sum(PreviewItem a, PreviewItem b) {
		if (a.amount() == null || b.amount() == null) {
			return new PreviewItem(a.ingredientId(), a.name(), a.categoryCode(), a.imageUrl(), null, a.unit(),
					a.remainingAmount(), false);
		}
		return new PreviewItem(a.ingredientId(), a.name(), a.categoryCode(), a.imageUrl(), a.amount().add(b.amount()),
				a.unit(), a.remainingAmount(), a.approximate() || b.approximate());
	}

	/** 남은 양을 넘지 않게 한다. 반올림으로 0이 되면(아주 적은 양) 사용자가 정하게 null로 둔다. */
	private static PreviewItem capped(PreviewItem item) {
		BigDecimal amount = item.amount();
		boolean approximate = item.approximate();
		if (amount != null) {
			if (amount.signum() == 0) {
				amount = null;
				approximate = false;
			} else {
				amount = amount.min(item.remainingAmount()).stripTrailingZeros();
			}
		}
		return Objects.equals(amount, item.amount()) && approximate == item.approximate() ? item
				: new PreviewItem(item.ingredientId(), item.name(), item.categoryCode(), item.imageUrl(), amount,
						item.unit(), item.remainingAmount(), approximate);
	}
}
