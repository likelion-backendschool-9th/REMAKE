package com.remake.share.application.port.in;

import java.util.List;

/**
 * 다른 기능(식단표 생성)이 AI 요청의 참고 자료로 쓸 공개 공유 레시피를 읽는다(#576).
 * <p>
 * 공개(VISIBLE) 글의 원본 레시피만 누적 저장 수가 많은 순(같으면 최근 공유 순)으로 최대 limit개 돌려준다.
 * 같은 레시피를 여러 주에 공유했으면 하나로 묶고 저장 수를 더한다. 저장 수는 공유 랭킹처럼 작성자 본인의 저장을 빼고 센다.
 * 공유 글 제목은 사용자가 입력한 글이라 돌려주지 않는다(AGENTS.md 제품 규칙 2). 제목은 원본 레시피(AI가 만든 것)의 제목이다.
 */
public interface GetReferenceSharedRecipesUseCase {

	List<ReferenceSharedRecipe> getReferenceRecipes(int limit);
}
