package com.remake.user.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface GetAdminUserUseCase {

	/** 없는 회원 번호는 USER_NOT_FOUND다. 탈퇴 회원도 보여 주며 deletedAt으로 구분한다. */
	AdminUserDetail getUser(Long userId);

	record AdminUserDetail(Long userId, String provider, LocalDate joinedAt, LocalDateTime deletedAt,
			AdminUserQuota quota, AdminUserCurrentSanction currentSanction, List<AdminUserSanction> sanctions) { }

	/**
	 * todayRemaining은 오늘 기본 생성 횟수의 남은 수, rewardRemaining은 만료 전 보상 잔여다.
	 * blocked는 지금 유효한 계정 정지(ACCOUNT_BAN) 제재가 있다는 뜻이며, 이때·탈퇴(deletedAt) 회원은
	 * 횟수를 조정할 수 없다(API 70은 QUOTA_ADJUST_NOT_ALLOWED).
	 */
	record AdminUserQuota(int todayRemaining, int rewardRemaining, boolean blocked) { }

	record AdminUserCurrentSanction(int level, String type, LocalDateTime endsAt) { }

	record AdminUserSanction(int level, String type, LocalDateTime startsAt, LocalDateTime endsAt,
			String sharedRecipeTitle) { }
}
