package com.remake.quota.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface GetWeeklyRewardGrantsUseCase {

	/** 주간 보상으로 실제 지급한 건만 준다(운영자 조정 제외). 주 시작일 최신순, 같은 주는 순위순이다. */
	List<WeeklyRewardGrant> getGrants(Collection<LocalDate> weekStarts);

	/** 순위별 보상 횟수(1위 10, 2위 6, 3위 3). 지급하지 않은 순위의 예정 횟수를 보여 줄 때 쓴다. */
	int rewardAmount(int rank);

	record WeeklyRewardGrant(LocalDate weekStart, int rank, Long userId, int amount, LocalDateTime grantedAt) { }
}
