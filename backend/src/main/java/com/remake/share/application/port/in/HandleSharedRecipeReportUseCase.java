package com.remake.share.application.port.in;

import java.time.LocalDateTime;

import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.UserSanctionPolicy;

public interface HandleSharedRecipeReportUseCase {

	/** 한 글의 대기 신고를 모두 처리한다. 적용된 제재가 없으면 sanction은 null이다. */
	Result handle(Long adminId, Long sharedRecipeId, SharedRecipeReportResult result);

	record Result(SharedRecipeReportResult result, Sanction sanction) { }

	record Sanction(int level, UserSanctionPolicy.Type type, LocalDateTime endsAt) { }
}
