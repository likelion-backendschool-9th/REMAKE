package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.Optional;
import com.remake.share.domain.SharedRecipe;

public interface LoadSharedRecipePort {
	/** 공개·숨김 글만 주간 중복으로 센다. 삭제 이력은 재공유를 막지 않는다(#564). */
	boolean existsInWeek(Long recipeId, LocalDateTime start, LocalDateTime end);
	Optional<SharedRecipe> findById(Long id);
	Optional<SharedRecipe> findByIdForUpdate(Long id);
}
