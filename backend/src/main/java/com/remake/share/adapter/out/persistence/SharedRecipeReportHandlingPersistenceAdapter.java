package com.remake.share.adapter.out.persistence;

import java.sql.Types;
import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.share.application.port.out.ManageSharedRecipeReportPort;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class SharedRecipeReportHandlingPersistenceAdapter implements ManageSharedRecipeReportPort {

	private final JdbcClient jdbc;

	@Override
	public Optional<ReportedPost> lockReportedPost(Long sharedRecipeId) {
		Optional<ReportedPost> locked = jdbc.sql("""
				SELECT p.id, r.user_id AS author_id, p.status, p.image_key
				FROM shared_recipes p JOIN recipes r ON r.id = p.recipe_id
				WHERE p.id = ? FOR UPDATE OF p
				""").param(sharedRecipeId).query((rs, n) -> new ReportedPost(rs.getLong("id"),
						rs.getLong("author_id"), SharedRecipe.Status.valueOf(rs.getString("status")),
						rs.getString("image_key"), 0L, 0L)).optional();
		return locked.map(post -> new ReportedPost(post.id(), post.authorId(), post.status(), post.imageKey(),
				count("SELECT count(*) FROM shared_recipe_reports WHERE shared_recipe_id = ?", sharedRecipeId),
				count("SELECT count(*) FROM shared_recipe_reports WHERE shared_recipe_id = ? AND status = 'PENDING'",
						sharedRecipeId)));
	}

	@Override
	public long lockAuthorAndCountSanctions(Long authorId) {
		jdbc.sql("SELECT id FROM users WHERE id = ? FOR UPDATE").param(authorId).query(Long.class).single();
		return count("SELECT count(*) FROM user_sanctions WHERE user_id = ?", authorId);
	}

	@Override
	public void saveSanction(Long userId, Long sharedRecipeId, Long adminId, UserSanctionPolicy.Step step,
			LocalDateTime startsAt) {
		LocalDateTime endsAt = step.endsAt(startsAt);
		jdbc.sql("""
				INSERT INTO user_sanctions (user_id, shared_recipe_id, level, type, starts_at, ends_at, admin_id, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				""").param(userId).param(sharedRecipeId).param(step.level()).param(step.type().name())
				.param(startsAt).param(new SqlParameterValue(Types.TIMESTAMP, endsAt)).param(adminId)
				.param(startsAt).update();
	}

	@Override
	public void markReportsDone(Long sharedRecipeId, SharedRecipeReportResult result, Long adminId,
			LocalDateTime now) {
		jdbc.sql("""
				UPDATE shared_recipe_reports SET status = 'DONE', result = ?, handled_by = ?, handled_at = ?
				WHERE shared_recipe_id = ? AND status = 'PENDING'
				""").param(result.name()).param(adminId).param(now).param(sharedRecipeId).update();
	}

	@Override
	public void hidePost(Long sharedRecipeId, LocalDateTime now) {
		jdbc.sql("UPDATE shared_recipes SET status = 'HIDDEN', hidden_at = COALESCE(hidden_at, ?), updated_at = ? WHERE id = ? AND status = 'VISIBLE'")
				.param(now).param(now).param(sharedRecipeId).update();
	}

	private long count(String sql, Object... params) {
		var spec = jdbc.sql(sql);
		for (Object param : params) {
			spec = spec.param(param);
		}
		return spec.query(Long.class).single();
	}
}
