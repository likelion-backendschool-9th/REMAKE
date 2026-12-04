package com.remake.cart.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.cart.application.port.in.RemoveRecipeCartItemsUseCase;
import com.remake.cart.application.port.out.LoadCartItemPort;
import com.remake.cart.application.port.out.SaveCartItemPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RemoveRecipeCartItemsService implements RemoveRecipeCartItemsUseCase {
	private final LoadCartItemPort cart;
	private final SaveCartItemPort changes;

	@Override
	@Transactional
	public int remove(Long userId, Long recipeId) {
		CartSelection.validate(userId, java.util.Collections.singletonList(recipeId));
		// 영수증 차감/선택 이동과 같은 ID 순서로 잠근다. 슬롯 연결과 수정 이력은 보존 예외가 아니다.
		var items = cart.loadOwnedByRecipeForUpdate(userId, recipeId);
		items.forEach(item -> changes.delete(item.id()));
		return items.size();
	}
}
