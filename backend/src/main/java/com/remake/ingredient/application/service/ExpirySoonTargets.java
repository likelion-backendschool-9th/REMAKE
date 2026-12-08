package com.remake.ingredient.application.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.out.LoadIngredientPort;
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientGroupKey;

import lombok.RequiredArgsConstructor;

/**
 * 등록·수정 직후 임박 알림 대상(#621)을 냉장고 목록 한 줄(묶음, #614) 단위로 바꾼다.
 * 원본마다 그 묶음의 대표(가장 먼저 등록된 원본) id로 바꾸고 같은 묶음은 한 건만 남긴다. 알림 쪽은 재료 id와 날짜로 오늘 알림이
 * 있는지 보므로, 같은 묶음에 원본이 더 들어오거나 묶음 전체를 고쳐도 알림이 원본 수만큼 생기지 않는다.
 * 호출한 트랜잭션 안에서 읽어 방금 저장·수정한 원본도 묶음에 들어간다.
 */
@Component
@RequiredArgsConstructor
class ExpirySoonTargets {

	private final LoadIngredientPort loadIngredientPort;

	List<ExpiringIngredient> of(List<Ingredient> ingredients) {
		Map<Long, ExpiringIngredient> byRepresentative = new LinkedHashMap<>();
		for (Ingredient ingredient : ingredients) {
			List<Ingredient> group = loadIngredientPort.loadGroup(IngredientGroupKey.of(ingredient));
			Long representativeId = group.isEmpty() ? ingredient.id() : group.getFirst().id();
			byRepresentative.putIfAbsent(representativeId, new ExpiringIngredient(ingredient.userId(),
					representativeId, ingredient.name(), ingredient.expirationDate()));
		}
		return List.copyOf(byRepresentative.values());
	}
}
