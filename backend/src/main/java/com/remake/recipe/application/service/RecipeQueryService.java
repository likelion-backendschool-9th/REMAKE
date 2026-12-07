package com.remake.recipe.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecentRecipesUseCase;
import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.application.port.in.GetRecipeListItemsUseCase;
import com.remake.recipe.application.port.in.GetRecipeUseCase;
import com.remake.recipe.application.port.in.RecipeListItem;
import com.remake.recipe.application.port.out.LoadRecipePort;
import com.remake.recipe.application.port.out.RecipeHeader;
import com.remake.recipe.application.port.out.SavedRecipePort;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.SavedRecipe;
import com.remake.share.application.port.in.CheckRecipeSharedThisWeekUseCase;

import lombok.RequiredArgsConstructor;

/** 레시피 상세(API 30), 최근 미저장 레시피 조회, 다른 영역용 목록 한 줄 읽기·재료 요약 일괄 읽기. */
@Service
@RequiredArgsConstructor
class RecipeQueryService implements GetRecipeUseCase, GetRecentRecipesUseCase, GetRecipeListItemsUseCase,
		GetRecipeIngredientSummariesUseCase {

	private static final List<RecipeSource> RECENT_SOURCES = List.of(RecipeSource.QUICK, RecipeSource.CUSTOM);
	private static final int RECENT_LIMIT = 30;

	private final LoadRecipePort loadRecipePort;
	private final SavedRecipePort savedRecipePort;
	private final CheckRecipeSharedThisWeekUseCase checkRecipeSharedThisWeekUseCase;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public RecipeDetail getRecipe(Long userId, Long recipeId) {
		SavedRecipe saved = savedRecipePort.find(userId, recipeId).orElse(null);
		Recipe recipe = (saved != null ? loadRecipePort.loadById(recipeId)
				: loadRecipePort.loadByIdAndUserId(recipeId, userId))
				.orElseThrow(() -> new BusinessException(ErrorCode.RECIPE_NOT_FOUND));
		// 공유는 내가 만든 레시피만(남에게서 저장한 레시피는 공유 불가), 같은 주 공개/숨김 글이 있으면 중복 금지(삭제 후 재공유 허용, #564)
		boolean shareable = recipe.userId().equals(userId)
				&& !checkRecipeSharedThisWeekUseCase.isSharedThisWeek(recipeId);
		return new RecipeDetail(recipe, saved != null, saved != null && saved.favorite(), shareable);
	}

	@Override
	@Transactional(readOnly = true)
	public RecentRecipes getRecentRecipes(Long userId) {
		LocalDateTime since = LocalDateTime.now(clock).minusDays(RETENTION_DAYS);
		List<RecentRecipeItem> items = loadRecipePort.loadRecentUnsaved(userId, RECENT_SOURCES, since, RECENT_LIMIT)
				.stream()
				.map(record -> {
					IngredientSummary summary = IngredientSummary.of(record.ingredientNames());
					return new RecentRecipeItem(record.recipeId(), record.title(), summary.summary(),
							summary.extraCount(), record.createdAt(), record.createdAt().plusDays(RETENTION_DAYS));
				})
				.toList();
		return new RecentRecipes(RETENTION_DAYS, items);
	}

	@Override
	@Transactional(readOnly = true)
	public Map<Long, RecipeListItem> getListItems(Long userId, Collection<Long> recipeIds) {
		if (recipeIds.isEmpty()) {
			return Map.of();
		}
		Map<Long, Boolean> favorites = savedRecipePort.findFavorites(userId, recipeIds);
		Map<Long, RecipeListItem> items = new LinkedHashMap<>();
		loadRecipePort.loadHeaders(recipeIds).values().stream()
				.filter(h -> userId.equals(h.userId()) || favorites.containsKey(h.recipeId()))
				.forEach(h -> items.put(h.recipeId(), toListItem(h, favorites.getOrDefault(h.recipeId(), false))));
		return items;
	}

	@Override
	@Transactional(readOnly = true)
	public Map<Long, IngredientSummary> getIngredientSummaries(Collection<Long> recipeIds) {
		if (recipeIds.isEmpty()) {
			return Map.of();
		}
		// 레시피 행 1번 + 재료 줄 1번. 공개 여부는 부르는 쪽(공유)이 확인했다
		Map<Long, IngredientSummary> summaries = new LinkedHashMap<>();
		loadRecipePort.loadHeaders(recipeIds).values()
				.forEach(h -> summaries.put(h.recipeId(), IngredientSummary.of(h.ingredientNames())));
		return summaries;
	}

	static RecipeListItem toListItem(RecipeHeader header, boolean favorite) {
		IngredientSummary summary = IngredientSummary.of(header.ingredientNames());
		return new RecipeListItem(header.recipeId(), header.title(), summary.summary(), summary.extraCount(),
				favorite);
	}
}
