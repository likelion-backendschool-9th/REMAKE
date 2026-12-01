package com.remake.auth.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 만족도 점수(test_satisfaction_scores)와 후기(test_satisfaction_reviews) 조회·저장(#441). */
public interface SatisfactionScorePort {

	/** 이 회원이 이 회차에 저장한 점수. 키는 질문 코드, 순서는 질문 코드 순이다. */
	Map<String, Integer> findScores(Long userId, int round);

	/** 보낸 질문만 넣거나 덮어쓴다. 같은 요청이 겹쳐도 한 행만 남는다. */
	void upsertScores(Long userId, int round, List<QuestionScore> scores, LocalDateTime now);

	/** 이 회원이 이 회차에 저장한 과제별 후기. 키는 과제 키, 순서는 과제 키 순이다. */
	Map<String, String> findReviews(Long userId, int round);

	/** 보낸 과제의 후기만 넣거나 덮어쓴다. 같은 요청이 겹쳐도 한 행만 남는다. */
	void upsertReviews(Long userId, int round, List<TaskReview> reviews, LocalDateTime now);

	/** 비워 보낸 과제의 후기를 지운다. */
	void deleteReviews(Long userId, int round, List<String> taskKeys);

	record QuestionScore(String questionCode, int score) {
	}

	record TaskReview(String taskKey, String content) {
	}
}
