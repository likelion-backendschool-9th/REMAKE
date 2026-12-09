package com.remake.share.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.share.application.port.out.LoadSharedRecipeRankingPort;
import com.remake.share.domain.SharedRecipeRankingPolicy;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class SharedRecipeRankingPersistenceAdapter implements LoadSharedRecipeRankingPort {
	/** 제안: 저장 수 동점은 먼저 공유한 글 우선. 같은 공유 시각은 ID로 순서를 고정한다. */
	private static final String POPULAR_ORDER = "weekly_save_count DESC, created_at ASC, id ASC";
	private static final String COUNTS = """
			WITH counts AS (
				SELECT p.id, p.recipe_id, p.title, p.created_at, p.image_key, p.edited_at, COUNT(s.id) AS weekly_save_count
				FROM shared_recipes p
				JOIN recipes r ON r.id = p.recipe_id
				LEFT JOIN saved_recipes s ON s.shared_recipe_id = p.id
					AND s.saved_at >= :weekStart AND s.saved_at < :weekEnd AND s.saved_at <= :now
					AND (NOT :excludeOwn OR s.user_id <> r.user_id)
				WHERE p.status = 'VISIBLE'
				GROUP BY p.id
			)
			""";
	static final String POPULAR = COUNTS + """
			, ranked AS (
				SELECT counts.*, ROW_NUMBER() OVER (ORDER BY %s) AS rank_no FROM counts
				WHERE weekly_save_count > 0
			)
			""".formatted(POPULAR_ORDER);
	// 제목·검색어 양쪽의 POSIX 공백(스페이스·탭·줄바꿈 등)과 전각 공백·NBSP를 무시한다.
	// 모든 목록/count가 같은 조건을 쓰며 %, _ 등은 strpos로 문자 그대로 비교한다.
	private static final String SEARCH = "strpos(regexp_replace(lower(title), '[[:space:]\u3000\u00a0]', '', 'g'), "
			+ "regexp_replace(lower(:query), '[[:space:]\u3000\u00a0]', '', 'g')) > 0";
	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public Page<Row> popular(LocalDateTime weekStart, LocalDateTime now, String query, int page, int size) {
		var params = parameters(query, page, size).addValue("weekStart", weekStart).addValue("weekEnd", weekStart.plusWeeks(1)).addValue("now", now)
				.addValue("baselineAt", now.truncatedTo(ChronoUnit.HOURS))
				.addValue("excludeOwn", SharedRecipeRankingPolicy.EXCLUDE_OWN_SAVES)
				.addValue("limit", SharedRecipeRankingPolicy.POPULAR_LIMIT);
		// TOP 100과 전체 순위를 먼저 정하고 검색한다. 검색·페이지가 바뀌어도 순위는 같다.
		String selected = "SELECT * FROM ranked WHERE rank_no <= :limit AND " + SEARCH;
		Long total = jdbc.queryForObject(POPULAR + "SELECT COUNT(*) FROM (" + selected + ") matched",
				params, Long.class);
		var rows = jdbc.query(POPULAR + """
				SELECT p.*, previous.rank_no AS previous_rank FROM (
				""" + selected + """
				) p LEFT JOIN shared_recipe_hourly_rank_items previous
					ON previous.shared_recipe_id = p.id AND previous.baseline_at = :baselineAt
				ORDER BY p.rank_no LIMIT :size OFFSET :offset
				""", params, (rs, number) -> row(rs, rs.getInt("rank_no"), rs.getObject("previous_rank", Integer.class)));
		return new PageImpl<>(rows, PageRequest.of(page, size), total);
	}

	/** 순위 없는 공개 글은 TOP 100 뒤에 최신순으로 붙이며 TOP 3 조회에는 사용하지 않는다. */
	@Override
	public Page<Row> popularListing(LocalDateTime weekStart, LocalDateTime now, String query, int page, int size) {
		var params = rankingParameters(weekStart, now, query, page, size);
		String listing = POPULAR + """
				, listing AS (
					SELECT * FROM ranked WHERE rank_no <= :limit
					UNION ALL
					SELECT counts.*, NULL::bigint AS rank_no FROM counts WHERE weekly_save_count = 0
				)
				""";
		Long total = jdbc.queryForObject(listing + "SELECT COUNT(*) FROM listing WHERE " + SEARCH, params, Long.class);
		var rows = jdbc.query(listing + """
				SELECT p.*, previous.rank_no AS previous_rank FROM listing p
				LEFT JOIN shared_recipe_hourly_rank_items previous
				ON previous.shared_recipe_id = p.id AND previous.baseline_at = :baselineAt
				WHERE
				""" + SEARCH + """
				 ORDER BY p.rank_no ASC NULLS LAST, p.created_at DESC, p.id DESC LIMIT :size OFFSET :offset
				""", params, (rs, number) -> row(rs, (rs.getObject("rank_no") == null ? null : rs.getInt("rank_no")), rs.getObject("previous_rank", Integer.class)));
		return new PageImpl<>(rows, PageRequest.of(page, size), total);
	}

	private static final String UNRANKED = """
			 FROM counts WHERE weekly_save_count = 0 AND created_at <= :publishedBefore
			 AND NOT EXISTS (SELECT 1 FROM shared_ranking_snapshot_items i
				 WHERE i.snapshot_id = :snapshot AND i.shared_recipe_id = counts.id)
			 AND
			""" + SEARCH;

	@Override
	public List<Row> unrankedAfter(LocalDateTime weekStart, LocalDateTime now, LocalDateTime publishedBefore,
			String query, UUID snapshotId, LocalDateTime sharedAt, long id, int size) {
		var params = unrankedParameters(weekStart, now, publishedBefore, query, snapshotId)
				.addValue("time", sharedAt).addValue("id", id).addValue("size", size);
		String boundary = sharedAt == null ? "" : " AND (created_at, id) < (:time, :id)";
		return jdbc.query(COUNTS + "SELECT *" + UNRANKED + boundary
				+ " ORDER BY created_at DESC, id DESC LIMIT :size", params, (rs, number) -> row(rs, null, null));
	}

	@Override
	public long countUnranked(LocalDateTime weekStart, LocalDateTime now, LocalDateTime publishedBefore,
			String query, UUID snapshotId) {
		return jdbc.queryForObject(COUNTS + "SELECT COUNT(*)" + UNRANKED,
				unrankedParameters(weekStart, now, publishedBefore, query, snapshotId), Long.class);
	}

	private MapSqlParameterSource rankingParameters(LocalDateTime weekStart, LocalDateTime now,
			String query, int page, int size) {
		return parameters(query, page, size).addValue("weekStart", weekStart).addValue("weekEnd", weekStart.plusWeeks(1)).addValue("now", now)
				.addValue("baselineAt", now.truncatedTo(ChronoUnit.HOURS))
				.addValue("excludeOwn", SharedRecipeRankingPolicy.EXCLUDE_OWN_SAVES)
				.addValue("limit", SharedRecipeRankingPolicy.POPULAR_LIMIT);
	}

	private MapSqlParameterSource unrankedParameters(LocalDateTime weekStart, LocalDateTime now,
			LocalDateTime publishedBefore, String query, UUID snapshotId) {
		return rankingParameters(weekStart, now, query, 0, 1)
				.addValue("publishedBefore", publishedBefore).addValue("snapshot", snapshotId);
	}

	@Override
	public Page<Row> latest(String query, int page, int size) {
		var params = parameters(query, page, size);
		String from = " FROM shared_recipes WHERE status = 'VISIBLE' AND " + SEARCH;
		Long total = jdbc.queryForObject("SELECT COUNT(*)" + from, params, Long.class);
		var rows = jdbc.query("SELECT id, recipe_id, title, created_at, image_key, edited_at" + from
				+ " ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset", params,
				(rs, number) -> row(rs, null, null));
		return new PageImpl<>(rows, PageRequest.of(page, size), total);
	}

	@Override
	public java.util.List<Row> latestAfter(String query, LocalDateTime sharedAt, long id, int size) {
		var params = new MapSqlParameterSource("query", query).addValue("time", sharedAt)
				.addValue("id", id).addValue("size", size);
		String boundary = sharedAt == null ? "" : " AND (created_at, id) < (:time, :id)";
		return jdbc.query("SELECT id, recipe_id, title, created_at, image_key, edited_at FROM shared_recipes"
				+ " WHERE status = 'VISIBLE' AND " + SEARCH + boundary
				+ " ORDER BY created_at DESC, id DESC LIMIT :size", params, (rs, n) -> row(rs, null, null));
	}

	private MapSqlParameterSource parameters(String query, int page, int size) {
		return new MapSqlParameterSource("query", query).addValue("size", size)
				.addValue("offset", (long) page * size);
	}

	private Row row(ResultSet rs, Integer rank, Integer previousRank) throws SQLException {
		return new Row(rs.getLong("id"), rs.getLong("recipe_id"), rs.getString("title"),
				rs.getTimestamp("created_at").toLocalDateTime(), rank, previousRank,
				rs.getString("image_key"), rs.getObject("edited_at", LocalDateTime.class));
	}
}
