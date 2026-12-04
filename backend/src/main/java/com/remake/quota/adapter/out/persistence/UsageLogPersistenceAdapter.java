package com.remake.quota.adapter.out.persistence;

import java.time.LocalDateTime;

import org.springframework.stereotype.Component;

import com.remake.quota.application.port.out.DeleteUsageLogsForUserPort;
import com.remake.quota.application.port.out.UsageLogPort;
import com.remake.quota.domain.UsageType;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

/** usage_logs 읽기·쓰기와 회원 단위 잠금. */
@Component
@RequiredArgsConstructor
class UsageLogPersistenceAdapter implements UsageLogPort, DeleteUsageLogsForUserPort {

	/**
	 * PostgreSQL 권고 잠금(advisory lock)의 첫 번째 키. 기능마다 다른 값을 써서 다른 잠금과 겹치지 않게 한다.
	 * 4 = 영역 4(AI 레시피) 생성 횟수 차감.
	 */
	static final int QUOTA_LOCK_NAMESPACE = 4;

	private final UsageLogJpaRepository repository;
	private final EntityManager entityManager;

	@Override
	public int countSince(Long userId, UsageType type, LocalDateTime from) {
		return repository.countByUserIdAndTypeAndCreatedAtGreaterThanEqual(userId, type, from);
	}

	@Override
	public int countBaseSince(Long userId, UsageType type, LocalDateTime from) {
		return repository.countByUserIdAndTypeAndGrantIdIsNullAndCreatedAtGreaterThanEqual(userId, type, from);
	}

	@Override
	public int countRecipeUsageAboveDailyLimit(Long userId, LocalDateTime from, int dailyLimit) {
		// grant_id IS NULL만 센다. 주간 랭킹 보상은 BASIC도 쓸 수 있어 프리미엄 혜택이 아니다(#354 리뷰).
		Number result = (Number) entityManager.createNativeQuery("""
				SELECT COALESCE(SUM(day_count - :dailyLimit), 0)
				FROM (
					SELECT COUNT(*) AS day_count
					FROM usage_logs
					WHERE user_id = :userId
					  AND type = 'RECIPE'
					  AND grant_id IS NULL
					  AND created_at >= :from
					GROUP BY CAST(created_at AS DATE)
					HAVING COUNT(*) > :dailyLimit
				) overflow_days
				""")
				.setParameter("userId", userId)
				.setParameter("from", from)
				.setParameter("dailyLimit", dailyLimit)
				.getSingleResult();
		return result.intValue();
	}

	@Override
	public void save(Long userId, UsageType type, Long grantId) {
		repository.save(UsageLogJpaEntity.of(userId, type, grantId));
	}

	/**
	 * users 행을 잠그지 않고(다른 기능의 테이블) 트랜잭션 단위 권고 잠금을 건다. 트랜잭션이 끝나면 저절로 풀린다.
	 * 다른 사용자끼리는 서로 기다리지 않는다.
	 * {@code pg_advisory_xact_lock} 두 번째 키는 int4라, int 범위를 넘는 id는 잠금 없이 넘어간다
	 * (호출 측 존재 확인이 {@code USER_NOT_FOUND} 등으로 처리).
	 */
	@Override
	public void lockUser(Long userId) {
		if (userId == null || userId < 1L || userId > Integer.MAX_VALUE) {
			return;
		}
		entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:namespace, :userId)")
				.setParameter("namespace", QUOTA_LOCK_NAMESPACE)
				.setParameter("userId", userId.intValue())
				.getSingleResult();
	}

	@Override
	public void deleteAllByUserId(Long userId) {
		repository.deleteByUserId(userId);
	}
}
