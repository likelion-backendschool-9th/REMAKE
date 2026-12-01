package com.remake.auth.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SatisfactionReviewJpaRepository extends JpaRepository<SatisfactionReviewJpaEntity, Long> {

	List<SatisfactionReviewJpaEntity> findByUserIdAndRoundOrderByTaskKey(Long userId, short round);

	/** 시각은 Clock에서 받아 넣는다(DB의 now()를 쓰지 않는다). 같은 키가 겹쳐 들어와도 한 행만 남는다. */
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query(value = """
			INSERT INTO test_satisfaction_reviews (user_id, round, task_key, content, created_at, updated_at)
			VALUES (:userId, :round, :taskKey, :content, :now, :now)
			ON CONFLICT (user_id, round, task_key)
			DO UPDATE SET content = EXCLUDED.content, updated_at = EXCLUDED.updated_at
			""", nativeQuery = true)
	void upsert(@Param("userId") Long userId, @Param("round") short round, @Param("taskKey") String taskKey,
			@Param("content") String content, @Param("now") LocalDateTime now);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	void deleteByUserIdAndRoundAndTaskKeyIn(Long userId, short round, Collection<String> taskKeys);
}
