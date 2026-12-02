package com.remake.quota.application.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.quota.application.port.in.GetWeeklyRewardGrantsUseCase;
import com.remake.quota.application.port.out.LoadWeeklyRewardGrantPort;
import com.remake.quota.domain.WeeklyRewardPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class WeeklyRewardGrantQueryService implements GetWeeklyRewardGrantsUseCase {
	private final LoadWeeklyRewardGrantPort grants;

	@Override
	@Transactional(readOnly = true)
	public List<WeeklyRewardGrant> getGrants(Collection<LocalDate> weekStarts) {
		if (weekStarts.isEmpty()) {
			return List.of();
		}
		return grants.findWeeklyGrants(weekStarts).stream()
				.map(row -> new WeeklyRewardGrant(row.weekStart(), row.rank(), row.userId(), row.amount(),
						row.grantedAt()))
				.toList();
	}

	@Override
	public int rewardAmount(int rank) {
		return WeeklyRewardPolicy.amountOf(rank);
	}
}
