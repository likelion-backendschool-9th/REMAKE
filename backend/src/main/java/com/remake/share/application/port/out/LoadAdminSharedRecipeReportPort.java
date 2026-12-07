package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.SharedRecipeReportStatus;
import com.remake.share.domain.UserSanctionPolicy;

public interface LoadAdminSharedRecipeReportPort {

	/** 대기 신고가 있는 글 수(메뉴 숫자). */
	long countPostsWithPendingReports();

	/** pendingOnly면 대기 신고가 있는 글, 아니면 대기 신고가 없는 글(처리 완료)의 수. */
	long countReportedPosts(boolean pendingOnly);

	/** 신고 많은 순 → 마지막 신고 최신 순. 처리 정보는 가장 최근 처리 한 건 기준이다. */
	List<ReportedPostRow> findReportedPosts(boolean pendingOnly, int limit, long offset);

	List<ReasonRow> findReasonCounts(Collection<Long> sharedRecipeIds);

	List<ReportRow> findReports(Long sharedRecipeId);

	List<SanctionRow> findSanctions(Long userId);

	record ReportedPostRow(Long sharedRecipeId, String title, long reportCount, LocalDateTime lastReportedAt,
			long pendingCount, Long authorId, long authorViolationCount, SharedRecipeReportResult latestResult,
			LocalDateTime latestHandledAt, Long latestHandledBy, Integer sanctionLevel,
			UserSanctionPolicy.Type sanctionType, SharedRecipe.Status status, String imageKey,
			LocalDateTime editedAt) { }

	record ReasonRow(Long sharedRecipeId, SharedRecipeReportReason reason, long count) { }

	record ReportRow(LocalDateTime reportedAt, SharedRecipeReportReason reason, Long reporterId,
			SharedRecipeReportStatus status, SharedRecipeReportResult result, LocalDateTime handledAt,
			Long handledBy) { }

	record SanctionRow(Long sharedRecipeId, int level, UserSanctionPolicy.Type type, LocalDateTime startsAt,
			LocalDateTime endsAt) { }
}
