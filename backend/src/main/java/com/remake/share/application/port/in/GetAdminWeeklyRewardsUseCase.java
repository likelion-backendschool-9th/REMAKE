package com.remake.share.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface GetAdminWeeklyRewardsUseCase {

	/**
	 * 주간 상위 3개와 보상 이력(API 71). week는 주 시작일(월요일, YYYY-MM-DD)이고 생략하면 지난주다.
	 * 형식이 틀리거나 월요일이 아니면 INVALID_INPUT이다. 아직 확정하지 않은 주는 top이 비고 grantedAt이 null이다.
	 */
	AdminWeeklyRewards getWeeklyRewards(String week);

	/** weeks는 확정을 마친 주의 시작일(최신순)이고, history는 같은 주들의 보상 이력이다. 빈 주도 포함한다. */
	record AdminWeeklyRewards(List<LocalDate> weeks, AdminRewardWeek week, List<AdminRewardHistory> history) { }

	/** weekEnd는 일요일이다. grantedAt은 그 주 보상을 처음 지급한 시각으로, 지급한 건이 없으면 null이다. */
	record AdminRewardWeek(LocalDate weekStart, LocalDate weekEnd, LocalDateTime grantedAt, List<AdminRewardTop> top) { }

	/**
	 * reward는 순위별 보상 횟수이고 granted는 실제로 지급했는지다(탈퇴한 작성자는 순위에 남지만 지급하지 않는다).
	 * title은 작성자가 삭제한 글이면 null이다.
	 */
	record AdminRewardTop(int rank, Long sharedRecipeId, String title, int saveCount, Long authorId, int reward,
			boolean granted) { }

	record AdminRewardHistory(LocalDate weekStart, List<AdminRewardWinner> winners, int totalReward) { }

	record AdminRewardWinner(int rank, Long userId) { }
}
