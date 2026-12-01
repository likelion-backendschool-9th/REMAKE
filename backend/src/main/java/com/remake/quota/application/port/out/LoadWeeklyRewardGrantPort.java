package com.remake.quota.application.port.out;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface LoadWeeklyRewardGrantPort {

	/** 주간 보상 지급 건(grant_type = WEEKLY_REWARD)을 주 시작일 최신순, 순위순으로 준다. weekStarts는 비어 있으면 안 된다. */
	List<GrantRow> findWeeklyGrants(Collection<LocalDate> weekStarts);

	record GrantRow(LocalDate weekStart, int rank, Long userId, int amount, LocalDateTime grantedAt) { }
}
