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
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 만족도 점수 저장 요청(#441). 회차는 보내지 않는다. 서버가 오늘 날짜로 정한다. */
public record SatisfactionScoreSaveRequest(
		@Schema(description = "저장할 점수. 보낸 질문만 이번 회차의 값으로 덮어쓴다(질문 12개)")
		@NotEmpty @Size(max = 12) List<@Valid @NotNull Answer> answers) {

	public record Answer(
			@Schema(description = "질문 코드", example = "receipt_read")
			@NotBlank @Size(max = 30) String questionCode,
			@Schema(description = "점수 1(전혀 아니에요)~5(아주 그래요)", example = "4")
			// Integer로 받으면 Jackson이 2.5를 2로 잘라 저장하므로, 소수는 400으로 거절하려고 BigDecimal로 받는다
			@NotNull @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 0) BigDecimal score) {
	}

	SaveSatisfactionScoresUseCase.Command toCommand(Long userId) {
		return new SaveSatisfactionScoresUseCase.Command(userId, answers.stream()
				.map(answer -> new SaveSatisfactionScoresUseCase.Answer(answer.questionCode(), answer.score().intValueExact()))
				.toList());
	}
}
