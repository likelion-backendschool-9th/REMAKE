package com.remake.recipe.application.port.out;

import java.time.LocalDate;
import java.util.List;

import com.remake.recipe.domain.UnsavedRecipeExpiryCount;

/** 저장하지 않은 레시피 만료 집계 조회(#683). */
public interface LoadUnsavedRecipeExpiryPort {

	List<UnsavedRecipeExpiryCount> findCountsExpiringOn(LocalDate expiryDateKst);
}
