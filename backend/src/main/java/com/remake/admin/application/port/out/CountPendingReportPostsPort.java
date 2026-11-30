package com.remake.admin.application.port.out;

/** 처리 대기 중인 신고 글 수. 같은 글의 신고는 한 건으로 센다. */
public interface CountPendingReportPostsPort {

	long countPendingPosts();
}
