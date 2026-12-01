package com.remake.auth.adapter.in.web;

import java.util.List;

import com.remake.auth.application.port.in.GetSatisfactionScoresUseCase;

import io.swagger.v3.oas.annotations.media.Schema;

/** 이번 회차에 저장한 만족도 점수와 과제별 후기(#441). 저장한 것만 나온다. */
public record SatisfactionScoreResponse(
		@Schema(description = "회차. 서버가 한국 날짜로 정한다(1차 12/2, 2차 12/7부터)", example = "1")
		int round,
		@Schema(description = "저장한 점수. 질문 코드 순") List<Score> scores,
		@Schema(description = "저장한 과제별 후기. 과제 키 순. 비워 둔 과제는 나오지 않는다") List<Review> reviews) {

	@Schema(name = "SatisfactionScoreItem")
	public record Score(
			@Schema(description = "질문 코드", example = "receipt_read") String questionCode,
			@Schema(description = "점수 1~5", example = "4") int score) {
	}

	@Schema(name = "SatisfactionReviewItem")
	public record Review(
			@Schema(description = "과제 키(recipe·receipt·meal)", example = "recipe") String taskKey,
			@Schema(description = "후기 글", example = "결과가 빨리 나와서 좋았어요") String content) {
	}

	static SatisfactionScoreResponse from(GetSatisfactionScoresUseCase.Result result) {
		return new SatisfactionScoreResponse(result.round(),
				result.scores().stream().map(score -> new Score(score.questionCode(), score.score())).toList(),
				result.reviews().stream().map(review -> new Review(review.taskKey(), review.content())).toList());
	}
}
