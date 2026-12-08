package com.remake.ingredient.domain;

import java.time.LocalDate;

/** 임박 재료(알림용). 알림은 냉장고 목록 한 줄(묶음, #614)마다 만들고, ingredientId는 묶음 대표(가장 먼저 등록된 원본) id다. */
public record ExpiringIngredient(Long userId, Long ingredientId, String name, LocalDate expirationDate) {
}
