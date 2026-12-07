package com.remake.recipe.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.remake.recipe.domain.RecipeSource;

interface RecipeJpaRepository extends JpaRepository<RecipeJpaEntity, Long> {

	Optional<RecipeJpaEntity> findByIdAndUserId(Long id, Long userId);

	boolean existsByIdAndUserId(Long id, Long userId);

	List<RecipeJpaEntity> findByUserIdOrderByIdDesc(Long userId, Pageable pageable);

	@Query("""
			SELECT r FROM RecipeJpaEntity r
			WHERE r.userId = :userId
			  AND r.source IN :sources
			  AND r.createdAt >= :since
			  AND NOT EXISTS (
			      SELECT 1 FROM SavedRecipeJpaEntity s
			      WHERE s.userId = :userId AND s.recipeId = r.id
			  )
			ORDER BY r.createdAt DESC, r.id DESC
			""")
	List<RecipeJpaEntity> findRecentUnsaved(@Param("userId") Long userId,
			@Param("sources") Collection<RecipeSource> sources, @Param("since") LocalDateTime since, Pageable pageable);
}
