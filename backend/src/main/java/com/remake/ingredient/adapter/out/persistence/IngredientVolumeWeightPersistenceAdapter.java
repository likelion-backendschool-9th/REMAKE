package com.remake.ingredient.adapter.out.persistence;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.out.LoadIngredientVolumeWeightPort;

import lombok.RequiredArgsConstructor;

/** 재료별 g/ml 읽기 Port 구현. 엔티티는 이 패키지 밖으로 나가지 않는다. */
@Component
@RequiredArgsConstructor
class IngredientVolumeWeightPersistenceAdapter implements LoadIngredientVolumeWeightPort {

	private final IngredientVolumeWeightJpaRepository repository;

	@Override
	public Map<Long, BigDecimal> loadGramsPerMl(Collection<Long> catalogIds) {
		if (catalogIds.isEmpty()) {
			return Map.of();
		}
		return repository.findAllById(catalogIds).stream()
				.collect(Collectors.toUnmodifiableMap(IngredientVolumeWeightJpaEntity::getCatalogId,
						IngredientVolumeWeightJpaEntity::getGramsPerMl));
	}
}
