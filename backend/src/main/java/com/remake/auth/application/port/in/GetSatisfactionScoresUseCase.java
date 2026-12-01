package com.remake.auth.application.port.in;

import java.util.List;

/** 테스트 계정이 이번 회차에 저장한 만족도 점수와 과제별 후기 조회(#441). 저장한 것만 나온다. */
public interface GetSatisfactionScoresUseCase {

	record Score(String questionCode, int score) {
	}

	record Review(String taskKey, String content) {
	}

	record Result(int round, List<Score> scores, List<Review> reviews) {
	}

	Result get(Long userId);
}
