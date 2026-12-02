package com.remake.auth.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 만족도 점수(test_satisfaction_scores)와 후기(test_satisfaction_reviews) 조회·저장(#441). */
public interface SatisfactionScorePort {

	/** 같은 회원의 저장 요청이 겹쳐도 "이미 보냈는지" 확인이 한 번에 하나씩 돌도록 users 행을 잠근다(트랜잭션 안에서 부른다). */
	void lockUser(Long userId);

	/** 이 회원이 이 회차에 저장한 점수. 키는 질문 코드, 순서는 질문 코드 순이다. */
	Map<String, Integer> findScores(Long userId, int round);

	/** 보낸 질문의 점수를 넣는다. */
	void upsertScores(Long userId, int round, List<QuestionScore> scores, LocalDateTime now);

	/** 이 회원이 이 회차에 저장한 과제별 후기. 키는 과제 키, 순서는 과제 키 순이다. */
	Map<String, String> findReviews(Long userId, int round);

	/** 보낸 과제의 후기를 넣는다. */
	void upsertReviews(Long userId, int round, List<TaskReview> reviews, LocalDateTime now);

	record QuestionScore(String questionCode, int score) {
	}

	record TaskReview(String taskKey, String content) {
	}
}
