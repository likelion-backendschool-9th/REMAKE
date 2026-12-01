package com.remake.auth.application.port.in;

import java.util.List;

/**
 * 테스트 계정의 만족도 점수 저장(#441). 보낸 질문만 이번 회차의 값으로 덮어쓰고, 보내지 않은 질문은 그대로 둔다.
 * 회차는 서버가 오늘 날짜로 정한다.
 */
public interface SaveSatisfactionScoresUseCase {

	record Answer(String questionCode, int score) {
	}

	record Command(Long userId, List<Answer> answers) {
	}

	/** 저장 뒤 이번 회차의 점수 전체를 돌려준다. */
	GetSatisfactionScoresUseCase.Result save(Command command);
}
