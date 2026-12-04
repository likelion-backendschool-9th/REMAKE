package com.remake.cart.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

interface CartItemJpaRepository extends JpaRepository<CartItemJpaEntity, Long> {
	List<CartItemJpaEntity> findByUserIdOrderById(Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartItemJpaEntity c where c.userId = :userId order by c.id")
	List<CartItemJpaEntity> findAllOwnedForUpdate(@Param("userId") Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartItemJpaEntity c where c.userId = :userId and c.recipeId = :recipeId order by c.id")
	List<CartItemJpaEntity> findRecipeOwnedForUpdate(@Param("userId") Long userId, @Param("recipeId") Long recipeId);

	long countByUserId(Long userId);

	void deleteByUserId(Long userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartItemJpaEntity c where c.userId = :userId and c.id in :ids order by c.id")
	List<CartItemJpaEntity> findOwnedForUpdate(@Param("userId") Long userId, @Param("ids") List<Long> ids);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select c from CartItemJpaEntity c where c.userId = :userId and c.id = :id")
	Optional<CartItemJpaEntity> findOwnedForUpdate(@Param("userId") Long userId, @Param("id") Long id);
}
