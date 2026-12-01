package com.remake.auth.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 만족도 점수(test_satisfaction_scores) 조회·저장(#441). */
public interface SatisfactionScorePort {

	/** 이 회원이 이 회차에 저장한 점수. 키는 질문 코드, 순서는 질문 코드 순이다. */
	Map<String, Integer> findScores(Long userId, int round);

	/** 보낸 질문만 넣거나 덮어쓴다. 같은 요청이 겹쳐도 한 행만 남는다. */
	void upsertScores(Long userId, int round, List<QuestionScore> scores, LocalDateTime now);

	record QuestionScore(String questionCode, int score) {
	}
}
