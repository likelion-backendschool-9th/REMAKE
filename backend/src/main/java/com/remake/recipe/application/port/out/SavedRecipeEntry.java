package com.remake.recipe.application.port.out;

import java.time.LocalDateTime;

/**
 * 저장 목록 조회(API 33) 한 행.
 *
 * @param saved     저장된 레시피면 true, 3일 유예 중인 미저장 레시피면 false
 * @param expiresAt 미저장 레시피가 목록에서 빠지는 시각(저장된 레시피는 null)
 */
public record SavedRecipeEntry(Long recipeId, boolean favorite, boolean saved, LocalDateTime expiresAt) {
}
