package com.remake.recipe.application.port.in;

/**
 * 레시피 조리 단계 하나를 음성(MP3)으로 만든다. 내가 만들었거나 저장한 레시피만 가능하다. 그 밖은 RECIPE_NOT_FOUND.
 */
public interface SynthesizeRecipeStepSpeechUseCase {

	/**
	 * @param stepNo 1부터 시작하는 단계 번호. 범위를 벗어나면 INVALID_INPUT
	 * @return MP3 바이트
	 */
	byte[] synthesize(Long userId, Long recipeId, int stepNo);
}
