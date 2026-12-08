package com.remake.recipe.application.port.in;

import java.time.LocalDate;
import java.util.List;

import com.remake.recipe.domain.UnsavedRecipeExpiryCount;

/**
 * 저장하지 않은 레시피 중 {@code expiryDateKst}(KST 날짜)에 목록에서 빠지는 건을 회원별로 센다(#683).
 * 만료 시각은 #681과 같다: 만든 시각(KST 날짜) + 3일. 식단표 레시피(MEAL_PLAN)는 #682 확정으로 제외한다.
 */
public interface GetUnsavedRecipesExpiringOnUseCase {

	List<UnsavedRecipeExpiryCount> getCountsExpiringOn(LocalDate expiryDateKst);
}
