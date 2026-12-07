package com.remake.recipe.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.remake.recipe.application.port.in.GetRecentRecipesUseCase;
import com.remake.recipe.application.port.out.LoadRecipePort;
import com.remake.recipe.application.port.out.RecentRecipeRecord;
import com.remake.recipe.application.port.out.SavedRecipePort;
import com.remake.recipe.domain.RecipeSource;
import com.remake.share.application.port.in.CheckRecipeSharedThisWeekUseCase;

class RecipeQueryServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-07T09:00:00Z"), KST); // 2026-12-07 18:00 KST

	private LoadRecipePort loadRecipePort;
	private RecipeQueryService service;

	@BeforeEach
	void setUp() {
		loadRecipePort = mock(LoadRecipePort.class);
		SavedRecipePort savedRecipePort = mock(SavedRecipePort.class);
		CheckRecipeSharedThisWeekUseCase checkShared = mock(CheckRecipeSharedThisWeekUseCase.class);
		service = new RecipeQueryService(loadRecipePort, savedRecipePort, checkShared, FIXED_CLOCK);
	}

	@Test
	void 최근_미저장_레시피는_3일_기준과_재료_요약_만료시각을_계산해_돌려준다() {
		LocalDateTime expectedSince = LocalDateTime.of(2026, 12, 4, 18, 0);
		LocalDateTime createdAt = LocalDateTime.of(2026, 12, 6, 12, 30);
		when(loadRecipePort.loadRecentUnsaved(eq(10L), eq(List.of(RecipeSource.QUICK, RecipeSource.CUSTOM)),
				eq(expectedSince), eq(30)))
				.thenReturn(List.of(new RecentRecipeRecord(42L, "김치돼지볶음",
						List.of("돼지고기", "김치", "두부", "대파", "양파"), createdAt)));

		GetRecentRecipesUseCase.RecentRecipes result = service.getRecentRecipes(10L);

		assertThat(result.retentionDays()).isEqualTo(3);
		assertThat(result.items()).hasSize(1);
		GetRecentRecipesUseCase.RecentRecipeItem item = result.items().get(0);
		assertThat(item.recipeId()).isEqualTo(42L);
		assertThat(item.title()).isEqualTo("김치돼지볶음");
		assertThat(item.ingredientSummary()).isEqualTo("돼지고기 · 김치 · 두부");
		assertThat(item.extraIngredientCount()).isEqualTo(2);
		assertThat(item.createdAt()).isEqualTo(createdAt);
		assertThat(item.expiresAt()).isEqualTo(LocalDateTime.of(2026, 12, 9, 12, 30));
		verify(loadRecipePort).loadRecentUnsaved(10L, List.of(RecipeSource.QUICK, RecipeSource.CUSTOM), expectedSince,
				30);
	}

	@Test
	void 최근_미저장_레시피가_없으면_빈_목록을_돌려준다() {
		LocalDateTime expectedSince = LocalDateTime.of(2026, 12, 4, 18, 0);
		when(loadRecipePort.loadRecentUnsaved(10L, List.of(RecipeSource.QUICK, RecipeSource.CUSTOM), expectedSince, 30))
				.thenReturn(List.of());

		GetRecentRecipesUseCase.RecentRecipes result = service.getRecentRecipes(10L);

		assertThat(result.retentionDays()).isEqualTo(3);
		assertThat(result.items()).isEmpty();
	}
}
