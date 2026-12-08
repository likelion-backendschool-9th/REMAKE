package com.remake.recipe.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.recipe.application.port.out.SavedRecipeEntry;
import com.remake.recipe.application.port.out.SavedRecipePort;
import com.remake.recipe.domain.SavedRecipe;
import com.remake.recipe.domain.SavedRecipeSort;
import com.remake.recipe.domain.UnsavedRecipeRetention;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SavedRecipePersistenceAdapter implements SavedRecipePort {

	/** availableNames가 없을 때 not in에 넣는 값. 빈 목록을 넘기지 않기 위한 것이라 쓰이지 않는다 */
	private static final List<String> NO_NAMES = List.of("");

	private final SavedRecipeJpaRepository repository;
	private final JdbcTemplate jdbc;

	@Override
	public void lock(Long userId, Long recipeId) {
		// 저장 행이 아직 없거나 취소됐어도 같은 키를 잠근다. 충돌은 직렬화만 늘리며 데이터에 영향이 없다.
		jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 558))", userId + ":" + recipeId);
	}

	@Override
	public Optional<SavedRecipe> find(Long userId, Long recipeId) {
		return repository.findByUserIdAndRecipeId(userId, recipeId).map(SavedRecipeJpaEntity::toDomain);
	}

	@Override
	public boolean insertIfAbsent(Long userId, Long recipeId, LocalDateTime savedAt) {
		return repository.insertIfAbsent(userId, recipeId, savedAt) > 0;
	}

	@Override
	public boolean insertSharedIfAbsent(Long userId, Long recipeId, Long sharedRecipeId, LocalDateTime savedAt) {
		return repository.insertSharedIfAbsent(userId, recipeId, sharedRecipeId, savedAt) > 0;
	}

	@Override
	public void delete(Long userId, Long recipeId) {
		repository.deleteByUserIdAndRecipeId(userId, recipeId);
	}

	@Override
	public void deleteAllByUserId(Long userId) {
		repository.deleteAllByUserId(userId);
	}

	@Override
	public void updateFavorite(Long userId, Long recipeId, boolean favorite) {
		repository.updateFavorite(userId, recipeId, favorite);
	}

	@Override
	public long countByUserId(Long userId) {
		return repository.countByUserId(userId);
	}

	@Override
	public long countAllVisible(Long userId, LocalDateTime unsavedSince) {
		// UnsavedRecipeRetention.ELIGIBLE_SOURCES (QUICK, CUSTOM; 식단표 MEAL_PLAN 제외, #682 확정)
		Long total = jdbc.queryForObject("""
				SELECT (
				    (SELECT count(*) FROM saved_recipes s WHERE s.user_id = ?)
				    +
				    (SELECT count(*) FROM recipes r
				     WHERE r.user_id = ?
				       AND r.source IN ('QUICK', 'CUSTOM')
				       AND r.created_at >= ?
				       AND NOT EXISTS (
				           SELECT 1 FROM saved_recipes s
				           WHERE s.user_id = ? AND s.recipe_id = r.id
				       ))
				)
				""", Long.class, userId, userId, unsavedSince, userId);
		return total == null ? 0L : total;
	}

	@Override
	public Page<SavedRecipeEntry> findAllVisiblePage(Long userId, LocalDateTime unsavedSince, SavedRecipeSort sort,
			int page, int size, long totalCount) {
		PageRequest pageable = PageRequest.of(page, size);
		if (totalCount == 0L) {
			return Page.empty(pageable);
		}
		String order = sort == SavedRecipeSort.SAVED_ASC
				? " ORDER BY sort_at ASC, recipe_id ASC"
				: " ORDER BY sort_at DESC, recipe_id DESC";
		List<SavedRecipeEntry> rows = jdbc.query("""
				WITH combined AS (
				    SELECT s.recipe_id AS recipe_id,
				           s.is_favorite AS favorite,
				           true AS saved,
				           s.saved_at AS sort_at,
				           CAST(NULL AS timestamp) AS created_at
				    FROM saved_recipes s
				    WHERE s.user_id = ?
				    UNION ALL
				    SELECT r.id AS recipe_id,
				           false AS favorite,
				           false AS saved,
				           r.created_at AS sort_at,
				           r.created_at AS created_at
				    FROM recipes r
				    WHERE r.user_id = ?
				      AND r.source IN ('QUICK', 'CUSTOM')
				      AND r.created_at >= ?
				      AND NOT EXISTS (
				          SELECT 1 FROM saved_recipes s
				          WHERE s.user_id = ? AND s.recipe_id = r.id
				      )
				)
				SELECT recipe_id, favorite, saved, created_at
				FROM combined""" + order + " LIMIT ? OFFSET ?",
				(rs, n) -> {
					boolean saved = rs.getBoolean("saved");
					LocalDateTime createdAt = rs.getObject("created_at", LocalDateTime.class);
					return new SavedRecipeEntry(rs.getLong("recipe_id"), rs.getBoolean("favorite"), saved,
							saved || createdAt == null ? null : UnsavedRecipeRetention.expiresAt(createdAt));
				}, userId, userId, unsavedSince, userId, size, (long) page * size);
		return new PageImpl<>(rows, pageable, totalCount);
	}

	@Override
	public Page<SavedRecipeEntry> findUnsavedPage(Long userId, LocalDateTime unsavedSince, SavedRecipeSort sort,
			int page, int size) {
		PageRequest pageable = PageRequest.of(page, size);
		String where = """
				 FROM recipes r
				 WHERE r.user_id = ?
				   AND r.source IN ('QUICK', 'CUSTOM')
				   AND r.created_at >= ?
				   AND NOT EXISTS (
				       SELECT 1 FROM saved_recipes s
				       WHERE s.user_id = ? AND s.recipe_id = r.id
				   )""";
		Long count = jdbc.queryForObject("SELECT count(*) " + where, Long.class, userId, unsavedSince, userId);
		long total = count == null ? 0L : count;
		if (total == 0L) {
			return Page.empty(pageable);
		}
		String order = sort == SavedRecipeSort.SAVED_ASC
				? " ORDER BY r.created_at ASC, r.id ASC"
				: " ORDER BY r.created_at DESC, r.id DESC";
		List<SavedRecipeEntry> rows = jdbc.query(
				"SELECT r.id AS recipe_id, r.created_at AS created_at " + where + order + " LIMIT ? OFFSET ?",
				(rs, n) -> {
					LocalDateTime createdAt = rs.getTimestamp("created_at").toLocalDateTime();
					return new SavedRecipeEntry(rs.getLong("recipe_id"), false, false,
							UnsavedRecipeRetention.expiresAt(createdAt));
				}, userId, unsavedSince, userId, size, (long) page * size);
		return new PageImpl<>(rows, pageable, total);
	}

	@Override
	public Page<SavedRecipe> findPage(Long userId, boolean favoriteOnly, Collection<String> availableNames,
			SavedRecipeSort sort, int page, int size) {
		Sort.Direction direction = sort == SavedRecipeSort.SAVED_ASC ? Sort.Direction.ASC : Sort.Direction.DESC;
		// 같은 시각에 저장한 것은 id로 순서를 고정한다
		PageRequest pageable = PageRequest.of(page, size, Sort.by(direction, "savedAt").and(Sort.by(direction, "id")));
		boolean availableOnly = availableNames != null;
		Collection<String> names = availableOnly && !availableNames.isEmpty() ? availableNames : NO_NAMES;
		return repository.findPage(userId, favoriteOnly, availableOnly, names, pageable)
				.map(SavedRecipeJpaEntity::toDomain);
	}

	@Override
	public Map<Long, Boolean> findFavorites(Long userId, Collection<Long> recipeIds) {
		return repository.findByUserIdAndRecipeIdIn(userId, recipeIds).stream()
				.collect(Collectors.toMap(SavedRecipeJpaEntity::getRecipeId, SavedRecipeJpaEntity::isFavorite));
	}
}
