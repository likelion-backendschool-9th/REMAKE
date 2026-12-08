package com.remake.notification.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.remake.notification.domain.NotificationType;

interface NotificationJpaRepository extends JpaRepository<NotificationJpaEntity, Long> {

	Page<NotificationJpaEntity> findByUserIdAndCreatedAtLessThanEqualOrderByCreatedAtDescIdDesc(
			Long userId, LocalDateTime openedAt, Pageable pageable);

	Optional<NotificationJpaEntity> findFirstByUserIdOrderByCreatedAtDescIdDesc(Long userId);

	long countByUserIdAndReadAtIsNull(Long userId);

	List<NotificationJpaEntity> findByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(
			Long userId, Pageable pageable);

	@Query("""
			select count(n) > 0 from NotificationJpaEntity n
			where n.userId = :userId
			  and n.type = :type
			  and n.ingredientId = :ingredientId
			  and n.createdAt >= :dayStart
			  and n.createdAt < :dayEnd
			""")
	boolean existsExpirySoonOnDay(
			@Param("userId") Long userId,
			@Param("type") NotificationType type,
			@Param("ingredientId") Long ingredientId,
			@Param("dayStart") LocalDateTime dayStart,
			@Param("dayEnd") LocalDateTime dayEnd);

	@Query("""
			select count(n) > 0 from NotificationJpaEntity n
			where n.userId = :userId
			  and n.type = :type
			  and n.createdAt >= :dayStart
			  and n.createdAt < :dayEnd
			""")
	boolean existsTypeOnDay(
			@Param("userId") Long userId,
			@Param("type") NotificationType type,
			@Param("dayStart") LocalDateTime dayStart,
			@Param("dayEnd") LocalDateTime dayEnd);

	// 하루 1건 고유 인덱스(uk_notifications_expiry_soon_daily)에 걸릴 때만 건너뛴다. 다른 제약 위반은 그대로 예외다
	@Modifying
	@Query(value = """
			insert into notifications (user_id, type, ingredient_id, message, created_at)
			values (:userId, 'EXPIRY_SOON', :ingredientId, :message, :createdAt)
			on conflict (user_id, ingredient_id, ((created_at)::date))
			    where type = 'EXPIRY_SOON' and ingredient_id is not null
			do nothing
			""", nativeQuery = true)
	int insertExpirySoonIfAbsent(
			@Param("userId") Long userId,
			@Param("ingredientId") Long ingredientId,
			@Param("message") String message,
			@Param("createdAt") LocalDateTime createdAt);

	// 하루 1건 고유 인덱스(uk_notifications_expired_daily)에 걸릴 때만 건너뛴다(#696)
	@Modifying
	@Query(value = """
			insert into notifications (user_id, type, message, created_at)
			values (:userId, 'EXPIRED', :message, :createdAt)
			on conflict (user_id, ((created_at)::date))
			    where type = 'EXPIRED'
			do nothing
			""", nativeQuery = true)
	int insertExpiredIfAbsent(
			@Param("userId") Long userId,
			@Param("message") String message,
			@Param("createdAt") LocalDateTime createdAt);

	@Modifying(clearAutomatically = true)
	@Query("""
			update NotificationJpaEntity n
			set n.readAt = :readAt
			where n.userId = :userId and n.id = :notificationId and n.readAt is null
			""")
	void markRead(@Param("userId") Long userId, @Param("notificationId") Long notificationId,
			@Param("readAt") LocalDateTime readAt);

	@Modifying(clearAutomatically = true)
	@Query("delete from NotificationJpaEntity n where n.createdAt < :before")
	int deleteByCreatedAtBefore(@Param("before") LocalDateTime before);

	@Modifying(clearAutomatically = true)
	@Query("delete from NotificationJpaEntity n where n.userId = :userId")
	int deleteByUserId(@Param("userId") Long userId);
}
