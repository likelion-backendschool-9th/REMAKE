package com.remake.ingredient.domain;

/**
 * 서버가 정한 단위가 어디서 왔는지(#642). 화면은 DEFAULT일 때만 사용자가 단위를 고르게 한다(#588 결정).
 * <ul>
 * <li>CATALOG: 사전에서 찾은 단위. 이름이 정확히 같거나, 이름에 같은 카테고리의 사전 이름이 들어 있을 때다.
 * 사전에서 원래 개(EA)인 계란·사과도 여기에 속하고 사용자가 바꿀 수 없다.</li>
 * <li>DEFAULT: 사전에서 찾지 못해 {@link IngredientUnitPolicy#DEFAULT_UNIT}으로 정한 단위</li>
 * </ul>
 */
public enum IngredientUnitSource {
	CATALOG,
	DEFAULT
}
