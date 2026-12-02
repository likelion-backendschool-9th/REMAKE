package com.remake.share.application.port.out;

import java.time.LocalDate;
import java.util.List;

public interface LoadAdminWeeklyRewardPort {

	/** 확정을 마친 주의 시작일. 순위·보상이 없는 빈 주도 포함하고 최신순이다. */
	List<LocalDate> findSettledWeeks();

	/** 그 주의 확정 순위 중 limit위까지. 작성자가 삭제한 글도 확정 당시 순위대로 남는다. */
	List<TopRow> findTop(LocalDate weekStart, int limit);

	record TopRow(int rank, Long sharedRecipeId, String title, int saveCount, Long authorId) { }
}
