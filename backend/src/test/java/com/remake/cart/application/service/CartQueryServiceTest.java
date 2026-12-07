package com.remake.cart.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.remake.cart.application.port.in.GetCartItemsUseCase.Item;
import com.remake.cart.application.port.out.LoadCartItemPort;
import com.remake.cart.domain.CartItem;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.recipe.application.port.in.GetCartRecipeTitlesUseCase;
import com.remake.recipe.domain.RecipeUnit;

@ExtendWith(MockitoExtension.class)
class CartQueryServiceTest {
	@Mock private LoadCartItemPort cart;
	@Mock private GetIngredientCategoriesUseCase categories;
	@Mock private GetCartRecipeTitlesUseCase recipes;
	@Mock private GetIngredientCatalogUseCase catalog;
	@InjectMocks private CartQueryService service;

	@Test
	void 중복이름은_일괄조회하고_개별사진이_없으면_카테고리사진을_쓴다() {
		when(cart.loadOwned(1L)).thenReturn(List.of(
				item(1L, "양파"), item(2L, "양파"), item(3L, "없는 재료"),
				item(4L, "당근"), item(5L, "감자")));
		when(categories.getIngredientCategories()).thenReturn(List.of(new IngredientCategory(
				10L, IngredientCategoryCode.VEGETABLE, "채소", "/images/categories/vegetable.webp",
				StorageLocation.FRIDGE, 7)));
		when(catalog.getCatalogItemsByNames(List.of("양파", "없는 재료", "당근", "감자")))
				.thenReturn(List.of(catalogItem(1L, "양파", "/images/ingredients/onion.webp"),
						catalogItem(2L, "당근", null), catalogItem(3L, "감자", " ")));

		assertThat(service.getItems(1L)).extracting(Item::imageUrl).containsExactly(
				"/images/ingredients/onion.webp", "/images/ingredients/onion.webp",
				"/images/categories/vegetable.webp", "/images/categories/vegetable.webp",
				"/images/categories/vegetable.webp");
		verify(catalog).getCatalogItemsByNames(List.of("양파", "없는 재료", "당근", "감자"));
	}

	@Test
	void 빈장바구니는_사전을_조회하지_않는다() {
		when(cart.loadOwned(1L)).thenReturn(List.of());
		assertThat(service.getItems(1L)).isEmpty();
		verifyNoInteractions(catalog, categories, recipes);
	}

	private CartItem item(Long id, String name) {
		return new CartItem(id, 1L, null, null, 10L, name, BigDecimal.ONE, RecipeUnit.EA);
	}

	private IngredientCatalogItem catalogItem(Long id, String name, String imageUrl) {
		return new IngredientCatalogItem(id, 10L, name, IngredientUnit.EA, 7, false, imageUrl);
	}
}
