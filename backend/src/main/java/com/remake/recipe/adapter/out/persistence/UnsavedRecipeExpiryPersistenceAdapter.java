package com.remake.recipe.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.recipe.application.port.out.LoadUnsavedRecipeExpiryPort;
import com.remake.recipe.domain.UnsavedRecipeExpiryCount;

import lombok.RequiredArgsConstructor;

/**
 * #681의 expiresAt(만든 KST 날짜 + 3일)과 같은 기준으로 집계한다.
 * 저장한 레시피·식단표 레시피(MEAL_PLAN, #682 전까지)는 제외한다.
 */
@Component
@RequiredArgsConstructor
class UnsavedRecipeExpiryPersistenceAdapter implements LoadUnsavedRecipeExpiryPort {

	// created_at은 앱의 KST LocalDateTime(timestamp). 만든 날짜 + 3일이 만료일(#681과 동일).
	private static final String COUNTS_EXPIRING_ON = """
			SELECT r.user_id AS user_id, COUNT(*) AS cnt
			FROM recipes r
			WHERE r.source <> 'MEAL_PLAN'
			  AND (r.created_at)::date + 3 = :expiryDate
			  AND NOT EXISTS (
			      SELECT 1 FROM saved_recipes s
			      WHERE s.user_id = r.user_id AND s.recipe_id = r.id
			  )
			GROUP BY r.user_id
			""";

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public List<UnsavedRecipeExpiryCount> findCountsExpiringOn(LocalDate expiryDateKst) {
		return jdbc.query(
				COUNTS_EXPIRING_ON,
				new MapSqlParameterSource("expiryDate", expiryDateKst),
				(rs, rowNum) -> new UnsavedRecipeExpiryCount(rs.getLong("user_id"), rs.getLong("cnt")));
	}
}
