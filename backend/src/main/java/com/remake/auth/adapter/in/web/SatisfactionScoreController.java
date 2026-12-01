package com.remake.auth.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.remake.auth.application.port.in.GetSatisfactionScoresUseCase;
import com.remake.auth.application.port.in.SaveSatisfactionScoresUseCase;
import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 1·2차 테스트 만족도 점수(#441). 테스트 계정만 쓸 수 있다. */
@Tag(name = "테스트 만족도")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequiredArgsConstructor
public class SatisfactionScoreController {

	private static final String PATH = "/api/v1/user/satisfaction-scores";

	private final SaveSatisfactionScoresUseCase saveSatisfactionScoresUseCase;
	private final GetSatisfactionScoresUseCase getSatisfactionScoresUseCase;

	@Operation(operationId = "saveSatisfactionScores", summary = "만족도 점수 저장", description = "보낸 질문의 점수와 과제의 후기만 이번 회차의 값으로 덮어씁니다(후기가 비어 있으면 그 과제의 후기를 지움). 회차는 서버가 오늘 날짜로 정합니다. 테스트 계정이 아니면 NOT_FOUND입니다.")
	@PutMapping(PATH)
	public SatisfactionScoreResponse save(@LoginUserId Long userId, @Valid @RequestBody SatisfactionScoreSaveRequest request) {
		return SatisfactionScoreResponse.from(saveSatisfactionScoresUseCase.save(request.toCommand(userId)));
	}

	@Operation(operationId = "getSatisfactionScores", summary = "저장한 만족도 점수 조회", description = "이번 회차에 저장한 점수와 과제별 후기만 돌려줍니다. 테스트 계정이 아니면 NOT_FOUND입니다.")
	@GetMapping(PATH)
	public SatisfactionScoreResponse get(@LoginUserId Long userId) {
		return SatisfactionScoreResponse.from(getSatisfactionScoresUseCase.get(userId));
	}
}
