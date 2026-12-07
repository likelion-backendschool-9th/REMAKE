package com.remake.ingredient.application.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.domain.IngredientCatalogItem;

import lombok.RequiredArgsConstructor;

/** 재료 사전 조회. 서버 안에서만 쓴다(공개 API 없음). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IngredientCatalogService implements GetIngredientCatalogUseCase {

	private final LoadIngredientCatalogPort loadIngredientCatalogPort;

	@Override
	public List<String> getCatalogNames() {
		return loadIngredientCatalogPort.loadNames();
	}

	@Override
	public List<IngredientCatalogItem> getCatalogItemsByIds(Collection<Long> ids) {
		if (ids == null || ids.isEmpty()) {
			return List.of();
		}
		return loadIngredientCatalogPort.loadByIds(ids);
	}

	@Override
	public List<IngredientCatalogItem> getCatalogItemsByNames(Collection<String> names) {
		if (names == null || names.isEmpty()) {
			return List.of();
		}
		return loadIngredientCatalogPort.loadByNames(names);
	}

	@Override
	public Map<String, String> getImageUrlsByNames(Collection<String> names) {
		if (names == null || names.isEmpty()) {
			return Map.of();
		}
		List<String> stripped = names.stream()
				.filter(name -> name != null && !name.isBlank())
				.map(String::strip)
				.distinct()
				.toList();
		if (stripped.isEmpty()) {
			return Map.of();
		}
		return loadIngredientCatalogPort.loadByNames(stripped).stream()
				.filter(item -> item.imageUrl() != null && !item.imageUrl().isBlank())
				.collect(Collectors.toMap(IngredientCatalogItem::name, IngredientCatalogItem::imageUrl,
						(first, second) -> first));
	}

	@Override
	public Optional<IngredientCatalogItem> findCatalogItemByName(String name) {
		if (name == null || name.isBlank()) {
			return Optional.empty();
		}
		return loadIngredientCatalogPort.loadByName(name.strip());
	}
}
