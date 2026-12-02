package com.remake.auth.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import com.remake.auth.application.port.out.SatisfactionScorePort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SatisfactionScorePersistenceAdapter implements SatisfactionScorePort {

	private final SatisfactionScoreJpaRepository repository;
	private final SatisfactionReviewJpaRepository reviewRepository;
	private final JdbcClient jdbc;

	@Override
	public void lockUser(Long userId) {
		jdbc.sql("SELECT id FROM users WHERE id = ? FOR UPDATE").param(userId).query(Long.class).single();
	}

	@Override
	public Map<String, Integer> findScores(Long userId, int round) {
		Map<String, Integer> scores = new LinkedHashMap<>();
		for (SatisfactionScoreJpaEntity entity : repository.findByUserIdAndRoundOrderByQuestionCode(userId,
				(short) round)) {
			scores.put(entity.getQuestionCode(), (int) entity.getScore());
		}
		return scores;
	}

	@Override
	public void upsertScores(Long userId, int round, List<QuestionScore> scores, LocalDateTime now) {
		for (QuestionScore score : scores) {
			repository.upsert(userId, (short) round, score.questionCode(), (short) score.score(), now);
		}
	}

	@Override
	public Map<String, String> findReviews(Long userId, int round) {
		Map<String, String> reviews = new LinkedHashMap<>();
		for (SatisfactionReviewJpaEntity entity : reviewRepository.findByUserIdAndRoundOrderByTaskKey(userId,
				(short) round)) {
			reviews.put(entity.getTaskKey(), entity.getContent());
		}
		return reviews;
	}

	@Override
	public void upsertReviews(Long userId, int round, List<TaskReview> reviews, LocalDateTime now) {
		for (TaskReview review : reviews) {
			reviewRepository.upsert(userId, (short) round, review.taskKey(), review.content(), now);
		}
	}
}
