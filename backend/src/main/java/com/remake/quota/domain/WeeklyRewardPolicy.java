package com.remake.quota.domain;

/** 주간 레시피 보상: 지난주 저장 수 상위 1~3위 레시피 작성자에게 순위별 레시피 생성 횟수를 준다. */
public final class WeeklyRewardPolicy {
	/** 보상을 주는 순위 수(1~3위). */
	public static final int REWARD_RANKS = 3;

	private WeeklyRewardPolicy() { }

	/** 순위별 보상 횟수. DB의 ck_quota_grants_reward와 같은 값이다. */
	public static int amountOf(int rank) {
		return switch (rank) {
			case 1 -> 10;
			case 2 -> 6;
			case 3 -> 3;
			default -> throw new IllegalArgumentException("보상 순위는 1~3위입니다.");
		};
	}
}
