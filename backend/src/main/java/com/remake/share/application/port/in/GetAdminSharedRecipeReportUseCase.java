package com.remake.share.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.remake.recipe.domain.RecipeUnit;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.share.domain.SharedRecipeReportStatus;
import com.remake.share.domain.UserSanctionPolicy;

public interface GetAdminSharedRecipeReportUseCase {

	/** 신고가 한 건도 없으면 REPORT_NOT_FOUND다. */
	AdminReportDetail getReport(Long adminId, Long sharedRecipeId);

	record AdminReportDetail(AdminReportSharedRecipe sharedRecipe, SharedRecipeReportStatus status, List<AdminReportEntry> reports,
			AdminReportAuthor author, AdminReportNextSanction nextSanction, AdminReportHandled handled) { }

	/** imageUrl은 공개(VISIBLE) 글에만 채운다. 사용자 화면과 같은 기준이다. */
	record AdminReportSharedRecipe(Long id, String title, String imageUrl, LocalDateTime createdAt, long saveCount,
			AdminReportRecipe recipe) { }

	record AdminReportRecipe(List<AdminReportIngredient> ingredients, List<String> steps, int servings, int time) { }

	record AdminReportIngredient(String name, BigDecimal amount, RecipeUnit unit) { }

	record AdminReportEntry(LocalDateTime reportedAt, SharedRecipeReportReason reason, Long reporterId) { }

	record AdminReportAuthor(Long userId, long violationCount, AdminReportSanctionEnd currentSanction) { }

	/** 다음 위반에 적용될 제재. 4차 이후에는 null이다. days가 null이면 영구다. */
	record AdminReportNextSanction(int level, UserSanctionPolicy.Type type, Integer days) { }

	record AdminReportSanctionEnd(int level, UserSanctionPolicy.Type type, LocalDateTime endsAt) { }

	record AdminReportHandled(SharedRecipeReportResult result, LocalDateTime handledAt, Long handledBy, AdminReportSanctionEnd sanction) { }
}
