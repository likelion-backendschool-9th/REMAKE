package com.remake.share.adapter.out.persistence;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class HiddenSharedRecipeRetentionPersistenceAdapter implements ExpireHiddenSharedRecipePort {
	private final JdbcTemplate jdbc;

	@Override
	public long countUnresolvedHiddenPosts() {
		return jdbc.queryForObject("SELECT count(*) FROM shared_recipes WHERE status = 'HIDDEN' AND hidden_at IS NULL", Long.class);
	}

	@Override
	public List<ExpiredPost> lockExpired(LocalDateTime cutoff) {
		return jdbc.query("""
				SELECT id, image_key FROM shared_recipes
				WHERE status = 'HIDDEN' AND content_purged_at IS NULL AND hidden_at <= ?
				ORDER BY hidden_at, id LIMIT 50 FOR UPDATE SKIP LOCKED
				""", (rs, n) -> new ExpiredPost(rs.getLong("id"), rs.getString("image_key")), cutoff);
	}

	@Override
	public void purge(Long id, LocalDateTime now) {
		jdbc.update("""
				UPDATE shared_recipes SET title = NULL, image_key = NULL, content_purged_at = ?, updated_at = ?
				WHERE id = ? AND status = 'HIDDEN' AND content_purged_at IS NULL
				""", now, now, id);
	}
}
