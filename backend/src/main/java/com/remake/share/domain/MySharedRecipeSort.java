package com.remake.share.domain;

/** 내 공유 글 목록(GET /api/v1/user/shared-recipes/mine) 정렬 기준(#681). */
public enum MySharedRecipeSort {
	/** 최신 공유순(기본) */
	SHARED_DESC,
	/** 오래된 순 */
	SHARED_ASC
}
