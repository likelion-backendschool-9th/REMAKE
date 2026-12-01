package com.remake.share.application.port.in;

public interface ExpireHiddenSharedRecipesUseCase {
	/** 최초 숨김 후 30일이 지난 글을 최대 50개 정리한다. 반복 실행해도 이력을 바꾸지 않는다. */
	int expire();
}
