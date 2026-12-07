package com.remake.recipe.domain;

import java.math.BigDecimal;

/**
 * {@link UnitConversion#convertWithGramsPerMl} 결과(#610). amount는 냉장고 단위의 양이고 소수 셋째 자리까지다.
 * approximate가 true면 재료별 g/ml로 부피↔무게를 바꾼 근사값이다(계량 방법에 따라 10~20% 차이). 같은 종류끼리 바꾼 값은 false다.
 */
public record ConvertedAmount(BigDecimal amount, boolean approximate) {
}
