package com.remake.ingredient.adapter.in.web;

/**
 * 재료 이름 입력 규칙(요청 본문·쿼리 파라미터 검증에서 같이 쓴다).
 * NUL 문자(\u0000)는 PostgreSQL이 문자열로 저장하지 못해, 검사 없이 DB까지 가면 500이 된다. 요청 단계에서 400으로 거절한다.
 */
final class IngredientNameRules {

	static final String NO_NUL_REGEX = "[^\\u0000]*";
	static final String NO_NUL_MESSAGE = "사용할 수 없는 문자가 들어 있습니다.";

	private IngredientNameRules() {
	}
}
