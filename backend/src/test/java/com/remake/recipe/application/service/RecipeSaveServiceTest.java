package com.remake.recipe.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import com.remake.cart.application.port.in.AddCartItemsUseCase;
import com.remake.cart.application.port.in.RemoveRecipeCartItemsUseCase;
import com.remake.cart.domain.CartSource;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.recipe.application.port.in.GetSavedRecipesUseCase.SavedRecipes;
import com.remake.recipe.application.port.out.LoadRecipePort;
import com.remake.recipe.application.port.out.RecipeHeader;
import com.remake.recipe.application.port.out.SavedRecipeEntry;
import com.remake.recipe.application.port.out.SavedRecipePort;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.SavedRecipe;
import com.remake.recipe.domain.SavedRecipeFilter;
import com.remake.recipe.domain.SavedRecipeSort;
import com.remake.recipe.domain.UnsavedRecipeRetention;

/** 저장 목록(#681)과 미저장 내 레시피 즐겨찾기 자동 저장(#671) 단위 테스트. */
class RecipeSaveServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 12, 0);
	private static final Clock FIXED_CLOCK = Clock.fixed(NOW.atZone(KST).toInstant(), KST);

	@Test
	void 미저장_보관_기준은_72시간이고_빠른과_커스텀만_포함한다() {
		assertThat(UnsavedRecipeRetention.RETENTION_DAYS).isEqualTo(3);
		assertThat(UnsavedRecipeRetention.cutoff(NOW)).isEqualTo(NOW.minusDays(3));
		assertThat(UnsavedRecipeRetention.expiresAt(NOW)).isEqualTo(NOW.plusDays(3));
		assertThat(UnsavedRecipeRetention.ELIGIBLE_SOURCES)
				.containsExactlyInAnyOrder(RecipeSource.QUICK, RecipeSource.CUSTOM)
				.doesNotContain(RecipeSource.MEAL_PLAN);
	}

	@Test
	void 전체_목록은_저장과_미저장을_함께_매핑하고_만료시각을_내린다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, mock(GetFridgeUseCase.class),
				mock(EventTracker.class), mock(AddCartItemsUseCase.class));

		LocalDateTime cutoff = UnsavedRecipeRetention.cutoff(NOW);
		LocalDateTime expiresAt = NOW.plusDays(2);
		SavedRecipeEntry unsaved = new SavedRecipeEntry(20L, false, false, expiresAt);
		SavedRecipeEntry saved = new SavedRecipeEntry(10L, true, true, null);
		when(savedRecipePort.countAllVisible(1L, cutoff)).thenReturn(2L);
		when(savedRecipePort.findAllVisiblePage(1L, cutoff, SavedRecipeSort.SAVED_DESC, 0, 20, 2L))
				.thenReturn(new PageImpl<>(List.of(unsaved, saved), PageRequest.of(0, 20), 2L));
		when(loadRecipePort.loadHeaders(List.of(20L, 10L))).thenReturn(Map.of(
				20L, new RecipeHeader(20L, 1L, "양송이 크림 파스타", List.of("양송이", "생크림", "면", "마늘")),
				10L, new RecipeHeader(10L, 1L, "떡만두 미역국", List.of("미역", "만두"))));

		SavedRecipes result = service.getSavedRecipes(1L, SavedRecipeFilter.ALL, SavedRecipeSort.SAVED_DESC, 0, 20);

		assertThat(result.totalCount()).isEqualTo(2L);
		assertThat(result.items().getContent()).hasSize(2);
		assertThat(result.items().getContent().get(0).saved()).isFalse();
		assertThat(result.items().getContent().get(0).favorite()).isFalse();
		assertThat(result.items().getContent().get(0).expiresAt()).isEqualTo(expiresAt);
		assertThat(result.items().getContent().get(0).extraIngredientCount()).isEqualTo(1);
		assertThat(result.items().getContent().get(1).saved()).isTrue();
		assertThat(result.items().getContent().get(1).favorite()).isTrue();
		assertThat(result.items().getContent().get(1).expiresAt()).isNull();
	}

	@Test
	void 미저장_필터는_미저장_조회만_호출하고_totalCount는_전체_개수를_유지한다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, mock(GetFridgeUseCase.class),
				mock(EventTracker.class), mock(AddCartItemsUseCase.class));

		LocalDateTime cutoff = UnsavedRecipeRetention.cutoff(NOW);
		LocalDateTime expiresAt = NOW.plusDays(1);
		SavedRecipeEntry unsaved = new SavedRecipeEntry(20L, false, false, expiresAt);
		when(savedRecipePort.countAllVisible(1L, cutoff)).thenReturn(5L);
		when(savedRecipePort.findUnsavedPage(1L, cutoff, SavedRecipeSort.SAVED_ASC, 0, 20))
				.thenReturn(new PageImpl<>(List.of(unsaved), PageRequest.of(0, 20), 1L));
		when(loadRecipePort.loadHeaders(List.of(20L)))
				.thenReturn(Map.of(20L, new RecipeHeader(20L, 1L, "미저장 요리", List.of("계란"))));

		SavedRecipes result = service.getSavedRecipes(1L, SavedRecipeFilter.UNSAVED, SavedRecipeSort.SAVED_ASC, 0, 20);

		assertThat(result.totalCount()).isEqualTo(5L);
		assertThat(result.items().getTotalElements()).isEqualTo(1L);
		assertThat(result.items().getContent().get(0).saved()).isFalse();
		assertThat(result.items().getContent().get(0).expiresAt()).isEqualTo(expiresAt);
	}

	@Test
	void 미저장_내_레시피를_즐겨찾기하면_잠금후_자동저장하고_장바구니와_이벤트를_반영한다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		GetFridgeUseCase fridgeUseCase = mock(GetFridgeUseCase.class);
		EventTracker eventTracker = mock(EventTracker.class);
		AddCartItemsUseCase addCart = mock(AddCartItemsUseCase.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, fridgeUseCase, eventTracker,
				addCart);

		Recipe recipe = Recipe.restore(77L, 1L, RecipeSource.QUICK, "토마토 파스타", 2, 15, null, null,
				List.of(new RecipeIngredient(null, "토마토", new BigDecimal("2"), RecipeUnit.EA,
						IngredientCategoryCode.VEGETABLE)),
				List.of("볶는다"), NOW);
		when(savedRecipePort.find(1L, 77L)).thenReturn(Optional.empty());
		when(loadRecipePort.loadByIdAndUserId(77L, 1L)).thenReturn(Optional.of(recipe));
		when(savedRecipePort.insertIfAbsent(1L, 77L, NOW)).thenReturn(true);
		when(fridgeUseCase.getFridgeIngredients(1L, null, null, null)).thenReturn(List.of());
		when(addCart.add(eq(1L), eq(CartSource.OWN_RECIPE), anyList())).thenReturn(1);

		boolean result = service.setFavorite(1L, 77L, true);

		assertThat(result).isTrue();
		verify(savedRecipePort).lock(1L, 77L);
		verify(savedRecipePort).insertIfAbsent(1L, 77L, NOW);
		verify(addCart).add(eq(1L), eq(CartSource.OWN_RECIPE), anyList());
		verify(eventTracker).track(eq(EventName.RECIPE_SAVED), eq(Screen.RECIPE_DETAIL),
				eq(Map.of("recipe_id", 77L, "save_source", "own", "cart_added_count", 1)),
				any(EventTrackCommand.class));
		verify(savedRecipePort).updateFavorite(1L, 77L, true);
	}

	@Test
	void 미저장_남의_레시피를_즐겨찾기하면_RECIPE_NOT_FOUND다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, mock(GetFridgeUseCase.class),
				mock(EventTracker.class), mock(AddCartItemsUseCase.class));

		when(savedRecipePort.find(2L, 77L)).thenReturn(Optional.empty());
		when(loadRecipePort.loadByIdAndUserId(77L, 2L)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.setFavorite(2L, 77L, true))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.RECIPE_NOT_FOUND);
		verify(savedRecipePort, never()).insertIfAbsent(any(), any(), any());
		verify(savedRecipePort, never()).updateFavorite(any(), any(), eq(true));
	}

	@Test
	void 미저장_내_레시피의_즐겨찾기_끄기는_SAVED_RECIPE_NOT_FOUND다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, mock(GetFridgeUseCase.class),
				mock(EventTracker.class), mock(AddCartItemsUseCase.class));

		when(savedRecipePort.find(1L, 77L)).thenReturn(Optional.empty());
		when(loadRecipePort.existsByIdAndUserId(77L, 1L)).thenReturn(true);

		assertThatThrownBy(() -> service.setFavorite(1L, 77L, false))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.SAVED_RECIPE_NOT_FOUND);
	}

	@Test
	void 이미_저장된_레시피를_즐겨찾기하면_재저장하지_않고_상태만_바꾼다() {
		LoadRecipePort loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		EventTracker eventTracker = mock(EventTracker.class);
		AddCartItemsUseCase addCart = mock(AddCartItemsUseCase.class);
		RecipeSaveService service = createService(loadRecipePort, savedRecipePort, mock(GetFridgeUseCase.class),
				eventTracker, addCart);

		when(savedRecipePort.find(1L, 77L)).thenReturn(Optional.of(new SavedRecipe(77L, false, NOW)));

		assertThat(service.setFavorite(1L, 77L, true)).isTrue();
		verify(savedRecipePort, never()).insertIfAbsent(any(), any(), any());
		verify(addCart, never()).add(any(), any(), any());
		verify(eventTracker, never()).track(any(), any(), any(), any());
		verify(savedRecipePort).updateFavorite(1L, 77L, true);
	}

	private static RecipeSaveService createService(LoadRecipePort loadRecipePort, SavedRecipePort savedRecipePort,
			GetFridgeUseCase fridgeUseCase, EventTracker eventTracker, AddCartItemsUseCase addCart) {
		return new RecipeSaveService(loadRecipePort, savedRecipePort, fridgeUseCase, eventTracker, addCart,
				mock(GetIngredientCatalogUseCase.class), FIXED_CLOCK, mock(RemoveRecipeCartItemsUseCase.class));
	}
}
