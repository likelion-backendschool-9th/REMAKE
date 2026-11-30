package com.remake.user.application.port.in;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface GetAdminUsersUseCase {

	/**
	 * filter는 ALL 또는 SANCTIONED(지금 유효한 제재가 있는 회원). 생략하면 ALL이다.
	 * userId는 회원 번호 정확히 일치 검색이다. 없는 번호는 오류가 아니라 빈 목록이다.
	 */
	AdminUserPage getUsers(String filter, Long userId, int page, int size);

	record AdminUserPage(List<AdminUserSummary> content, int page, int size, long totalElements,
			boolean hasNext) { }

	/** 이메일·소셜 ID는 담지 않는다. 회원 번호와 가입일·로그인 방식만 보여 준다. */
	record AdminUserSummary(Long userId, String provider, LocalDate joinedAt, String plan, long violationCount,
			AdminUserSanctionSummary sanction, LocalDateTime deletedAt) { }

	record AdminUserSanctionSummary(String type, LocalDateTime endsAt) { }
}
