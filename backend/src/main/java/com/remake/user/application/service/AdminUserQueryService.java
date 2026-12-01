package com.remake.user.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.quota.application.port.in.GetUsageQuotasUseCase;
import com.remake.quota.domain.RecipeQuota;
import com.remake.user.application.port.in.GetAdminUserUseCase;
import com.remake.user.application.port.in.GetAdminUsersUseCase;
import com.remake.user.application.port.out.LoadAdminUserPort;
import com.remake.user.application.port.out.LoadAdminUserPort.AdminUserBase;
import com.remake.user.application.port.out.LoadAdminUserPort.AdminUserRow;
import com.remake.user.application.port.out.LoadAdminUserPort.AdminUserSanctionRow;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class AdminUserQueryService implements GetAdminUsersUseCase, GetAdminUserUseCase {
	private static final String ACCOUNT_BAN = "ACCOUNT_BAN";
	private static final int MAX_SIZE = 100;
	private final LoadAdminUserPort users;
	private final GetUsageQuotasUseCase quotas;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public AdminUserPage getUsers(String filter, Long userId, int page, int size) {
		boolean sanctionedOnly = parseFilter(filter);
		if (page < 0 || size < 1 || size > MAX_SIZE || (userId != null && userId <= 0)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		LocalDateTime now = LocalDateTime.now(clock);
		long total = users.countUsers(sanctionedOnly, userId, now);
		List<AdminUserSummary> content = users.findUsers(sanctionedOnly, userId, now, size, (long) page * size)
				.stream().map(this::toSummary).toList();
		return new AdminUserPage(content, page, size, total, (long) (page + 1) * size < total);
	}

	@Override
	@Transactional(readOnly = true)
	public AdminUserDetail getUser(Long userId) {
		if (userId == null || userId <= 0) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		AdminUserBase base = users.findUser(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		LocalDateTime now = LocalDateTime.now(clock);
		List<AdminUserSanctionRow> sanctions = users.findSanctions(userId);
		AdminUserSanctionRow current = active(sanctions, now).max(Comparator.comparingInt(AdminUserSanctionRow::level))
				.orElse(null);
		boolean blocked = active(sanctions, now).anyMatch(s -> ACCOUNT_BAN.equals(s.type()));
		RecipeQuota quota = quotas.getRecipeQuota(userId);
		return new AdminUserDetail(base.userId(), base.provider(), base.createdAt().toLocalDate(), base.deletedAt(),
				new AdminUserQuota(Math.max(quota.limit() - quota.baseUsed(), 0), quota.bonusRemaining(), blocked),
				current == null ? null
						: new AdminUserCurrentSanction(current.level(), current.type(), current.endsAt()),
				sanctions.stream().map(s -> new AdminUserSanction(s.level(), s.type(), s.startsAt(), s.endsAt(),
						s.sharedRecipeTitle())).toList());
	}

	private AdminUserSummary toSummary(AdminUserRow row) {
		return new AdminUserSummary(row.userId(), row.provider(), row.createdAt().toLocalDate(), row.plan(),
				row.violationCount(), row.sanctionLevel() == null ? null
						: new AdminUserSanctionSummary(row.sanctionType(), row.sanctionEndsAt()),
				row.deletedAt());
	}

	/** 종료 시각이 없거나 아직 지나지 않은 제재다. 4차 영구 제재는 종료 시각이 없다. */
	private static Stream<AdminUserSanctionRow> active(List<AdminUserSanctionRow> sanctions, LocalDateTime now) {
		return sanctions.stream().filter(s -> s.endsAt() == null || s.endsAt().isAfter(now));
	}

	private static boolean parseFilter(String filter) {
		if (filter == null || filter.isBlank() || "ALL".equals(filter)) {
			return false;
		}
		if ("SANCTIONED".equals(filter)) {
			return true;
		}
		throw new BusinessException(ErrorCode.INVALID_INPUT);
	}
}
