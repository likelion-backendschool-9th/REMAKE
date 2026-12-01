package com.remake.auth.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SatisfactionScoreJpaRepository extends JpaRepository<SatisfactionScoreJpaEntity, Long> {

	List<SatisfactionScoreJpaEntity> findByUserIdAndRoundOrderByQuestionCode(Long userId, short round);

	/** 시각은 Clock에서 받아 넣는다(DB의 now()를 쓰지 않는다). 같은 키가 겹쳐 들어와도 한 행만 남는다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			INSERT INTO test_satisfaction_scores (user_id, round, question_code, score, created_at, updated_at)
			VALUES (:userId, :round, :questionCode, :score, :now, :now)
			ON CONFLICT (user_id, round, question_code)
			DO UPDATE SET score = EXCLUDED.score, updated_at = EXCLUDED.updated_at
			""", nativeQuery = true)
	void upsert(@Param("userId") Long userId, @Param("round") short round,
			@Param("questionCode") String questionCode, @Param("score") short score,
			@Param("now") LocalDateTime now);
}
