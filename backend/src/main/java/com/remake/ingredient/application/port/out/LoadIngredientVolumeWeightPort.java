package com.remake.ingredient.application.port.out;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;

/** 재료별 g/ml 읽기(#610). 기준 데이터라 읽기만 한다. ingredient 기능의 Service만 쓴다. */
public interface LoadIngredientVolumeWeightPort {

	/** 사전 id → g/ml. 값이 없는 id는 결과에 없다. */
	Map<Long, BigDecimal> loadGramsPerMl(Collection<Long> catalogIds);
}
