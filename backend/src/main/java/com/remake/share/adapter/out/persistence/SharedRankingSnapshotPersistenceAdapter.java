package com.remake.share.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.out.LoadSharedRecipeRankingPort.Row;
import com.remake.share.application.port.out.SharedRankingSnapshotPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SharedRankingSnapshotPersistenceAdapter implements SharedRankingSnapshotPort {
	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public void save(Snapshot snapshot, List<Row> rows) {
		jdbc.update("""
				INSERT INTO shared_ranking_snapshots (id, user_id, query_hash, week_start, created_at, comparison_version)
				VALUES (:id, :user, :query, :week, :created, 1)
				""", Map.of("id", snapshot.id(), "user", snapshot.userId(), "query", snapshot.queryHash(),
				"week", snapshot.weekStart(), "created", snapshot.createdAt()));
		var params = rows.stream().map(row -> new MapSqlParameterSource("snapshot", snapshot.id())
				.addValue("post", row.id()).addValue("rank", row.rank()).addValue("previous", row.previousRank()))
				.toArray(MapSqlParameterSource[]::new);
		if (params.length > 0) {
			jdbc.batchUpdate("""
					INSERT INTO shared_ranking_snapshot_items (snapshot_id, shared_recipe_id, rank_no, previous_rank)
					VALUES (:snapshot, :post, :rank, :previous)
					""", params);
		}
	}

	@Override
	public Optional<Snapshot> find(UUID id, Long userId, String queryHash, LocalDateTime cutoff) {
		return jdbc.query("""
				SELECT * FROM shared_ranking_snapshots
				WHERE id = :id AND user_id = :user AND query_hash = :query AND created_at > :cutoff AND comparison_version = 1
				""", Map.of("id", id, "user", userId, "query", queryHash, "cutoff", cutoff),
				(rs, n) -> new Snapshot(id, userId, queryHash,
						rs.getObject("week_start", LocalDateTime.class), rs.getObject("created_at", LocalDateTime.class)))
				.stream().findFirst();
	}

	@Override
	public List<Row> visibleRows(UUID id) {
		return jdbc.query("""
				SELECT p.*, i.rank_no, i.previous_rank FROM shared_ranking_snapshot_items i
				JOIN shared_recipes p ON p.id = i.shared_recipe_id
				WHERE i.snapshot_id = :id AND p.status = 'VISIBLE'
				ORDER BY i.rank_no
				""", Map.of("id", id), (rs, n) -> new Row(rs.getLong("id"), rs.getLong("recipe_id"),
				rs.getString("title"), rs.getObject("created_at", LocalDateTime.class), rs.getInt("rank_no"),
				rs.getObject("previous_rank", Integer.class), rs.getString("image_key"),
				rs.getObject("edited_at", LocalDateTime.class)));
	}

	@Override
	public void deleteBefore(LocalDateTime cutoff) {
		jdbc.update("DELETE FROM shared_ranking_snapshots WHERE created_at <= :cutoff", Map.of("cutoff", cutoff));
	}
}
