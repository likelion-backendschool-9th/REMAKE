package com.remake.cart.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.remake.cart.application.port.out.DeleteCartItemsForUserPort;
import com.remake.cart.application.port.out.InsertCartItemPort;
import com.remake.cart.application.port.out.LoadCartItemPort;
import com.remake.cart.application.port.out.MealPlanSlotCartItemPort;
import com.remake.cart.application.port.out.SaveCartItemPort;
import com.remake.cart.domain.CartItem;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.UnitConversion;
import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartItemPersistenceAdapter
		implements LoadCartItemPort, SaveCartItemPort, InsertCartItemPort, DeleteCartItemsForUserPort,
		MealPlanSlotCartItemPort {
	private final CartItemJpaRepository repository;
	private final EntityManager entityManager;
	private final JdbcTemplate jdbcTemplate;
	private final NamedParameterJdbcTemplate namedJdbcTemplate;

	@Override
	public Optional<CartItem> loadOwnedForUpdate(Long userId, Long cartItemId) {
		return loadOwnedForUpdate(userId).stream().filter(item -> item.id().equals(cartItemId)).findFirst();
	}

	@Override
	public List<CartItem> loadOwned(Long userId) {
		return repository.findByUserIdOrderById(userId).stream().map(CartItemJpaEntity::toDomain).toList();
	}

	@Override
	public List<CartItem> loadOwnedForUpdate(Long userId, List<Long> ids) {
		return loadOwnedForUpdate(userId).stream().filter(item -> ids.contains(item.id())).toList();
	}

	@Override
	public List<CartItem> loadOwnedForUpdate(Long userId) {
		repository.flush();
		var rows = repository.findAllOwnedForUpdate(userId);
		// 구 버전도 같은 DB를 쓰는 Blue/Green 배포를 위해 파괴적 일괄 마이그레이션 대신 잠근 행만 정규화한다.
		// 정규화 중 ID가 합쳐진 선택 요청은 기존 CART_ITEM_NOT_FOUND 계약으로 재조회한다.
		Map<CanonicalKey, List<CartItemJpaEntity>> groups = new LinkedHashMap<>();
		for (var row : rows) {
			CartItem item = row.toDomain();
			if (item.unit() == RecipeUnit.ML || UnitConversion.isMeasure(item.unit())) {
				var key = new CanonicalKey(item.recipeId(), item.recipeId() == null ? item.id() : null, item.name());
				groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
			}
		}
		for (var group : groups.values()) {
			if (group.stream().noneMatch(row -> UnitConversion.isMeasure(row.toDomain().unit()))) {
				continue;
			}
			BigDecimal total;
			try {
				total = group.stream().map(row -> row.toDomain().normalized().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
				CartItem.validateAmount(total);
			} catch (IllegalArgumentException e) {
				throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
			}
			var keeper = group.getFirst();
			var updated = group.stream().anyMatch(row -> !row.getUpdatedAt().equals(row.getCreatedAt()))
					? group.stream().map(CartItemJpaEntity::getUpdatedAt).max(LocalDateTime::compareTo).orElseThrow()
					: keeper.getCreatedAt();
			for (var duplicate : group.subList(1, group.size())) {
				jdbcTemplate.update("DELETE FROM cart_items WHERE id=?", duplicate.toDomain().id());
				entityManager.detach(duplicate);
			}
			boolean approximate = group.stream().anyMatch(row -> row.toDomain().approximate());
			jdbcTemplate.update("UPDATE cart_items SET amount=?, unit='ML', approximate=?, updated_at=? WHERE id=?",
					total, approximate, updated, keeper.toDomain().id());
			entityManager.refresh(keeper);
		}
		return rows.stream().filter(entityManager::contains).map(CartItemJpaEntity::toDomain).toList();
	}

	@Override
	public List<CartItem> loadOwnedByRecipeForUpdate(Long userId, Long recipeId) {
		return repository.findRecipeOwnedForUpdate(userId, recipeId).stream().map(CartItemJpaEntity::toDomain).toList();
	}

	private record CanonicalKey(Long recipeId, Long unlinkedId, String name) { }

	@Override
	public long countOwned(Long userId) {
		return repository.countByUserId(userId);
	}

	@Override
	public boolean insertIfAbsent(CartItem item, LocalDateTime now) {
		return jdbcTemplate.update("""
				INSERT INTO cart_items (user_id, recipe_id, meal_plan_slot_id, category_id, name, amount, unit, approximate, created_at, updated_at)
				SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
				WHERE NOT EXISTS (
				  SELECT 1 FROM cart_items WHERE user_id = ? AND recipe_id = ? AND name = ?
				    AND CASE WHEN unit IN ('TBSP', 'TSP', 'CUP') THEN 'ML' ELSE unit END = ?
				)
				ON CONFLICT (user_id, recipe_id, name, unit) WHERE recipe_id IS NOT NULL DO NOTHING
				""", item.userId(), item.recipeId(), item.mealPlanSlotId(), item.categoryId(), item.name(),
				item.amount(), item.unit().name(), item.approximate(), now, now, item.userId(), item.recipeId(), item.name(),
				item.unit().name()) > 0;
	}

	@Override
	public List<SlotCartRow> lockBySlots(Long userId, Collection<Long> mealPlanSlotIds) {
		if (mealPlanSlotIds.isEmpty()) {
			return List.of();
		}
		return namedJdbcTemplate.query("""
				SELECT id, recipe_id, meal_plan_slot_id, created_at = updated_at AS untouched
				FROM cart_items
				WHERE user_id = :userId AND meal_plan_slot_id IN (:slotIds)
				ORDER BY id
				FOR UPDATE
				""", Map.of("userId", userId, "slotIds", mealPlanSlotIds),
				(row, number) -> new SlotCartRow(row.getLong("id"), row.getObject("recipe_id", Long.class),
						row.getLong("meal_plan_slot_id"), row.getBoolean("untouched")));
	}

	@Override
	public void deleteAllById(Collection<Long> cartItemIds) {
		namedJdbcTemplate.update("DELETE FROM cart_items WHERE id IN (:ids)", Map.of("ids", cartItemIds));
	}

	@Override
	public void unlinkSlot(Collection<Long> cartItemIds) {
		// updated_at은 그대로 둔다: 칸 연결 해제는 사용자의 수량 수정이 아니다
		namedJdbcTemplate.update("UPDATE cart_items SET meal_plan_slot_id = NULL WHERE id IN (:ids)",
				Map.of("ids", cartItemIds));
	}

	@Override
	public void save(CartItem item) {
		repository.findById(item.id()).orElseThrow().changeQuantity(item.amount(), item.unit(), item.approximate());
	}

	@Override
	public void delete(Long cartItemId) {
		repository.deleteById(cartItemId);
	}

	@Override
	public void deleteAllByUserId(Long userId) {
		repository.deleteByUserId(userId);
	}
}
