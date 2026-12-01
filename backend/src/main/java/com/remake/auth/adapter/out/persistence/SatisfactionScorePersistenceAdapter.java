package com.remake.auth.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.remake.auth.application.port.out.SatisfactionScorePort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SatisfactionScorePersistenceAdapter implements SatisfactionScorePort {

	private final SatisfactionScoreJpaRepository repository;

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
}
