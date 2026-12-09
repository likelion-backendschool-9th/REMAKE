package com.remake.share.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.out.HourlyRecipeRankPort;
import com.remake.share.domain.SharedRecipeRankingPolicy;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class HourlyRecipeRankPersistenceAdapter implements HourlyRecipeRankPort {
	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public boolean claim(LocalDateTime baselineAt, LocalDateTime createdAt) {
		return jdbc.update("""
				INSERT INTO shared_recipe_hourly_rank_batches (baseline_at, created_at)
				VALUES (:baseline, :created) ON CONFLICT DO NOTHING
				""", Map.of("baseline", baselineAt, "created", createdAt)) == 1;
	}

	@Override
	public void capture(LocalDateTime weekStart, LocalDateTime baselineAt) {
		jdbc.update(SharedRecipeRankingPersistenceAdapter.POPULAR + """
				INSERT INTO shared_recipe_hourly_rank_items (baseline_at, shared_recipe_id, rank_no)
				SELECT :now, id, rank_no FROM ranked WHERE rank_no <= :limit
				""", Map.of("weekStart", weekStart, "weekEnd", weekStart.plusWeeks(1), "now", baselineAt,
				"excludeOwn", SharedRecipeRankingPolicy.EXCLUDE_OWN_SAVES,
				"limit", SharedRecipeRankingPolicy.POPULAR_LIMIT));
	}

	@Override
	public void deleteBefore(LocalDateTime cutoff) {
		jdbc.update("DELETE FROM shared_recipe_hourly_rank_batches WHERE baseline_at < :cutoff",
				Map.of("cutoff", cutoff));
	}
}
