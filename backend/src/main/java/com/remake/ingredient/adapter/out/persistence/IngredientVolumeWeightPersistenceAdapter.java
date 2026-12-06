package com.remake.ingredient.adapter.out.persistence;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.remake.ingredient.application.port.out.LoadIngredientVolumeWeightPort;

import lombok.RequiredArgsConstructor;

/**
 * 재료별 g/ml 읽기 Port 구현. 엔티티는 이 패키지 밖으로 나가지 않는다.
 * 환산표는 마이그레이션으로만 바뀌는 기준 데이터라 처음 쓸 때 전체를 한 번 읽어 서버 메모리에 두고, 이후 조회는 DB를 읽지 않는다
 * (사전 캐시 {@link IngredientCatalogCache}와 같은 방식, 만료 시간 없음). 배포로 서버가 다시 뜨면 처음 쓸 때 새로 읽는다.
 */
@Component
@RequiredArgsConstructor
class IngredientVolumeWeightPersistenceAdapter implements LoadIngredientVolumeWeightPort {

	private final IngredientVolumeWeightJpaRepository repository;

	private volatile Map<Long, BigDecimal> gramsPerMlByCatalogId;

	@Override
	public Map<Long, BigDecimal> loadGramsPerMl(Collection<Long> catalogIds) {
		Map<Long, BigDecimal> all = all();
		Map<Long, BigDecimal> result = new HashMap<>();
		for (Long id : catalogIds) {
			BigDecimal gramsPerMl = id == null ? null : all.get(id);
			if (gramsPerMl != null) {
				result.put(id, gramsPerMl);
			}
		}
		return Map.copyOf(result);
	}

	/** 동시에 처음 불려도 한 번만 읽는다. */
	private Map<Long, BigDecimal> all() {
		Map<Long, BigDecimal> current = gramsPerMlByCatalogId;
		if (current != null) {
			return current;
		}
		synchronized (this) {
			if (gramsPerMlByCatalogId == null) {
				gramsPerMlByCatalogId = repository.findAll().stream()
						.collect(Collectors.toUnmodifiableMap(IngredientVolumeWeightJpaEntity::getCatalogId,
								IngredientVolumeWeightJpaEntity::getGramsPerMl));
			}
			return gramsPerMlByCatalogId;
		}
	}
}
