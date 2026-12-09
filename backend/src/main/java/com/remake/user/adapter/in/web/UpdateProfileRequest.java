package com.remake.user.adapter.in.web;

import com.remake.global.web.StrictIntegerDeserializer;
import com.remake.user.application.port.in.UpdateProfileUseCase;
import com.remake.user.domain.User;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 프로필 부분 수정. 보낸 필드만 바꾼다. 가구원 수를 보내면 정수 1~50.
 * 가구원 수에 소수·문자열이 오면 잘라 넣지 않고 400 INVALID_INPUT(#192 AUTH-33).
 * 알림 받기 설정은 없앴다(PR #702 리뷰). 예전 화면이 notificationEnabled를 보내도 모르는 필드로 무시한다.
 */
public record UpdateProfileRequest(
		@Min(1) @Max(User.MAX_HOUSEHOLD_SIZE)
		@JsonDeserialize(using = StrictIntegerDeserializer.class) Integer householdSize,
		Boolean recipeSupplementEnabled) {

	UpdateProfileUseCase.Command toCommand(Long userId) {
		return new UpdateProfileUseCase.Command(userId, householdSize, recipeSupplementEnabled);
	}
}
