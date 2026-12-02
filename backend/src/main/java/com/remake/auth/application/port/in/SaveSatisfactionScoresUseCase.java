package com.remake.auth.application.port.in;

import java.util.List;

/**
 * 테스트 계정의 만족도 점수·후기 저장(#441). 질문 12개의 점수(모두 필요)와 과제별 후기를 이번 회차에 저장하고, 비운 후기는 저장하지 않는다.
 * 한 회차에 한 번만 보낸다(이미 보냈으면 SATISFACTION_ALREADY_SUBMITTED). 회차는 서버가 오늘 날짜로 정한다.
 */
public interface SaveSatisfactionScoresUseCase {

	record Answer(String questionCode, int score) {
	}

	record Review(String taskKey, String content) {
	}

	record Command(Long userId, List<Answer> answers, List<Review> reviews) {
	}

	/** 저장 뒤 이번 회차의 점수·후기 전체를 돌려준다. */
	GetSatisfactionScoresUseCase.Result save(Command command);
}
