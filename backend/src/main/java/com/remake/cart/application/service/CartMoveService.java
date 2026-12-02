package com.remake.cart.application.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.cart.application.port.in.MoveCartItemsToFridgeUseCase;
import com.remake.cart.application.port.out.LoadCartItemPort;
import com.remake.cart.application.port.out.SaveCartItemPort;
import com.remake.cart.domain.CartFridgeQuantity;
import com.remake.cart.domain.CartItem;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.application.port.in.RegisterCartIngredientsUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CartMoveService implements MoveCartItemsToFridgeUseCase {
	private final LoadCartItemPort cart;
	private final SaveCartItemPort changes;
	private final GetIngredientCategoriesUseCase categories;
	private final RegisterCartIngredientsUseCase ingredients;
	private final EventTracker events;

	@Override
	@Transactional
	public int move(Long userId, List<Long> ids) {
		List<Long> sorted = CartSelection.validate(userId, ids);
		List<CartItem> items = cart.loadOwnedForUpdate(userId, sorted);
		if (items.size() != sorted.size()) {
			throw new BusinessException(ErrorCode.CART_ITEM_NOT_FOUND);
		}
		boolean wasSelectAll = items.size() == cart.countOwned(userId);
		List<RegisterIngredientCommand> commands = merge(items.stream().map(item -> toCommand(userId, item)).toList());
		int added = ingredients.registerCartIngredients(commands).size();
		items.forEach(item -> changes.delete(item.id()));
		// moved_count는 옮긴 장바구니 항목 수다. M12 분모(cart_item_added.item_count)가 항목 수라서 합친 냉장고 줄 수를 쓰지 않는다
		events.track(EventName.CART_MOVED_TO_FRIDGE, Screen.CART_LIST,
				Map.of("moved_count", items.size(), "was_select_all", wasSelectAll), EventTrackCommand.ofUser(userId));
		return added;
	}

	/**
	 * 장바구니는 레시피마다 따로 담기므로(#57) 같은 재료가 여러 줄일 수 있다. 냉장고에는 이름·카테고리·환산한 단위가 같으면
	 * 수량을 더해 한 줄로 넣는다(예: 간장 1큰술 10줄 → 간장 150ml 1줄). 순서는 처음 나온 항목(id 오름차순) 기준이다.
	 */
	private List<RegisterIngredientCommand> merge(List<RegisterIngredientCommand> commands) {
		Map<MergeKey, RegisterIngredientCommand> merged = new LinkedHashMap<>();
		for (RegisterIngredientCommand command : commands) {
			merged.merge(new MergeKey(command.name(), command.categoryCode(), command.unit()), command,
					(first, next) -> withAmount(first, first.amount().add(next.amount())));
		}
		return List.copyOf(merged.values());
	}

	private RegisterIngredientCommand withAmount(RegisterIngredientCommand command, BigDecimal amount) {
		try {
			CartItem.validateAmount(amount);
		} catch (IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
		}
		return new RegisterIngredientCommand(command.userId(), command.name(), command.categoryCode(),
				command.storage(), command.expirationDate(), command.expirationBaseDate(), amount, command.unit(),
				command.price(), command.receiptItemId());
	}

	private record MergeKey(String name, IngredientCategoryCode categoryCode, IngredientUnit unit) {
	}

	private RegisterIngredientCommand toCommand(Long userId, CartItem item) {
		CartFridgeQuantity quantity;
		try {
			quantity = CartFridgeQuantity.from(item.amount(), item.unit());
		} catch (IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
		}
		var category = categories.getIngredientCategory(item.categoryId());
		return new RegisterIngredientCommand(userId, item.name(), category.code(), category.defaultStorage(),
				null, null, quantity.amount(), quantity.unit(), null, null);
	}
}
