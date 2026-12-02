package com.remake.quota.adapter.out.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.remake.quota.application.port.out.LoadWeeklyRewardGrantPort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class WeeklyRewardGrantQueryPersistenceAdapter implements LoadWeeklyRewardGrantPort {
	private final JdbcClient jdbc;

	@Override
	public List<GrantRow> findWeeklyGrants(Collection<LocalDate> weekStarts) {
		return jdbc.sql("""
				SELECT week_start, rank_no, user_id, amount, created_at
				FROM generation_quota_grants
				WHERE grant_type = 'WEEKLY_REWARD' AND week_start IN (:weeks)
				ORDER BY week_start DESC, rank_no
				""").param("weeks", weekStarts)
				.query((rs, n) -> new GrantRow(rs.getObject("week_start", LocalDate.class), rs.getInt("rank_no"),
						rs.getLong("user_id"), rs.getInt("amount"), rs.getObject("created_at", LocalDateTime.class)))
				.list();
	}
}
