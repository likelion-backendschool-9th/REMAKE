package com.remake.recipe.domain;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 저장하지 않은 레시피 3일 보관 기준(#681·#682·#683).
 * 빠른·커스텀 생성 레시피만 만든 시각 + 72시간 동안 저장 목록에 남는다(식단표 MEAL_PLAN은 제외, #682 확정).
 */
public final class UnsavedRecipeRetention {

	public static final int RETENTION_DAYS = 3;
	public static final List<RecipeSource> ELIGIBLE_SOURCES = List.of(RecipeSource.QUICK, RecipeSource.CUSTOM);

	private UnsavedRecipeRetention() {
	}

	/** 현재 시각(KST) 기준 목록에 남는 가장 이른 생성 시각(created_at >= cutoff). */
	public static LocalDateTime cutoff(LocalDateTime now) {
		return now.minusDays(RETENTION_DAYS);
	}

	/** 목록에서 빠지는 시각(created_at + 72시간). */
	public static LocalDateTime expiresAt(LocalDateTime createdAt) {
		return createdAt.plusDays(RETENTION_DAYS);
	}
}
