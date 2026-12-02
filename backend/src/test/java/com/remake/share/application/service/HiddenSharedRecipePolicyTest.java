package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageImpl;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.StoreSharedRecipePhotoUseCase;
import com.remake.share.application.port.out.LoadSharedRecipePort;
import com.remake.share.domain.SharedRecipe;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.recipe.application.port.in.GetRecipeSaveStateUseCase;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import org.junit.jupiter.api.Test;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.share.application.port.out.SharedRecipePhotoDeletionPort;

class HiddenSharedRecipePolicyTest {
	@Test
	void 시행전에는_자동정리를_실행하지않는다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		var management = mock(ManageSharedRecipePort.class);
		var pending = mock(SharedRecipePhotoDeletionPort.class);
		var cleanup = mock(SharedRecipePhotoDeletionService.class);
		var clock = mock(Clock.class);
		var service = new HiddenSharedRecipeExpiryService(new HiddenSharedRecipePolicy(false), management,
				posts, pending, cleanup, clock);
		assertThat(service.expire()).isZero();
		verifyNoInteractions(posts, management, pending, cleanup, clock);
	}

	@Test
	void 근거없는_기존숨김행이_있으면_활성화한_서버를_시작하지않는다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		when(posts.countUnresolvedHiddenPosts()).thenReturn(1L);
		assertThatThrownBy(() -> new HiddenSharedRecipeRetentionReadiness(new HiddenSharedRecipePolicy(true), posts).run(null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("최초 숨김 시각");
	}

	@Test
	void 시행전에는_기존행_보정을_강요하지않으며_시행시_보정완료는_통과한다() {
		var posts = mock(ExpireHiddenSharedRecipePort.class);
		new HiddenSharedRecipeRetentionReadiness(new HiddenSharedRecipePolicy(false), posts).run(null);
		verifyNoInteractions(posts);
		when(posts.countUnresolvedHiddenPosts()).thenReturn(0L);
		new HiddenSharedRecipeRetentionReadiness(new HiddenSharedRecipePolicy(true), posts).run(null);
	}
	@Test
	void 시행전_목록은_기존숨김제목과_삭제권한을_유지하고_시행후에는_제한한다() {
		var posts = mock(ManageSharedRecipePort.class);
		var hidden = new SharedRecipe(10L, 20L, "비공개 제목", "photo", SharedRecipe.Status.HIDDEN,
				LocalDateTime.of(2026, 12, 1, 10, 0), null);
		when(posts.loadMine(1L, 0, 20)).thenReturn(new PageImpl<>(List.of(hidden)));
		var pending = mock(SharedRecipePhotoDeletionPort.class);
		var cleanup = mock(SharedRecipePhotoDeletionService.class);
		var clock = mock(Clock.class);
		var sanctions = mock(CheckUserSanctionUseCase.class);
		var before = new SharedRecipeManagementService(posts, pending, cleanup, clock,
				new HiddenSharedRecipePolicy(false), sanctions).getMine(1L, 0, 20).content().getFirst();
		assertThat(before.title()).isEqualTo("비공개 제목"); assertThat(before.canDelete()).isTrue();
		assertThat(before.canEdit()).isFalse();
		var after = new SharedRecipeManagementService(posts, pending, cleanup, clock,
				new HiddenSharedRecipePolicy(true), sanctions).getMine(1L, 0, 20).content().getFirst();
		assertThat(after.title()).isNull(); assertThat(after.imageUrl()).isNull();
		assertThat(after.canDelete()).isFalse(); assertThat(after.canEdit()).isFalse();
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
		var service = new SharedRecipeQueryService(posts, recipes, saves, fridge, new HiddenSharedRecipePolicy(true), sanctions);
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
		assertThat(new HiddenSharedRecipePolicy(false).restricts(purged)).isTrue();
	}

	@Test
	void 숨김수정은_설정과_정리여부에따라_거절하며_제재와_사진저장보다_먼저_검사한다() {
		for (boolean enabled : List.of(false, true)) {
			for (boolean purged : List.of(false, true)) {
				var posts = mock(ManageSharedRecipePort.class);
				var photos = mock(StoreSharedRecipePhotoUseCase.class);
				var pending = mock(SharedRecipePhotoDeletionPort.class);
				var cleanup = mock(SharedRecipePhotoDeletionService.class);
				var sanctions = mock(CheckUserSanctionUseCase.class);
				var clock = mock(Clock.class);
				when(posts.lockOwned(1L, 10L)).thenReturn(Optional.of(new SharedRecipe(10L, 20L,
						purged ? null : "비공개 제목", purged ? null : "photo", SharedRecipe.Status.HIDDEN,
						LocalDateTime.of(2026, 12, 1, 10, 0), null)));
				var service = new SharedRecipeEditingService(posts, photos, pending, cleanup, sanctions,
						new HiddenSharedRecipePolicy(enabled), clock);
				assertThatThrownBy(() -> service.update(1L, 10L, "변경", null))
						.isInstanceOfSatisfying(BusinessException.class, error -> {
							assertThat(error.getErrorCode()).isEqualTo(enabled || purged
									? ErrorCode.FORBIDDEN : ErrorCode.SHARED_RECIPE_NOT_FOUND);
							if (enabled || purged) {
								assertThat(error.getDetails()).containsEntry("status", "HIDDEN")
										.containsEntry("canEdit", false).containsEntry("canDelete", false).hasSize(3);
							}
						});
				verifyNoInteractions(photos, pending, cleanup, sanctions, clock);
			}
		}
	}

}
