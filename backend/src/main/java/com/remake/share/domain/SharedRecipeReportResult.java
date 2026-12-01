package com.remake.share.domain;

/** 운영자가 신고 글을 처리한 결과. VIOLATION은 숨김, DELETED는 삭제이며 둘 다 제재 한 단계를 적용한다. */
public enum SharedRecipeReportResult {
	VIOLATION,
	NO_ISSUE,
	DELETED
}
