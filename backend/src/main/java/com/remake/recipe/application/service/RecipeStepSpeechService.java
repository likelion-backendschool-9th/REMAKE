package com.remake.recipe.application.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeUseCase;
import com.remake.recipe.application.port.in.SynthesizeRecipeStepSpeechUseCase;
import com.remake.recipe.application.port.out.SynthesizeSpeechPort;

import lombok.RequiredArgsConstructor;

/**
 * 조리 단계 음성. 권한 확인과 단계 조회는 getRecipe가 하고, 외부 TTS 호출은 그 뒤에 한다.
 * 메서드 전체에 @Transactional을 걸지 않는다. getRecipe의 트랜잭션이 끝나 DB 연결을 돌려준 다음에 외부 HTTP를 불러야
 * 느린 TTS 응답이 연결 풀을 붙잡지 않는다(open-in-view: false).
 */
@Service
@RequiredArgsConstructor
public class RecipeStepSpeechService implements SynthesizeRecipeStepSpeechUseCase {

	private final GetRecipeUseCase getRecipeUseCase;
	private final SynthesizeSpeechPort synthesizeSpeechPort;

	@Override
	public byte[] synthesize(Long userId, Long recipeId, int stepNo) {
		List<String> steps = getRecipeUseCase.getRecipe(userId, recipeId).recipe().steps();
		if (stepNo < 1 || stepNo > steps.size()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		return synthesizeSpeechPort.synthesize(steps.get(stepNo - 1));
	}
}
