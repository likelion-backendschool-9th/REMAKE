package com.remake.recipe.application.service;

import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.cart.application.port.in.RemoveRecipeCartItemsUseCase;
import com.remake.recipe.application.port.in.SaveSharedRecipeReferenceUseCase;
import com.remake.recipe.application.port.out.SavedRecipePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
class SharedRecipeReferenceService implements SaveSharedRecipeReferenceUseCase {
	private final SavedRecipePort saves;
	private final Clock clock;
	private final RemoveRecipeCartItemsUseCase removeRecipeCartItems;

	@Override
	public boolean saveReference(Long userId, Long recipeId, Long sharedRecipeId) {
		saves.lock(userId, recipeId);
		return saves.insertSharedIfAbsent(userId, recipeId, sharedRecipeId, LocalDateTime.now(clock));
	}

	@Override
	public int unsaveReference(Long userId, Long recipeId) {
		saves.lock(userId, recipeId);
		if (saves.find(userId, recipeId).isEmpty()) {
			return 0;
		}
		saves.delete(userId, recipeId);
		return removeRecipeCartItems.remove(userId, recipeId);
	}
}
