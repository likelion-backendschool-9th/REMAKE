package com.remake.auth.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import com.remake.auth.domain.SatisfactionQuestion;
import com.remake.auth.domain.SatisfactionRound;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.User;

/**
 * 1·2차 테스트 만족도 점수(#441). 테스트 계정(provider TEST)만 쓸 수 있고, 아니면 기능이 없는 것처럼 NOT_FOUND다.
 * 질문 개수(12개)는 화면이 막는다(2026-12-01 결정). 서버는 없는 질문 코드·범위 밖 점수·같은 질문의 중복만 INVALID_INPUT으로 거절한다.
 * 회차는 한국 날짜로 정한다(SatisfactionRound). 이용 기록 이벤트는 남기지 않는다.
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
		List<QuestionScore> scores = validate(command.answers());
		LocalDateTime now = LocalDateTime.now(clock);
		int round = SatisfactionRound.of(now.toLocalDate(), secondRoundStart);
		satisfactionScorePort.upsertScores(command.userId(), round, scores, now);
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
		return new Result(round, scores);
	}

	private void requireTestAccount(Long userId) {
		User user = getUserUseCase.getUser(userId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
		if (!user.isActive() || user.provider() != AuthProvider.TEST) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
	}

	private List<QuestionScore> validate(List<Answer> answers) {
		if (answers == null || answers.isEmpty()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "점수를 한 개 이상 보내 주세요.");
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
		return answers.stream().map(answer -> new QuestionScore(answer.questionCode(), answer.score())).toList();
	}
}
