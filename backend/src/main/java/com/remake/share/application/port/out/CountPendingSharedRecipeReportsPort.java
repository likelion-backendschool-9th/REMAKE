package com.remake.share.application.port.out;

/** shared_recipe_reports에서 대기 신고 글을 센다. */
public interface CountPendingSharedRecipeReportsPort {

	long countPendingPosts();
}
