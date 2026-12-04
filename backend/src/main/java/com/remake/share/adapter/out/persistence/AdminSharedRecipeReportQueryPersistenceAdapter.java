package com.remake.share.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.SharedRecipeReportStatus;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class AdminSharedRecipeReportQueryPersistenceAdapter implements LoadAdminSharedRecipeReportPort {

	// 글별 집계 → 가장 최근 처리 한 건 → 그 처리로 생긴 제재(시작 시각이 처리 시각과 같은 행)
	private static final String REPORTED_POSTS = """
			WITH reports_by_post AS (
			    SELECT shared_recipe_id, count(*) AS report_count, max(created_at) AS last_reported_at,
			           count(*) FILTER (WHERE status = 'PENDING') AS pending_count
			    FROM shared_recipe_reports
			    GROUP BY shared_recipe_id
			), latest AS (
			    SELECT DISTINCT ON (shared_recipe_id) shared_recipe_id, result, handled_at, handled_by
			    FROM shared_recipe_reports
			    WHERE status = 'DONE'
			    ORDER BY shared_recipe_id, handled_at DESC, id DESC
			)
			""";

	private final JdbcClient jdbc;

	@Override
	public long countPostsWithPendingReports() {
		return jdbc.sql("SELECT count(DISTINCT shared_recipe_id) FROM shared_recipe_reports WHERE status = 'PENDING'")
				.query(Long.class).single();
	}

	@Override
	public long countReportedPosts(boolean pendingOnly) {
		return jdbc.sql("""
				SELECT count(*) FROM (
				    SELECT shared_recipe_id FROM shared_recipe_reports
				    GROUP BY shared_recipe_id
				    HAVING count(*) FILTER (WHERE status = 'PENDING') %s 0
				) grouped
				""".formatted(pendingOnly ? ">" : "=")).query(Long.class).single();
	}

	@Override
	public List<ReportedPostRow> findReportedPosts(boolean pendingOnly, int limit, long offset) {
		// 조건은 두 값 중 하나뿐이라 문자열로 고른다. 사용자 입력은 들어가지 않는다.
		return jdbc.sql(REPORTED_POSTS + """
				SELECT p.id AS shared_recipe_id, p.title, rb.report_count, rb.last_reported_at, rb.pending_count,
				       r.user_id AS author_id,
				       (SELECT count(*) FROM user_sanctions us WHERE us.user_id = r.user_id) AS author_violation_count,
				       l.result, l.handled_at, l.handled_by, s.level AS sanction_level, s.type AS sanction_type,
				       p.status, p.image_key, p.edited_at
				FROM reports_by_post rb
				JOIN shared_recipes p ON p.id = rb.shared_recipe_id
				JOIN recipes r ON r.id = p.recipe_id
				LEFT JOIN latest l ON l.shared_recipe_id = p.id
				LEFT JOIN user_sanctions s ON s.shared_recipe_id = p.id AND s.starts_at = l.handled_at
				WHERE rb.pending_count %s 0
				ORDER BY rb.report_count DESC, rb.last_reported_at DESC, p.id DESC
				LIMIT ? OFFSET ?
				""".formatted(pendingOnly ? ">" : "=")).param(limit).param(offset)
				.query((rs, n) -> reportedPost(rs)).list();
	}

	@Override
	public List<ReasonRow> findReasonCounts(Collection<Long> sharedRecipeIds) {
		if (sharedRecipeIds.isEmpty()) {
			return List.of();
		}
		String placeholders = sharedRecipeIds.stream().map(id -> "?").collect(Collectors.joining(", "));
		var spec = jdbc.sql("""
				SELECT shared_recipe_id, reason, count(*) AS count
				FROM shared_recipe_reports
				WHERE shared_recipe_id IN (%s)
				GROUP BY shared_recipe_id, reason
				""".formatted(placeholders));
		for (Long id : sharedRecipeIds) {
			spec = spec.param(id);
		}
		return spec.query((rs, n) -> new ReasonRow(rs.getLong("shared_recipe_id"),
				SharedRecipeReportReason.valueOf(rs.getString("reason")), rs.getLong("count"))).list();
	}

	@Override
	public List<ReportRow> findReports(Long sharedRecipeId) {
		return jdbc.sql("""
				SELECT created_at, reason, reporter_id, status, result, handled_at, handled_by
				FROM shared_recipe_reports
				WHERE shared_recipe_id = ?
				ORDER BY created_at, id
				""").param(sharedRecipeId).query((rs, n) -> new ReportRow(
				rs.getTimestamp("created_at").toLocalDateTime(),
				SharedRecipeReportReason.valueOf(rs.getString("reason")),
				rs.getLong("reporter_id"),
				SharedRecipeReportStatus.valueOf(rs.getString("status")),
				rs.getString("result") == null ? null : SharedRecipeReportResult.valueOf(rs.getString("result")),
				timestamp(rs, "handled_at"),
				rs.getObject("handled_by") == null ? null : rs.getLong("handled_by"))).list();
	}

	@Override
	public List<SanctionRow> findSanctions(Long userId) {
		return jdbc.sql("""
				SELECT shared_recipe_id, level, type, starts_at, ends_at
				FROM user_sanctions
				WHERE user_id = ?
				ORDER BY level
				""").param(userId).query((rs, n) -> new SanctionRow(rs.getLong("shared_recipe_id"),
				rs.getInt("level"), UserSanctionPolicy.Type.valueOf(rs.getString("type")),
				rs.getTimestamp("starts_at").toLocalDateTime(), timestamp(rs, "ends_at"))).list();
	}

	private static ReportedPostRow reportedPost(ResultSet rs) throws SQLException {
		return new ReportedPostRow(rs.getLong("shared_recipe_id"), rs.getString("title"),
				rs.getLong("report_count"), rs.getTimestamp("last_reported_at").toLocalDateTime(),
				rs.getLong("pending_count"), rs.getLong("author_id"), rs.getLong("author_violation_count"),
				rs.getString("result") == null ? null : SharedRecipeReportResult.valueOf(rs.getString("result")),
				timestamp(rs, "handled_at"),
				rs.getObject("handled_by") == null ? null : rs.getLong("handled_by"),
				rs.getObject("sanction_level") == null ? null : rs.getInt("sanction_level"),
				rs.getString("sanction_type") == null ? null
						: UserSanctionPolicy.Type.valueOf(rs.getString("sanction_type")),
				SharedRecipe.Status.valueOf(rs.getString("status")),
				rs.getString("image_key"),
				timestamp(rs, "edited_at"));
	}

	private static LocalDateTime timestamp(ResultSet rs, String column) throws SQLException {
		var value = rs.getTimestamp(column);
		return value == null ? null : value.toLocalDateTime();
	}
}
