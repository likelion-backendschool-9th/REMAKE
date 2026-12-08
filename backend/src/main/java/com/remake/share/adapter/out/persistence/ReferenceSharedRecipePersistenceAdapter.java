package com.remake.share.adapter.out.persistence;

import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.out.LoadReferenceSharedRecipePort;
import com.remake.share.application.port.out.LoadReferenceSharedRecipePort.PopularRecipe;
import com.remake.share.domain.SharedRecipeRankingPolicy;

import lombok.RequiredArgsConstructor;

/**
 * 공개 공유 레시피를 누적 저장 수로 고른다(#576). 저장 수는 공유 랭킹과 같게 작성자 본인의 저장을 빼고 센다.
 * 같은 레시피를 여러 주에 공유했으면 레시피 하나로 묶고 저장 수를 더한다. 저장 0번인 글도 맨 뒤에 들어간다.
 * 센 저장 수도 함께 돌려준다(식단표 요리 후보의 가점, #707).
 */
@Component
@RequiredArgsConstructor
class ReferenceSharedRecipePersistenceAdapter implements LoadReferenceSharedRecipePort {

	private static final String POPULAR_RECIPES = """
			SELECT p.recipe_id, COUNT(s.id) AS save_count
			FROM shared_recipes p
			JOIN recipes r ON r.id = p.recipe_id
			LEFT JOIN saved_recipes s ON s.shared_recipe_id = p.id
				AND (NOT :excludeOwn OR s.user_id <> r.user_id)
			WHERE p.status = 'VISIBLE'
			GROUP BY p.recipe_id
			ORDER BY COUNT(s.id) DESC, MAX(p.created_at) DESC, p.recipe_id DESC
			LIMIT :limit
			""";

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public List<PopularRecipe> popularRecipes(int limit) {
		var params = new MapSqlParameterSource("limit", limit)
				.addValue("excludeOwn", SharedRecipeRankingPolicy.EXCLUDE_OWN_SAVES);
		return jdbc.query(POPULAR_RECIPES, params,
				(rs, rowNum) -> new PopularRecipe(rs.getLong("recipe_id"), rs.getInt("save_count")));
	}
}
