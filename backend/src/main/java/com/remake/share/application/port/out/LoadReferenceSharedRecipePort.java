package com.remake.share.application.port.out;

import java.util.List;

/** 참고 자료로 쓸 공개 공유 레시피의 원본 레시피 id(#576). */
public interface LoadReferenceSharedRecipePort {

	/** 공개(VISIBLE) 글의 원본 레시피 id. 누적 저장 수 많은 순, 같으면 최근 공유 순, 최대 limit개 */
	List<Long> popularRecipeIds(int limit);
}
