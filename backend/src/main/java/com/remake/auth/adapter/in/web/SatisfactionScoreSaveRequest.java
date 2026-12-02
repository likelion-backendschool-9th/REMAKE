package com.remake.auth.adapter.in.web;

import java.math.BigDecimal;
import java.util.List;

import com.remake.auth.application.port.in.SaveSatisfactionScoresUseCase;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 만족도 점수·후기 저장 요청(#441). 회차는 보내지 않는다. 서버가 오늘 날짜로 정한다.
 * 점수와 후기는 둘 다 선택이지만 하나도 없으면 서버가 INVALID_INPUT으로 거절한다.
 */
public record SatisfactionScoreSaveRequest(
		@Schema(description = "저장할 점수. 질문 12개를 모두 보내야 한다. 한 회차에 한 번만 보낼 수 있다")
		@Size(max = 12) List<@Valid @NotNull Answer> answers,
		@Schema(description = "저장할 과제별 후기(recipe·receipt·meal). 글이 비어 있으면 그 과제의 후기는 저장하지 않는다")
		@Size(max = 3) List<@Valid @NotNull Review> reviews) {

	/** NUL 문자(\u0000)는 PostgreSQL이 문자열로 저장하지 못해 검사 없이 DB까지 가면 500이 된다 */
	private static final String NO_NUL_REGEX = "[^\\u0000]*";

	@Schema(name = "SatisfactionAnswerRequest")
	public record Answer(
			@Schema(description = "질문 코드", example = "receipt_read")
			@NotBlank @Size(max = 30) String questionCode,
			@Schema(description = "점수 1(전혀 아니에요)~5(아주 그래요)", example = "4")
			// Integer로 받으면 Jackson이 2.5를 2로 잘라 저장하므로, 소수는 400으로 거절하려고 BigDecimal로 받는다
			@NotNull @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 0) BigDecimal score) {
	}

	@Schema(name = "SatisfactionReviewRequest")
	public record Review(
			@Schema(description = "과제 키(recipe·receipt·meal)", example = "recipe")
			@NotBlank @Size(max = 10) String taskKey,
			@Schema(description = "후기 글. 최대 500자. 비워 보내면 이 과제의 후기는 저장하지 않는다", example = "결과가 빨리 나와서 좋았어요")
			@NotNull @Size(max = 500) @Pattern(regexp = NO_NUL_REGEX, message = "사용할 수 없는 문자가 들어 있습니다.") String content) {
	}

	SaveSatisfactionScoresUseCase.Command toCommand(Long userId) {
		List<SaveSatisfactionScoresUseCase.Answer> answerList = answers == null ? List.of() : answers.stream()
				.map(answer -> new SaveSatisfactionScoresUseCase.Answer(answer.questionCode(), answer.score().intValueExact()))
				.toList();
		List<SaveSatisfactionScoresUseCase.Review> reviewList = reviews == null ? List.of() : reviews.stream()
				.map(review -> new SaveSatisfactionScoresUseCase.Review(review.taskKey(), review.content()))
				.toList();
		return new SaveSatisfactionScoresUseCase.Command(userId, answerList, reviewList);
	}
}
