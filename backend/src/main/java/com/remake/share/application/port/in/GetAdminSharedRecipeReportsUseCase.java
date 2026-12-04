package com.remake.share.application.port.in;

import java.time.LocalDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.SharedRecipeReportStatus;
import com.remake.share.domain.UserSanctionPolicy;

public interface GetAdminSharedRecipeReportsUseCase {

	/** status는 PENDING(대기 신고가 있는 글) 또는 DONE(대기 신고가 없는 글). 생략하면 PENDING이다. */
	AdminReportList getReports(String status, int page, int size);

	/** pendingCount는 대기 신고가 있는 글 수로, 메뉴 숫자와 같다. */
	record AdminReportList(long pendingCount, List<AdminReportItem> content, int page, int size, long totalElements,
			boolean hasNext) { }

	/**
	 * 같은 글의 신고는 한 행이다. result·handledAt·handledBy·sanction은 처리된 글(DONE)에만 채운다.
	 * imageUrl은 공개(VISIBLE) 글에만 채운다(상세 API 66과 같음).
	 */
	record AdminReportItem(Long sharedRecipeId, String title, @Schema(nullable = true) String imageUrl,
			long reportCount, List<AdminReportReasonCount> reasonCounts,
			LocalDateTime lastReportedAt, long authorViolationCount, SharedRecipeReportStatus status,
			SharedRecipeReportResult result, AdminReportSanctionSummary sanction, LocalDateTime handledAt, Long handledBy) { }

	record AdminReportReasonCount(SharedRecipeReportReason reason, long count) { }

	record AdminReportSanctionSummary(int level, UserSanctionPolicy.Type type, Integer days) { }
}
