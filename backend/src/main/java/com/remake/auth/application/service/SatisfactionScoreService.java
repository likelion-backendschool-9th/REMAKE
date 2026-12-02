package com.remake.auth.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.auth.application.port.in.GetSatisfactionScoresUseCase;
import com.remake.auth.application.port.in.SaveSatisfactionScoresUseCase;
import com.remake.auth.application.port.out.SatisfactionScorePort;
import com.remake.auth.application.port.out.SatisfactionScorePort.QuestionScore;
import com.remake.auth.application.port.out.SatisfactionScorePort.TaskReview;
import com.remake.auth.domain.SatisfactionQuestion;
import com.remake.auth.domain.SatisfactionRound;
import com.remake.auth.domain.SatisfactionTask;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.User;

/**
 * 1·2차 테스트 만족도 점수·후기(#441). 테스트 계정(provider TEST)만 쓸 수 있고, 아니면 기능이 없는 것처럼 NOT_FOUND다.
 * 질문 12개의 점수를 한 번에 모두 보내야 한다(화면과 같은 기준, #494). 빠진 질문·없는 질문 코드·범위 밖 점수·같은 질문의 중복은 INVALID_INPUT이다.
 * 후기는 과제(recipe·receipt·meal)마다 최대 {@value SatisfactionTask#MAX_REVIEW_LENGTH}자이고 비워도 된다. 비운 과제는 저장하지 않는다.
 * 한 회차에 한 번만 보낸다: 이번 회차에 점수나 후기가 하나라도 있으면 덮어쓰지 않고 SATISFACTION_ALREADY_SUBMITTED(409)로 거절한다.
 * 회차는 한국 날짜로 정한다(SatisfactionRound). 이용 기록 이벤트는 남기지 않는다. 후기 글은 이벤트·AI로 보내지 않는다.
 */
@Service
public class SatisfactionScoreService implements SaveSatisfactionScoresUseCase, GetSatisfactionScoresUseCase {

	private final GetUserUseCase getUserUseCase;
	private final SatisfactionScorePort satisfactionScorePort;
	private final Clock clock;
	private final LocalDate secondRoundStart;

	public SatisfactionScoreService(GetUserUseCase getUserUseCase, SatisfactionScorePort satisfactionScorePort,
			Clock clock,
			@Value("${remake.test-account.second-round-start:2026-12-07}") String secondRoundStart) {
		this.getUserUseCase = getUserUseCase;
		this.satisfactionScorePort = satisfactionScorePort;
		this.clock = clock;
		this.secondRoundStart = LocalDate.parse(secondRoundStart);
	}

	@Override
	@Transactional
	public Result save(Command command) {
		requireTestAccount(command.userId());
		List<QuestionScore> scores = validateAnswers(command.answers());
		List<TaskReview> reviews = validateReviews(command.reviews());
		LocalDateTime now = LocalDateTime.now(clock);
		int round = SatisfactionRound.of(now.toLocalDate(), secondRoundStart);
		// 두 번 눌러 요청이 겹쳐도 하나만 저장되게, 잠그고 나서 이미 보냈는지 본다
		satisfactionScorePort.lockUser(command.userId());
		if (!satisfactionScorePort.findScores(command.userId(), round).isEmpty()
				|| !satisfactionScorePort.findReviews(command.userId(), round).isEmpty()) {
			throw new BusinessException(ErrorCode.SATISFACTION_ALREADY_SUBMITTED);
		}
		satisfactionScorePort.upsertScores(command.userId(), round, scores, now);
		if (!reviews.isEmpty()) {
			satisfactionScorePort.upsertReviews(command.userId(), round, reviews, now);
		}
		return load(command.userId(), round);
	}

	@Override
	@Transactional(readOnly = true)
	public Result get(Long userId) {
		requireTestAccount(userId);
		int round = SatisfactionRound.of(LocalDate.now(clock), secondRoundStart);
		return load(userId, round);
	}

	private Result load(Long userId, int round) {
		List<Score> scores = satisfactionScorePort.findScores(userId, round).entrySet().stream()
				.map(entry -> new Score(entry.getKey(), entry.getValue()))
				.toList();
		List<GetSatisfactionScoresUseCase.Review> reviews = satisfactionScorePort.findReviews(userId, round)
				.entrySet().stream()
				.map(entry -> new GetSatisfactionScoresUseCase.Review(entry.getKey(), entry.getValue()))
				.toList();
		return new Result(round, scores, reviews);
	}

	private void requireTestAccount(Long userId) {
		User user = getUserUseCase.getUser(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
		if (!user.isActive() || user.provider() != AuthProvider.TEST) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
	}

	private List<QuestionScore> validateAnswers(List<Answer> answers) {
		if (answers == null) {
			throw missingAnswers();
		}
		Set<String> seen = new HashSet<>();
		for (Answer answer : answers) {
			if (answer == null || SatisfactionQuestion.findByCode(answer.questionCode()).isEmpty()) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "알 수 없는 질문입니다.");
			}
			if (answer.score() < SatisfactionQuestion.MIN_SCORE || answer.score() > SatisfactionQuestion.MAX_SCORE) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "점수는 1부터 5까지입니다.");
			}
			if (!seen.add(answer.questionCode())) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 질문의 점수가 두 번 들어 있습니다.");
			}
		}
		// 중복이 없으니 개수가 질문 수와 같으면 모든 질문이 들어 있다
		if (seen.size() != SatisfactionQuestion.values().length) {
			throw missingAnswers();
		}
		return answers.stream().map(answer -> new QuestionScore(answer.questionCode(), answer.score())).toList();
	}

	private static BusinessException missingAnswers() {
		return new BusinessException(ErrorCode.INVALID_INPUT,
				"질문 " + SatisfactionQuestion.values().length + "개의 점수를 모두 보내 주세요.");
	}

	/** 글이 있는 후기만 저장할 것으로 돌려준다. 비어 있는(공백만 있는 것 포함) 후기는 저장하지 않는다. */
	private List<TaskReview> validateReviews(List<SaveSatisfactionScoresUseCase.Review> reviews) {
		if (reviews == null || reviews.isEmpty()) {
			return List.of();
		}
		Set<String> seen = new HashSet<>();
		List<TaskReview> toSave = new ArrayList<>();
		for (SaveSatisfactionScoresUseCase.Review review : reviews) {
			if (review == null || SatisfactionTask.findByKey(review.taskKey()).isEmpty()) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "알 수 없는 과제입니다.");
			}
			if (!seen.add(review.taskKey())) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 과제의 후기가 두 번 들어 있습니다.");
			}
			String content = review.content() == null ? "" : review.content().strip();
			if (content.length() > SatisfactionTask.MAX_REVIEW_LENGTH) {
				throw new BusinessException(ErrorCode.INVALID_INPUT,
						"후기는 " + SatisfactionTask.MAX_REVIEW_LENGTH + "자까지 쓸 수 있습니다.");
			}
			if (content.indexOf('\u0000') >= 0) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, "사용할 수 없는 문자가 들어 있습니다.");
			}
			if (!content.isEmpty()) {
				toSave.add(new TaskReview(review.taskKey(), content));
			}
		}
		return toSave;
	}
}
