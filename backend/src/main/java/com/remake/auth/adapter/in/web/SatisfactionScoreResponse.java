package com.remake.auth.adapter.in.web;

import java.util.List;

import com.remake.auth.application.port.in.GetSatisfactionScoresUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** 이번 회차에 저장한 만족도 점수(#441). 저장한 질문만 나온다. */
public record SatisfactionScoreResponse(
		@Schema(description = "회차. 서버가 한국 날짜로 정한다(1차 12/2, 2차 12/7부터)", example = "1")
		int round,
		@Schema(description = "저장한 점수. 질문 코드 순") List<Score> scores) {

	public record Score(
			@Schema(description = "질문 코드", example = "receipt_read") String questionCode,
			@Schema(description = "점수 1~5", example = "4") int score) {
	}

	static SatisfactionScoreResponse from(GetSatisfactionScoresUseCase.Result result) {
		return new SatisfactionScoreResponse(result.round(), result.scores().stream()
				.map(score -> new Score(score.questionCode(), score.score()))
				.toList());
	}
}
