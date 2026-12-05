package com.remake.ingredient.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.domain.IngredientCatalogItem;

import lombok.RequiredArgsConstructor;

/**
 * 재료 사전 읽기 Port 구현. 엔티티는 이 패키지 밖으로 나가지 않는다.
 * 사전 전체를 처음 쓸 때 한 번 읽어 {@link IngredientCatalogCache}에 두고, 이후 조회는 DB를 읽지 않는다(#620).
 */
@Component
@RequiredArgsConstructor
class IngredientCatalogPersistenceAdapter implements LoadIngredientCatalogPort {

	private final IngredientCatalogJpaRepository repository;
	private final IngredientCatalogCache cache;

	@Override
	public List<String> loadNames() {
		return catalog().names();
	}

	@Override
	public List<IngredientCatalogItem> loadByIds(Collection<Long> ids) {
		return catalog().byIds(ids);
	}

	@Override
	public List<IngredientCatalogItem> loadByCategoryId(Long categoryId) {
		return catalog().byCategoryId(categoryId);
	}

	@Override
	public Optional<IngredientCatalogItem> loadByName(String name) {
		return catalog().byName(name);
	}

	@Override
	public List<IngredientCatalogItem> loadByNames(Collection<String> names) {
		return catalog().byNames(names);
	}

	private IngredientCatalogCache.Snapshot catalog() {
		return cache.get(() -> repository.findAllOrderByName().stream()
				.map(IngredientCatalogJpaEntity::toDomain)
				.toList());
	}
}
