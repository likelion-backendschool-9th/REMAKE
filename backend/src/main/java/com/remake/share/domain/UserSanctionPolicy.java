package com.remake.share.domain;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 확정 위반에 따른 제재 단계. 1차·2차는 공유 정지, 3차는 계정 정지 30일, 4차는 영구 정지다.
 * 새 제재는 처리 시각부터 시작하며 이전 제재 뒤에 이어 붙지 않는다(domain-rules, ERD user_sanctions).
 */
public final class UserSanctionPolicy {

	public static final int MAX_LEVEL = 4;

	private UserSanctionPolicy() { }

	public enum Type { SHARE_BAN, ACCOUNT_BAN }

	/** 한 단계. days가 null이면 영구 정지다. */
	public record Step(int level, Type type, Integer days) {

		public LocalDateTime endsAt(LocalDateTime startsAt) {
			return days == null ? null : startsAt.plusDays(days);
		}
	}

	/** 지금까지 확정된 위반 수 기준의 다음 단계. 4차 이후에는 비어 있다(위반은 글 처리만 하고 제재 행을 늘리지 않는다). */
	public static Optional<Step> next(long confirmedViolations) {
		if (confirmedViolations < 0) {
			throw new IllegalArgumentException("위반 횟수는 0 이상이어야 합니다.");
		}
		if (confirmedViolations >= MAX_LEVEL) {
			return Optional.empty();
		}
		return Optional.of(step((int) confirmedViolations + 1));
	}

	public static Step step(int level) {
		return switch (level) {
			case 1 -> new Step(1, Type.SHARE_BAN, 7);
			case 2 -> new Step(2, Type.SHARE_BAN, 30);
			case 3 -> new Step(3, Type.ACCOUNT_BAN, 30);
			case 4 -> new Step(4, Type.ACCOUNT_BAN, null);
			default -> throw new IllegalArgumentException("제재 단계는 1~4입니다.");
		};
	}
}

