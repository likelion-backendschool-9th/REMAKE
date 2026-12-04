package com.remake.share.application.port.in;

import java.util.List;

/**
 * 참고 자료로 넘기는 공개 공유 레시피 하나(#576).
 *
 * @param title           원본 레시피의 제목(AI가 만든 것). 공유 글 제목이 아니다
 * @param ingredientNames 원본 레시피의 재료 이름(화면 순서)
 */
public record ReferenceSharedRecipe(Long recipeId, String title, List<String> ingredientNames) {

	public ReferenceSharedRecipe {
		ingredientNames = List.copyOf(ingredientNames);
	}
}
