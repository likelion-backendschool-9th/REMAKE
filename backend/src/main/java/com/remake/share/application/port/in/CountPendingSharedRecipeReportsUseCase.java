package com.remake.share.application.port.in;

/** 신고가 대기 중인 공유 글 수. 같은 글은 한 건이다. */
public interface CountPendingSharedRecipeReportsUseCase {

	long countPendingPosts();
}
