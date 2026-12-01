package com.remake.share.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.share.application.port.in.CountPendingSharedRecipeReportsUseCase;
import com.remake.share.application.port.out.CountPendingSharedRecipeReportsPort;

import lombok.RequiredArgsConstructor;

/** 대기 신고 글 수. 운영 모니터링은 이 UseCase만 호출한다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class PendingSharedRecipeReportQueryService implements CountPendingSharedRecipeReportsUseCase {

	private final CountPendingSharedRecipeReportsPort reports;

	@Override
	public long countPendingPosts() {
		return reports.countPendingPosts();
	}
}
