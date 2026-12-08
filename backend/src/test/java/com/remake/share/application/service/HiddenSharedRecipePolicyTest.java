package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.domain.PageImpl;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.StoreSharedRecipePhotoUseCase;
import com.remake.share.application.port.out.LoadSharedRecipePort;
import com.remake.share.domain.MySharedRecipeSort;
import com.remake.share.domain.SharedRecipe;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.recipe.application.port.in.GetRecipeSaveStateUseCase;
import com.remake.recipe.application.port.in.GetSavedRecipesUseCase;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import org.junit.jupiter.api.Test;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;

class HiddenSharedRecipePolicyTest {
	private static final LocalDate RESTRICTIONS_ON = LocalDate.of(2027, 1, 1);
	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private static HiddenSharedRecipePolicy policy(boolean enabled, LocalDate on, Clock clock) {
		return new HiddenSharedRecipePolicy(enabled, on, clock);
	}

	@Test
	void 시행전에는_자동정리를_실행하지않는다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		var management = mock(ManageSharedRecipePort.class);
		var pending = mock(SharedRecipePhotoDeletionPort.class);
		var cleanup = mock(SharedRecipePhotoDeletionService.class);
		var clock = mock(Clock.class);
		var service = new HiddenSharedRecipeExpiryService(
				policy(false, RESTRICTIONS_ON, clock), management, posts, pending, cleanup, clock);
		assertThat(service.expire()).isZero();
		verifyNoInteractions(posts, management, pending, cleanup, clock);
	}

	@Test
	void 근거없는_기존숨김행이_있으면_활성화한_서버를_시작하지않는다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		when(posts.countUnresolvedHiddenPosts()).thenReturn(1L);
		assertThatThrownBy(() -> new HiddenSharedRecipeRetentionReadiness(
				policy(true, RESTRICTIONS_ON, Clock.system(KST)), posts).run(null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("최초 숨김 시각");
	}

	@Test
	void 시행전에는_기존행_보정을_강요하지않으며_시행시_보정완료는_통과한다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		new HiddenSharedRecipeRetentionReadiness(policy(false, RESTRICTIONS_ON, Clock.system(KST)), posts).run(null);
		verifyNoInteractions(posts);
		when(posts.countUnresolvedHiddenPosts()).thenReturn(0L);
		new HiddenSharedRecipeRetentionReadiness(
				policy(true, RESTRICTIONS_ON, Clock.system(KST)), posts).run(null);
	}
	@Test
	void 시행전_목록은_기존숨김제목과_삭제권한을_유지하고_시행후에는_제한한다() {
		var posts = mock(ManageSharedRecipePort.class);
		var hidden = new SharedRecipe(10L, 20L, "비공개 제목", "photo", SharedRecipe.Status.HIDDEN,
				LocalDateTime.of(2026, 12, 1, 10, 0), null);
		when(posts.loadMine(1L, MySharedRecipeSort.SHARED_DESC, 0, 20)).thenReturn(new PageImpl<>(List.of(hidden)));
		var pending = mock(SharedRecipePhotoDeletionPort.class);
		var cleanup = mock(SharedRecipePhotoDeletionService.class);
		var sanctions = mock(CheckUserSanctionUseCase.class);
		var savedRecipes = mock(GetSavedRecipesUseCase.class);
		var summaries = mock(GetRecipeIngredientSummariesUseCase.class);
		when(summaries.getIngredientSummaries(List.of(20L)))
				.thenReturn(Map.of(20L, new IngredientSummary("양파 · 당근 · 감자", 2)));
		var clockBefore = Clock.fixed(LocalDate.of(2026, 12, 2).atStartOfDay(KST).toInstant(), KST);
		var before = new SharedRecipeManagementService(posts, pending, cleanup, clockBefore,
				policy(true, RESTRICTIONS_ON, clockBefore), sanctions, savedRecipes, summaries)
				.getMine(1L, 0, 20).content().getFirst();
		assertThat(before.title()).isEqualTo("비공개 제목"); assertThat(before.canDelete()).isTrue();
		assertThat(before.canEdit()).isFalse();
		// 재료 요약은 제목과 같은 조건으로 가린다(#701). 시행 전에는 제목처럼 보인다
		assertThat(before.ingredientSummary()).isEqualTo("양파 · 당근 · 감자");
		assertThat(before.extraIngredientCount()).isEqualTo(2);
		var clockAfter = Clock.fixed(LocalDate.of(2027, 6, 1).atStartOfDay(KST).toInstant(), KST);
		var after = new SharedRecipeManagementService(posts, pending, cleanup, clockAfter,
				policy(true, RESTRICTIONS_ON, clockAfter), sanctions, savedRecipes, summaries)
				.getMine(1L, 0, 20).content().getFirst();
		assertThat(after.title()).isNull(); assertThat(after.imageUrl()).isNull();
		assertThat(after.canDelete()).isFalse(); assertThat(after.canEdit()).isFalse();
		assertThat(after.ingredientSummary()).isNull(); assertThat(after.extraIngredientCount()).isNull();
		// 가린 글의 원본 id는 요약 조회에 넘기지 않는다(시행 전 한 번만 불림)
		verify(summaries, times(1)).getIngredientSummaries(any());
	}

	@Test
	void 숨김상세_작성자는_안내용403_타인은404이고_저장상태나_냉장고를_조회하지않는다() {
		var posts = mock(LoadSharedRecipePort.class);
		var recipes = mock(GetRecipeForSharingUseCase.class);
		var saves = mock(GetRecipeSaveStateUseCase.class);
		var fridge = mock(GetFridgeUseCase.class);
		var sanctions = mock(CheckUserSanctionUseCase.class);
		when(posts.findById(10L)).thenReturn(Optional.of(new SharedRecipe(10L, 20L, "비공개 제목", "photo",
				SharedRecipe.Status.HIDDEN, LocalDateTime.of(2026, 12, 1, 10, 0), null)));
		var recipe = mock(Recipe.class); when(recipe.userId()).thenReturn(1L);
		when(recipes.getSharedContent(20L)).thenReturn(recipe);
		var clock = Clock.fixed(LocalDate.of(2027, 6, 1).atStartOfDay(KST).toInstant(), KST);
		var service = new SharedRecipeQueryService(posts, recipes, saves, fridge,
				policy(true, RESTRICTIONS_ON, clock), sanctions);
		assertThatThrownBy(() -> service.getDetail(1L, 10L)).isInstanceOfSatisfying(BusinessException.class, error -> {
			assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN);
			assertThat(error.getDetails()).containsEntry("status", "HIDDEN").containsEntry("canDelete", false).containsEntry("canEdit", false).hasSize(3);
		});
		assertThatThrownBy(() -> service.getDetail(2L, 10L)).isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.SHARED_RECIPE_NOT_FOUND));
		verifyNoInteractions(saves, fridge, sanctions);
	}

	@Test
	void 설정이_되돌아가도_이미_정리된숨김글의_본문과_삭제권한은_복원하지않는다() {
		var purged = new SharedRecipe(10L, 20L, null, null, SharedRecipe.Status.HIDDEN,
				LocalDateTime.of(2026, 12, 1, 10, 0), null);
		assertThat(policy(false, RESTRICTIONS_ON, Clock.system(KST)).restricts(purged)).isTrue();
	}

	@Test
	void 숨김수정은_설정과_정리여부에따라_거절하며_제재와_사진저장보다_먼저_검사한다() {
		for (boolean restrictionsActive : List.of(false, true)) {
			for (boolean purged : List.of(false, true)) {
				var posts = mock(ManageSharedRecipePort.class);
				var photos = mock(StoreSharedRecipePhotoUseCase.class);
				var pending = mock(SharedRecipePhotoDeletionPort.class);
				var cleanup = mock(SharedRecipePhotoDeletionService.class);
				var sanctions = mock(CheckUserSanctionUseCase.class);
				var instant = (restrictionsActive ? LocalDate.of(2027, 6, 1) : LocalDate.of(2026, 12, 2))
						.atStartOfDay(KST).toInstant();
				var clock = Clock.fixed(instant, KST);
				when(posts.lockOwned(1L, 10L)).thenReturn(Optional.of(new SharedRecipe(10L, 20L,
						purged ? null : "비공개 제목", purged ? null : "photo", SharedRecipe.Status.HIDDEN,
						LocalDateTime.of(2026, 12, 1, 10, 0), null)));
				var service = new SharedRecipeEditingService(posts, photos, pending, cleanup, sanctions,
						policy(true, RESTRICTIONS_ON, clock), clock);
				assertThatThrownBy(() -> service.update(1L, 10L, "변경", null))
						.isInstanceOfSatisfying(BusinessException.class, error -> {
							assertThat(error.getErrorCode()).isEqualTo(restrictionsActive || purged
									? ErrorCode.FORBIDDEN : ErrorCode.SHARED_RECIPE_NOT_FOUND);
							if (restrictionsActive || purged) {
								assertThat(error.getDetails()).containsEntry("status", "HIDDEN")
										.containsEntry("canEdit", false).containsEntry("canDelete", false).hasSize(3);
							}
						});
				verifyNoInteractions(photos, pending, cleanup, sanctions);
			}
		}
	}

}
