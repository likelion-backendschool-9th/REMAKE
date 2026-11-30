package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;

import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.UserSanctionPolicy;

public interface ManageSharedRecipeReportPort {

	/**
	 * 신고된 글 행을 잠그고 작성자·상태·사진 키·신고 수를 돌려준다. 글이 없으면 empty.
	 * 호출 전에 ManageSharedRecipePort.lockDeletionAndSettlement()를 먼저 불러야 한다.
	 */
	Optional<ReportedPost> lockReportedPost(Long sharedRecipeId);

	/** 작성자 회원 행을 잠그고, 지금까지 확정된 제재(위반) 수를 돌려준다. */
	long lockAuthorAndCountSanctions(Long authorId);

	void saveSanction(Long userId, Long sharedRecipeId, Long adminId, UserSanctionPolicy.Step step,
			LocalDateTime startsAt);

	void markReportsDone(Long sharedRecipeId, SharedRecipeReportResult result, Long adminId, LocalDateTime now);

	void hidePost(Long sharedRecipeId, LocalDateTime now);

	record ReportedPost(Long id, Long authorId, SharedRecipe.Status status, String imageKey, long reportCount,
			long pendingCount) { }
}
