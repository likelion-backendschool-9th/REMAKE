package com.remake.ingredient.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import com.remake.ingredient.domain.ExpiredIngredient;
import com.remake.ingredient.domain.ExpiredIngredientCount;
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;

/**
 * 알림 배치가 부르는 조회는 엔티티를 메모리에 올리지 않고 필요한 값만 읽는다(재료가 많아져도 열 몇 개만 읽는다).
 */
interface IngredientJpaRepository extends JpaRepository<IngredientJpaEntity, Long> {

	void deleteByUserId(Long userId);

	/** 사용자 본인의 재료만 읽는다. 다른 사용자의 재료는 없는 것과 같다. */
	Optional<IngredientJpaEntity> findByIdAndUserId(Long id, Long userId);

	/**
	 * findByIdAndUserId와 같지만 행을 잠그고(SELECT ... FOR UPDATE) 읽는다. 쓰기 트랜잭션 안에서만 쓴다.
	 * 같은 재료에 대한 사용·폐기·수정·삭제가 차례로 처리되고, 늦은 요청은 앞 요청이 끝난 뒤의 값을 읽는다
	 * (이미 지워졌으면 비어 있다). 잠금은 트랜잭션이 끝날 때 풀린다.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IngredientJpaEntity i where i.id = :id and i.userId = :userId")
	Optional<IngredientJpaEntity> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

	@Query("""
			select i from IngredientJpaEntity i
			where i.userId = :userId
			  and (:storage is null or i.storage = :storage)
			  and (:categoryId is null or i.categoryId = :categoryId)
			order by i.expirationDate, i.id
			""")
	List<IngredientJpaEntity> search(@Param("userId") Long userId,
			@Param("storage") StorageLocation storage, @Param("categoryId") Long categoryId);

	/** 묶음 기준(#614)이 같은 재료를 잠그고 id 순으로 읽는다. 잠금은 정렬된 순서로 걸린다. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select i from IngredientJpaEntity i
			where i.userId = :userId
			  and i.name = :name
			  and i.categoryId = :categoryId
			  and i.storage = :storage
			  and i.unit = :unit
			  and i.expirationDate = :expirationDate
			order by i.id
			""")
	List<IngredientJpaEntity> findGroupForUpdate(@Param("userId") Long userId, @Param("name") String name,
			@Param("categoryId") Long categoryId, @Param("storage") StorageLocation storage,
			@Param("unit") IngredientUnit unit, @Param("expirationDate") LocalDate expirationDate);

	/** findGroupForUpdate와 같은 묶음을 잠그지 않고 읽는다 */
	@Query("""
			select i from IngredientJpaEntity i
			where i.userId = :userId
			  and i.name = :name
			  and i.categoryId = :categoryId
			  and i.storage = :storage
			  and i.unit = :unit
			  and i.expirationDate = :expirationDate
			order by i.id
			""")
	List<IngredientJpaEntity> findGroup(@Param("userId") Long userId, @Param("name") String name,
			@Param("categoryId") Long categoryId, @Param("storage") StorageLocation storage,
			@Param("unit") IngredientUnit unit, @Param("expirationDate") LocalDate expirationDate);

	/**
	 * 임박 알림 대상. 냉장고 목록처럼 묶음 기준(#614: 이름·카테고리·보관 위치·단위·소비기한)이 같은 원본은 한 건으로 묶고,
	 * 재료 id는 묶음 대표(가장 먼저 등록된 원본)를 쓴다. 같은 이름의 알림이 원본 수만큼 나가지 않게 한다.
	 */
	@Query("""
			select new com.remake.ingredient.domain.ExpiringIngredient(i.userId, min(i.id), i.name, i.expirationDate)
			from IngredientJpaEntity i
			where i.expirationDate between :from and :to
			group by i.userId, i.name, i.categoryId, i.storage, i.unit, i.expirationDate
			order by i.userId, i.expirationDate, min(i.id)
			""")
	List<ExpiringIngredient> findExpiringBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

	@Query("""
			select new com.remake.ingredient.domain.ExpiredIngredientCount(i.userId, count(i))
			from IngredientJpaEntity i
			where i.expirationDate < :date
			group by i.userId
			order by i.userId
			""")
	List<ExpiredIngredientCount> countByUserExpiredBefore(@Param("date") LocalDate date);

	// 카테고리 code는 같은 기능의 기준 데이터 테이블과 묶어서 한 번에 읽는다.
	@Query("""
			select new com.remake.ingredient.domain.ExpiredIngredient(i.userId, i.id, c.code,
					case when i.price is null then false else true end)
			from IngredientJpaEntity i
			join IngredientCategoryJpaEntity c on c.id = i.categoryId
			where i.expirationDate = :date
			order by i.userId, i.id
			""")
	List<ExpiredIngredient> findExpiredOn(@Param("date") LocalDate date);
}
