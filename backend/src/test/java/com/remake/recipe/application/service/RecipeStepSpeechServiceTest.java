package com.remake.recipe.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeUseCase;
import com.remake.recipe.application.port.in.GetRecipeUseCase.RecipeDetail;
import com.remake.recipe.application.port.out.SynthesizeSpeechPort;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeSource;

// Spring 없이 포트를 가짜로 바꿔 단계 번호 처리와 위임만 확인한다.
class RecipeStepSpeechServiceTest {

	private static final Long USER_ID = 1L;
	private static final Long RECIPE_ID = 10L;
	private static final List<String> STEPS = List.of("재료를 씻는다.", "냄비에 물을 끓인다.", "불을 끈다.");

	private GetRecipeUseCase getRecipeUseCase;
	private SynthesizeSpeechPort synthesizeSpeechPort;
	private RecipeStepSpeechService service;

	@BeforeEach
	void setUp() {
		getRecipeUseCase = mock(GetRecipeUseCase.class);
		synthesizeSpeechPort = mock(SynthesizeSpeechPort.class);
		service = new RecipeStepSpeechService(getRecipeUseCase, synthesizeSpeechPort);

		Recipe recipe = Recipe.restore(RECIPE_ID, USER_ID, RecipeSource.QUICK, "테스트 국", 2, 15, null, null,
				List.of(), STEPS, null);
		when(getRecipeUseCase.getRecipe(USER_ID, RECIPE_ID))
				.thenReturn(new RecipeDetail(recipe, false, false, false));
	}

	@Test
	void 단계_번호는_1부터_시작하고_해당_단계_글을_합성에_넘긴다() {
		byte[] mp3 = {1, 2, 3};
		when(synthesizeSpeechPort.synthesize("냄비에 물을 끓인다.")).thenReturn(mp3);

		byte[] result = service.synthesize(USER_ID, RECIPE_ID, 2);

		assertThat(result).isEqualTo(mp3);
		verify(synthesizeSpeechPort).synthesize("냄비에 물을 끓인다.");
	}

	@Test
	void 첫_단계와_마지막_단계도_합성한다() {
		service.synthesize(USER_ID, RECIPE_ID, 1);
		service.synthesize(USER_ID, RECIPE_ID, STEPS.size());

		verify(synthesizeSpeechPort).synthesize("재료를 씻는다.");
		verify(synthesizeSpeechPort).synthesize("불을 끈다.");
	}

	@Test
	void 단계_번호가_0_이하이면_INVALID_INPUT이고_합성하지_않는다() {
		assertInvalid(0);
		assertInvalid(-1);
	}

	@Test
	void 단계_번호가_단계_수보다_크면_INVALID_INPUT이고_합성하지_않는다() {
		assertInvalid(STEPS.size() + 1);
	}

	private void assertInvalid(int stepNo) {
		assertThatThrownBy(() -> service.synthesize(USER_ID, RECIPE_ID, stepNo))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
		verify(synthesizeSpeechPort, never()).synthesize(anyString());
	}
}
