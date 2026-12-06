package com.remake.ingredient.application.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.application.port.out.LoadIngredientVolumeWeightPort;
import com.remake.ingredient.domain.IngredientCatalogItem;

import lombok.RequiredArgsConstructor;

/** 사전 재료 이름 → g/ml 조회(#610). 이름은 사전 캐시로 id를 찾고, g/ml은 서버 메모리에 둔 환산표에서 찾는다(DB를 다시 읽지 않음). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IngredientVolumeWeightService implements GetIngredientVolumeWeightUseCase {

	private final LoadIngredientCatalogPort loadIngredientCatalogPort;
	private final LoadIngredientVolumeWeightPort loadIngredientVolumeWeightPort;

	@Override
	public Optional<BigDecimal> findGramsPerMl(String name) {
		if (name == null) {
			return Optional.empty();
		}
		return Optional.ofNullable(findGramsPerMl(List.of(name)).get(name));
	}

	@Override
	public Map<String, BigDecimal> findGramsPerMl(Collection<String> names) {
		Map<String, Long> catalogIdByName = new HashMap<>();
		for (String name : names) {
			if (name == null || name.isBlank()) {
				continue;
			}
			loadIngredientCatalogPort.loadByName(name.strip())
					.map(IngredientCatalogItem::id)
					.ifPresent(id -> catalogIdByName.put(name, id));
		}
		Map<Long, BigDecimal> gramsPerMlById = loadIngredientVolumeWeightPort.loadGramsPerMl(
				Set.copyOf(catalogIdByName.values()));
		Map<String, BigDecimal> result = new HashMap<>();
		catalogIdByName.forEach((name, id) -> {
			BigDecimal gramsPerMl = gramsPerMlById.get(id);
			if (gramsPerMl != null) {
				result.put(name, gramsPerMl);
			}
		});
		return Map.copyOf(result);
	}
}
