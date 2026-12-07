package com.remake.cart.application.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.cart.application.port.in.GetCartItemsUseCase;
import com.remake.cart.application.port.out.LoadCartItemPort;
import com.remake.cart.domain.CartItem;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.recipe.application.port.in.GetCartRecipeTitlesUseCase;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CartQueryService implements GetCartItemsUseCase {
	private final LoadCartItemPort cart;
	private final GetIngredientCategoriesUseCase categories;
	private final GetCartRecipeTitlesUseCase recipes;
	private final GetIngredientCatalogUseCase catalog;

	@Override
	@Transactional(readOnly = true)
	public List<Item> getItems(Long userId) {
		List<CartItem> items;
		try {
			items = CartItem.normalizeAll(cart.loadOwned(userId));
		} catch (IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
		}
		if (items.isEmpty()) {
			return List.of();
		}
		Map<Long, IngredientCategory> byId = categories.getIngredientCategories().stream()
				.collect(Collectors.toMap(IngredientCategory::id, Function.identity()));
		var titles = recipes.getTitles(items.stream().map(i -> i.recipeId())
				.filter(Objects::nonNull).distinct().toList());
		Map<String, String> images = catalog.getCatalogItemsByNames(items.stream()
				.map(CartItem::name).distinct().toList()).stream()
				.filter(item -> item.imageUrl() != null && !item.imageUrl().isBlank())
				.collect(Collectors.toMap(IngredientCatalogItem::name, IngredientCatalogItem::imageUrl));
		return items.stream().map(i -> {
			IngredientCategory category = byId.get(i.categoryId());
			return new Item(i.id(), i.recipeId(), i.recipeId() == null ? null : titles.get(i.recipeId()), i.name(), category.code(),
					images.getOrDefault(i.name(), category.imageUrl()), i.amount(), i.unit(), i.approximate());
		}).toList();
	}
}
