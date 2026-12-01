package com.remake.share.application.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.quota.application.port.in.GetWeeklyRewardGrantsUseCase;
import com.remake.quota.application.port.in.GetWeeklyRewardGrantsUseCase.WeeklyRewardGrant;
import com.remake.share.application.port.in.GetAdminWeeklyRewardsUseCase;
import com.remake.share.application.port.out.LoadAdminWeeklyRewardPort;
import com.remake.share.application.port.out.LoadAdminWeeklyRewardPort.TopRow;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeRankingPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class AdminWeeklyRewardQueryService implements GetAdminWeeklyRewardsUseCase {
	private final LoadAdminWeeklyRewardPort weeks;
	private final GetWeeklyRewardGrantsUseCase rewards;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public AdminWeeklyRewards getWeeklyRewards(String week) {
		LocalDate target = parseWeek(week);
		List<LocalDate> settled = weeks.findSettledWeeks();
		Map<LocalDate, List<WeeklyRewardGrant>> grantsByWeek = rewards.getGrants(settled).stream()
				.collect(Collectors.groupingBy(WeeklyRewardGrant::weekStart));

		List<AdminRewardHistory> history = settled.stream()
				.map(weekStart -> toHistory(weekStart, grantsByWeek.getOrDefault(weekStart, List.of())))
				.toList();
		return new AdminWeeklyRewards(settled, toWeek(target, settled.contains(target),
				grantsByWeek.getOrDefault(target, List.of())), history);
	}

	private AdminRewardWeek toWeek(LocalDate weekStart, boolean settled, List<WeeklyRewardGrant> grants) {
		// 확정하지 않은 주(이번 주, 미래, 배치 전)는 순위가 없다.
		List<AdminRewardTop> top = settled
				? weeks.findTop(weekStart, SharedRecipeRankingPolicy.TOP_LIMIT).stream()
						.map(row -> toTop(row, grants)).toList()
				: List.of();
		LocalDateTime grantedAt = grants.stream().map(WeeklyRewardGrant::grantedAt)
				.min(Comparator.naturalOrder()).orElse(null);
		return new AdminRewardWeek(weekStart, weekStart.plusDays(6), grantedAt, top);
	}

	private AdminRewardTop toTop(TopRow row, List<WeeklyRewardGrant> grants) {
		boolean granted = grants.stream().anyMatch(grant -> grant.rank() == row.rank());
		return new AdminRewardTop(row.rank(), row.sharedRecipeId(), row.title(), row.saveCount(), row.authorId(),
				rewards.rewardAmount(row.rank()), granted);
	}

	private AdminRewardHistory toHistory(LocalDate weekStart, List<WeeklyRewardGrant> grants) {
		return new AdminRewardHistory(weekStart,
				grants.stream().sorted(Comparator.comparingInt(WeeklyRewardGrant::rank))
						.map(grant -> new AdminRewardWinner(grant.rank(), grant.userId())).toList(),
				grants.stream().mapToInt(WeeklyRewardGrant::amount).sum());
	}

	private LocalDate parseWeek(String week) {
		if (week == null || week.isBlank()) {
			return SharedRecipe.weekStart(clock).toLocalDate().minusWeeks(1);
		}
		try {
			LocalDate date = LocalDate.parse(week);
			if (date.getDayOfWeek() != DayOfWeek.MONDAY) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			return date;
		} catch (DateTimeParseException invalid) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
	}
}
