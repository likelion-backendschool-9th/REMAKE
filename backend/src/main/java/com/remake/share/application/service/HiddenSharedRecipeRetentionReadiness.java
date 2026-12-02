package com.remake.share.application.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class HiddenSharedRecipeRetentionReadiness implements ApplicationRunner {
	private final HiddenSharedRecipePolicy policy;
	private final ExpireHiddenSharedRecipePort posts;

	@Override
	public void run(ApplicationArguments args) {
		if (policy.enabled() && posts.countUnresolvedHiddenPosts() > 0) {
			throw new IllegalStateException("숨김 정책 활성화 전 최초 숨김 시각을 운영 이력으로 보정해야 합니다.");
		}
	}
}
