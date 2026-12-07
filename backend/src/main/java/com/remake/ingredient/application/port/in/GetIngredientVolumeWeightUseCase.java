package com.remake.ingredient.application.port.in;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 사전 재료 이름 → "1ml에 몇 g"(g/ml) 조회(#610, 결정 #588). 장바구니·요리 차감·식단표 배정이 같은 값을 쓰도록 이 UseCase만 부르고
 * 환산표 테이블을 직접 읽지 않는다. 받은 값은 {@code UnitConversion.convertWithGramsPerMl}에 넘긴다.
 * <ul>
 * <li>이름은 사전 이름과 정확히 같을 때만 찾는다(앞뒤 공백 무시). 포함·비슷한 이름은 찾지 않는다.</li>
 * <li>사전에 없거나 g/ml 값이 없는 재료는 빈 값이다. 그 재료는 지금처럼 종류가 다른 단위로 처리한다.</li>
 * </ul>
 */
public interface GetIngredientVolumeWeightUseCase {

	Optional<BigDecimal> findGramsPerMl(String name);

	/** 여러 재료를 한 번에 찾는다. 키는 받은 이름 그대로이고, 값이 없는 이름은 결과에 없다. */
	Map<String, BigDecimal> findGramsPerMl(Collection<String> names);
}
