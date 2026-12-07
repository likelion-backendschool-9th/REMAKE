package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.recipe.application.port.in.GetRecipeSaveStateUseCase;
import com.remake.recipe.domain.Recipe;
import com.remake.share.application.port.in.GetAdminSharedRecipeReportUseCase;
import com.remake.share.application.port.in.GetAdminSharedRecipeReportsUseCase;
import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort;
import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort.ReasonRow;
import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort.ReportRow;
import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort.ReportedPostRow;
import com.remake.share.application.port.out.LoadAdminSharedRecipeReportPort.SanctionRow;
import com.remake.share.application.port.out.LoadSharedRecipePort;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeReportStatus;
import com.remake.share.domain.UserSanctionPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class AdminSharedRecipeReportQueryService implements GetAdminSharedRecipeReportsUseCase,
		GetAdminSharedRecipeReportUseCase {
	private final LoadAdminSharedRecipeReportPort reports;
	private final LoadSharedRecipePort sharedRecipes;
	private final GetRecipeForSharingUseCase recipes;
	private final GetRecipeSaveStateUseCase saves;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public AdminReportList getReports(String status, int page, int size) {
		SharedRecipeReportStatus filter = parseStatus(status);
		if (page < 0 || size < 1 || size > 100) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		boolean pendingOnly = filter == SharedRecipeReportStatus.PENDING;
		long total = reports.countReportedPosts(pendingOnly);
		List<ReportedPostRow> rows = reports.findReportedPosts(pendingOnly, size, (long) page * size);
		Map<Long, List<AdminReportReasonCount>> reasons = reports.findReasonCounts(
				rows.stream().map(ReportedPostRow::sharedRecipeId).toList()).stream()
				.collect(Collectors.groupingBy(ReasonRow::sharedRecipeId, Collectors.mapping(
						row -> new AdminReportReasonCount(row.reason(), row.count()), Collectors.toList())));
		List<AdminReportItem> content = rows.stream()
				.map(row -> toItem(row, reasons.getOrDefault(row.sharedRecipeId(), List.of()))).toList();
		return new AdminReportList(reports.countPostsWithPendingReports(), content, page, size, total,
				(long) (page + 1) * size < total);
	}

	@Override
	@Transactional(readOnly = true)
	public AdminReportDetail getReport(Long adminId, Long sharedRecipeId) {
		List<ReportRow> rows = reports.findReports(sharedRecipeId);
		if (rows.isEmpty()) {
			throw new BusinessException(ErrorCode.REPORT_NOT_FOUND);
		}
		SharedRecipe post = sharedRecipes.findById(sharedRecipeId)
				.orElseThrow(() -> new BusinessException(ErrorCode.REPORT_NOT_FOUND));
		Recipe recipe = recipes.getSharedContent(post.recipeId());
		Long authorId = recipe.userId();
		LocalDateTime now = LocalDateTime.now(clock);
		List<SanctionRow> sanctions = reports.findSanctions(authorId);
		UserSanctionPolicy.Step next = UserSanctionPolicy.next(sanctions.size()).orElse(null);
		long saveCount = saves.getSaveState(adminId, recipe.id(), post.id()).saveCount();

		AdminReportSanctionEnd current = sanctions.stream()
				.filter(s -> s.endsAt() == null || s.endsAt().isAfter(now))
				.max(Comparator.comparingInt(SanctionRow::level))
				.map(this::toEnd).orElse(null);
		AdminReportHandled handled = rows.stream().filter(r -> r.status() == SharedRecipeReportStatus.DONE)
				.max(Comparator.comparing(ReportRow::handledAt))
				.map(latest -> new AdminReportHandled(latest.result(), latest.handledAt(), latest.handledBy(),
						sanctions.stream().filter(s -> s.startsAt().equals(latest.handledAt())).findFirst()
								.map(this::toEnd).orElse(null)))
				.orElse(null);
		boolean anyPending = rows.stream().anyMatch(r -> r.status() == SharedRecipeReportStatus.PENDING);

		return new AdminReportDetail(
				new AdminReportSharedRecipe(post.id(), post.title(),
						post.status() == SharedRecipe.Status.VISIBLE && post.imageKey() != null
								? SharedRecipe.imageUrl(post.id(), post.imageKey(), post.editedAt()) : null,
						post.createdAt(), saveCount, new AdminReportRecipe(
								recipe.ingredients().stream().map(i -> new AdminReportIngredient(i.name(), i.amount(), i.unit()))
										.toList(),
								recipe.steps(), recipe.servings(), recipe.cookMinutes())),
				anyPending ? SharedRecipeReportStatus.PENDING : SharedRecipeReportStatus.DONE,
				rows.stream().map(r -> new AdminReportEntry(r.reportedAt(), r.reason(), r.reporterId())).toList(),
				new AdminReportAuthor(authorId, sanctions.size(), current),
				next == null ? null : new AdminReportNextSanction(next.level(), next.type(), next.days()),
				handled);
	}

	private AdminReportItem toItem(ReportedPostRow row, List<AdminReportReasonCount> reasons) {
		String imageUrl = row.status() == SharedRecipe.Status.VISIBLE && row.imageKey() != null
				? SharedRecipe.imageUrl(row.sharedRecipeId(), row.imageKey(), row.editedAt())
				: null;
		boolean pending = row.pendingCount() > 0;
		if (pending) {
			return new AdminReportItem(row.sharedRecipeId(), row.title(), imageUrl, row.reportCount(), reasons,
					row.lastReportedAt(), row.authorViolationCount(), SharedRecipeReportStatus.PENDING, null, null,
					null, null);
		}
		AdminReportSanctionSummary sanction = row.sanctionLevel() == null ? null
				: new AdminReportSanctionSummary(row.sanctionLevel(), row.sanctionType(),
						UserSanctionPolicy.step(row.sanctionLevel()).days());
		return new AdminReportItem(row.sharedRecipeId(), row.title(), imageUrl, row.reportCount(), reasons,
				row.lastReportedAt(), row.authorViolationCount(), SharedRecipeReportStatus.DONE, row.latestResult(),
				sanction, row.latestHandledAt(), row.latestHandledBy());
	}

	private AdminReportSanctionEnd toEnd(SanctionRow row) {
		return new AdminReportSanctionEnd(row.level(), row.type(), row.endsAt());
	}

	private static SharedRecipeReportStatus parseStatus(String status) {
		if (status == null || status.isBlank()) {
			return SharedRecipeReportStatus.PENDING;
		}
		try {
			return SharedRecipeReportStatus.valueOf(status);
		} catch (IllegalArgumentException invalid) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}
}
