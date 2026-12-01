package com.remake.auth.application.port.in;

import java.util.List;

/** 테스트 계정이 이번 회차에 저장한 만족도 점수 조회(#441). 저장한 질문만 나온다. */
public interface GetSatisfactionScoresUseCase {

	record Score(String questionCode, int score) {
	}

	record Result(int round, List<Score> scores) {
	}

	Result get(Long userId);
}
