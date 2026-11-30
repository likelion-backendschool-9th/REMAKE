package com.remake.user.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface LoadAdminUserPort {

	/** now 기준으로 유효한 제재가 있는 회원만 고를 수 있다. userId가 null이면 번호 조건을 빼고 센다. */
	List<AdminUserRow> findUsers(boolean sanctionedOnly, Long userId, LocalDateTime now, int limit, long offset);

	long countUsers(boolean sanctionedOnly, Long userId, LocalDateTime now);

	Optional<AdminUserBase> findUser(Long userId);

	/** 제재 이력(단계 순). 공유 글 제목은 글이 지워졌으면 null이다. */
	List<AdminUserSanctionRow> findSanctions(Long userId);

	record AdminUserRow(Long userId, String provider, String plan, LocalDateTime createdAt, LocalDateTime deletedAt,
			long violationCount, Integer sanctionLevel, String sanctionType, LocalDateTime sanctionEndsAt) { }

	record AdminUserBase(Long userId, String provider, LocalDateTime createdAt, LocalDateTime deletedAt) { }

	record AdminUserSanctionRow(int level, String type, LocalDateTime startsAt, LocalDateTime endsAt,
			String sharedRecipeTitle) { }
}
