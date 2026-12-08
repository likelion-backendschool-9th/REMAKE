package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.application.port.in.GetSavedRecipesUseCase;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.GetMySharedRecipesUseCase.Item;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;
import com.remake.share.domain.MySharedRecipeSort;
import com.remake.share.domain.SharedRecipe;

class SharedRecipeManagementServiceTest {
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final LocalDateTime SHARED_AT = LocalDateTime.of(2026, 12, 1, 10, 0);

	private final ManageSharedRecipePort posts = mock(ManageSharedRecipePort.class);
	private final GetRecipeIngredientSummariesUseCase summaries = mock(GetRecipeIngredientSummariesUseCase.class);
	private final Clock clock = Clock.fixed(LocalDate.of(2027, 6, 1).atStartOfDay(KST).toInstant(), KST);
	private final SharedRecipeManagementService service = new SharedRecipeManagementService(posts,
			mock(SharedRecipePhotoDeletionPort.class), mock(SharedRecipePhotoDeletionService.class), clock,
			new HiddenSharedRecipePolicy(true, LocalDate.of(2027, 1, 1), clock), mock(CheckUserSanctionUseCase.class),
			mock(GetSavedRecipesUseCase.class), summaries);

	@Test
	void 재료요약은_페이지의_중복없는_원본id로_한번만_읽고_숨김글의_원본id는_넘기지않는다() {
		// 같은 원본을 다른 주에 다시 공유하면 두 글이 같은 원본을 가리킨다
		when(posts.loadMine(1L, MySharedRecipeSort.SHARED_DESC, 0, 20)).thenReturn(new PageImpl<>(List.of(
				post(4L, 30L, SharedRecipe.Status.VISIBLE), post(3L, 10L, SharedRecipe.Status.VISIBLE),
				post(2L, 40L, SharedRecipe.Status.HIDDEN), post(1L, 30L, SharedRecipe.Status.VISIBLE))));
		when(summaries.getIngredientSummaries(List.of(30L, 10L))).thenReturn(Map.of(
				30L, new IngredientSummary("미역 · 냉동 만두 · 두부", 3), 10L, new IngredientSummary("양파", 0)));

		var items = service.getMine(1L, 0, 20).content();

		assertThat(items).extracting(Item::id).containsExactly(4L, 3L, 2L, 1L);
		assertThat(items).extracting(Item::ingredientSummary)
				.containsExactly("미역 · 냉동 만두 · 두부", "양파", null, "미역 · 냉동 만두 · 두부");
		assertThat(items).extracting(Item::extraIngredientCount).containsExactly(3, 0, null, 3);
		verify(summaries, times(1)).getIngredientSummaries(any());
		verify(summaries).getIngredientSummaries(List.of(30L, 10L));
	}

	@Test
	void 가린_숨김글만_있으면_재료요약을_조회하지않는다() {
		when(posts.loadMine(1L, MySharedRecipeSort.SHARED_DESC, 0, 20))
				.thenReturn(new PageImpl<>(List.of(post(2L, 40L, SharedRecipe.Status.HIDDEN))));

		var item = service.getMine(1L, 0, 20).content().getFirst();

		assertThat(item.title()).isNull();
		assertThat(item.ingredientSummary()).isNull();
		assertThat(item.extraIngredientCount()).isNull();
		verify(summaries, times(0)).getIngredientSummaries(any());
	}

	private static SharedRecipe post(Long id, Long recipeId, SharedRecipe.Status status) {
		return new SharedRecipe(id, recipeId, "공유 제목 " + id, "photo-" + id, status, SHARED_AT, null);
	}
}
