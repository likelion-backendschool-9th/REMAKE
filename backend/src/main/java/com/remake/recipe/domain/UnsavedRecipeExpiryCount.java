package com.remake.recipe.domain;

/** 저장하지 않은 레시피가 특정 KST 날짜에 목록에서 빠지는 회원별 건수(#683). */
public record UnsavedRecipeExpiryCount(Long userId, long count) {
}
