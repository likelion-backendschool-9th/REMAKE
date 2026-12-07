package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.recipe.domain.Recipe;
import com.remake.share.application.port.out.LoadSharedRecipePort;
import com.remake.share.application.port.out.SaveSharedRecipeReportPort;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportReason;

class SharedRecipeReportingServiceTest {
	private final LoadSharedRecipePort posts = mock(LoadSharedRecipePort.class);
	private final GetRecipeForSharingUseCase recipes = mock(GetRecipeForSharingUseCase.class);
	private final SaveSharedRecipeReportPort reports = mock(SaveSharedRecipeReportPort.class);
	private final EventTracker events = mock(EventTracker.class);
	private final SharedRecipeReportingService service = new SharedRecipeReportingService(posts, recipes, reports, events);

	@ParameterizedTest
	@EnumSource(SharedRecipeReportReason.class)
	void 본인_신고는_저장과_이벤트_전에_거절한다(SharedRecipeReportReason reason) {
		visiblePostBy(7L);

		assertThatThrownBy(() -> service.report(7L, 10L, reason))
				.isInstanceOfSatisfying(BusinessException.class,
						failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
		verifyNoInteractions(reports, events);
	}

	@Test
	void 타인의_공개글은_기존처럼_신고를_저장한다() {
		visiblePostBy(7L);

		service.report(8L, 10L, SharedRecipeReportReason.OTHER);

		verify(reports).save(8L, 10L, SharedRecipeReportReason.OTHER);
		verify(events).track(eq(EventName.SHARED_RECIPE_REPORTED), eq(Screen.SHARED_REPORT), anyMap(), any());
	}

	@ParameterizedTest
	@EnumSource(value = SharedRecipe.Status.class, names = {"HIDDEN", "DELETED"})
	void 비공개글은_작성자를_조회하지_않고_기존_오류로_거절한다(SharedRecipe.Status state) {
		when(posts.findById(10L)).thenReturn(Optional.of(new SharedRecipe(10L, 20L, null, null, state, null, null)));

		assertNotFound();
		verifyNoInteractions(recipes, reports, events);
	}

	@Test
	void 없는글은_작성자를_조회하지_않고_기존_오류로_거절한다() {
		when(posts.findById(10L)).thenReturn(Optional.empty());

		assertNotFound();
		verifyNoInteractions(recipes, reports, events);
	}

	private void assertNotFound() {
		assertThatThrownBy(() -> service.report(7L, 10L, SharedRecipeReportReason.OTHER))
				.isInstanceOfSatisfying(BusinessException.class,
						failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.SHARED_RECIPE_NOT_FOUND));
	}

	private void visiblePostBy(Long authorId) {
		when(posts.findById(10L)).thenReturn(Optional.of(new SharedRecipe(10L, 20L, "제목", "photo", SharedRecipe.Status.VISIBLE, null, null)));
		Recipe recipe = mock(Recipe.class);
		when(recipe.userId()).thenReturn(authorId);
		when(recipes.getSharedContent(20L)).thenReturn(recipe);
	}
}
