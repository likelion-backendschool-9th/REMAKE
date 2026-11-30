package com.remake.admin.adapter.out.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.admin.application.port.out.CountPendingReportPostsPort;

import lombok.RequiredArgsConstructor;

/** 신고가 대기 중인 공유 글 수. 같은 글은 한 건이다. */
@Component
@RequiredArgsConstructor
class PendingReportCountPersistenceAdapter implements CountPendingReportPostsPort {

	private final JdbcTemplate jdbc;

	@Override
	public long countPendingPosts() {
		Long count = jdbc.queryForObject("""
				SELECT COUNT(DISTINCT shared_recipe_id)
				FROM shared_recipe_reports
				WHERE status = 'PENDING'
				""", Long.class);
		return count == null ? 0 : count;
	}
}
