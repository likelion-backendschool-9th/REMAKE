package com.remake.share.application.port.in;

import java.util.List;

/**
 * 참고 자료로 넘기는 공개 공유 레시피 하나(#576). 식단표 생성이 요리 후보로 바꿔 쓴다(#707).
 *
 * @param title           원본 레시피의 제목(AI가 만든 것). 공유 글 제목이 아니다
 * @param ingredientNames 원본 레시피의 재료 이름(화면 순서). 공유한 회원이 냉장고에 직접 적은 이름이 남아 있을 수 있어
 *                        부르는 쪽은 원문을 AI에 넣지 않는다(식단표는 재료 사전 이름으로 바꿔 보냄)
 * @param cookMinutes     원본 레시피의 조리 시간(분)
 * @param saveCount       누적 저장 수. 공유 랭킹처럼 작성자 본인의 저장을 빼고, 여러 주에 공유했으면 더한 값이다
 */
public record ReferenceSharedRecipe(Long recipeId, String title, List<String> ingredientNames, int cookMinutes,
		int saveCount) {

	public ReferenceSharedRecipe {
		ingredientNames = List.copyOf(ingredientNames);
	}
}
