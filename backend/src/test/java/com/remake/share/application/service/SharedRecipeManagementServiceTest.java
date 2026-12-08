package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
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
	private final GetSavedRecipesUseCase savedRecipes = mock(GetSavedRecipesUseCase.class);
	private final GetRecipeIngredientSummariesUseCase summaries = mock(GetRecipeIngredientSummariesUseCase.class);
	// 숨김 정책 시행 뒤: HIDDEN 글은 제목과 재료 요약을 가린다
	private final Clock clock = Clock.fixed(LocalDate.of(2027, 6, 1).atStartOfDay(KST).toInstant(), KST);
	private final SharedRecipeManagementService service = new SharedRecipeManagementService(posts,
			mock(SharedRecipePhotoDeletionPort.class), mock(SharedRecipePhotoDeletionService.class), clock,
			new HiddenSharedRecipePolicy(true, LocalDate.of(2027, 1, 1), clock), mock(CheckUserSanctionUseCase.class),
			savedRecipes, summaries);

	@Test
	void 재료요약은_페이지의_중복없는_원본id로_한번만_읽고_같은원본의_숨김글은_글마다_가린다() {
		// 같은 원본을 다른 주에 다시 공유하면 공개 글과 숨긴 글이 같은 원본(30)을 가리킬 수 있다
		when(posts.loadMine(1L, MySharedRecipeSort.SHARED_DESC, 0, 20)).thenReturn(new PageImpl<>(List.of(
				post(4L, 30L, SharedRecipe.Status.VISIBLE), post(3L, 10L, SharedRecipe.Status.VISIBLE),
				post(2L, 30L, SharedRecipe.Status.HIDDEN), post(1L, 30L, SharedRecipe.Status.VISIBLE))));
		when(summaries.getOwnIngredientSummaries(1L, List.of(30L, 10L))).thenReturn(Map.of(
				30L, new IngredientSummary("미역 · 냉동 만두 · 두부", 3), 10L, new IngredientSummary("양파", 0)));

		var items = service.getMine(1L, 0, 20).content();

		assertThat(items).extracting(Item::id).containsExactly(4L, 3L, 2L, 1L);
		assertThat(items).extracting(Item::title).containsExactly("공유 제목 4", "공유 제목 3", null, "공유 제목 1");
		assertThat(items).extracting(Item::ingredientSummary)
				.containsExactly("미역 · 냉동 만두 · 두부", "양파", null, "미역 · 냉동 만두 · 두부");
		assertThat(items).extracting(Item::extraIngredientCount).containsExactly(3, 0, null, 3);
		// 즐겨찾기와 재료 요약이 같은 id 목록을 쓰고, 재료 요약은 소유자 기준 조회로 한 번만 읽는다
		verify(savedRecipes).getFavorites(1L, List.of(30L, 10L));
		verify(summaries, times(1)).getOwnIngredientSummaries(anyLong(), any());
		verify(summaries).getOwnIngredientSummaries(1L, List.of(30L, 10L));
		// 공개 글 전용(소유자 확인 없음) 조회는 쓰지 않는다
		verifyNoMoreInteractions(summaries);
	}

	@Test
	void 재료줄이_없는_원본은_랭킹과_같이_빈요약이고_null이_아니다() {
		// 원본은 loadMine이 내 레시피와 조인해 읽어 늘 있다. 재료 조회 결과에 없으면 재료 줄이 없는 레시피다
		when(posts.loadMine(1L, MySharedRecipeSort.SHARED_DESC, 0, 20))
				.thenReturn(new PageImpl<>(List.of(post(4L, 30L, SharedRecipe.Status.VISIBLE))));
		when(summaries.getOwnIngredientSummaries(1L, List.of(30L))).thenReturn(Map.of());

		Item item = service.getMine(1L, 0, 20).content().getFirst();

		assertThat(item.title()).isEqualTo("공유 제목 4");
		assertThat(item.ingredientSummary()).isEmpty();
		assertThat(item.extraIngredientCount()).isZero();
	}

	private static SharedRecipe post(Long id, Long recipeId, SharedRecipe.Status status) {
		return new SharedRecipe(id, recipeId, "공유 제목 " + id, "photo-" + id, status, SHARED_AT, null);
	}
}
