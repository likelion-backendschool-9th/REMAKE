package com.remake.share.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.share.application.port.out.LoadAdminWeeklyRewardPort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class AdminWeeklyRewardQueryPersistenceAdapter implements LoadAdminWeeklyRewardPort {
	private final JdbcClient jdbc;

	@Override
	public List<LocalDate> findSettledWeeks() {
		return jdbc.sql("SELECT week_start FROM shared_recipe_weekly_settlements ORDER BY week_start DESC")
				.query((rs, n) -> rs.getObject("week_start", LocalDate.class)).list();
	}

	@Override
	public List<TopRow> findTop(LocalDate weekStart, int limit) {
		// 작성자는 원본 레시피의 주인이다. 글을 삭제해도 확정 순위 행은 남고 제목만 비어 있다(V33).
		return jdbc.sql("""
				SELECT k.rank_no, p.id AS shared_recipe_id, p.title, k.save_count, r.user_id AS author_id
				FROM shared_recipe_weekly_ranks k
				JOIN shared_recipes p ON p.id = k.shared_recipe_id
				JOIN recipes r ON r.id = p.recipe_id
				WHERE k.week_start = :week AND k.rank_no <= :limit
				ORDER BY k.rank_no
				""").param("week", weekStart).param("limit", limit)
				.query((rs, n) -> new TopRow(rs.getInt("rank_no"), rs.getLong("shared_recipe_id"),
						rs.getString("title"), rs.getInt("save_count"), rs.getLong("author_id")))
				.list();
	}
}
