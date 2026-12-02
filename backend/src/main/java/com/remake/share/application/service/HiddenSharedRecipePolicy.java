package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.share.domain.SharedRecipe;

/** #473 포트폴리오 테스트 적용 합의에 따라 설정 파일에서 활성화한다. 작성자 제한·정리는 별도 시행일을 따른다. */
@Component
class HiddenSharedRecipePolicy {
	private final boolean enabled;
	private final LocalDate restrictionsEffectiveOn;
	private final Clock clock;

	HiddenSharedRecipePolicy(
			@Value("${remake.share.hidden-post-policy.enabled:false}") boolean enabled,
			@Value("${remake.share.hidden-post-policy.restrictions-effective-on:2027-01-01}") LocalDate restrictionsEffectiveOn,
			Clock clock) {
		this.enabled = enabled;
		this.restrictionsEffectiveOn = restrictionsEffectiveOn;
		this.clock = clock;
	}

	boolean enabled() {
		return enabled;
	}

	boolean restrictionsActive() {
		return enabled && !LocalDate.now(clock).isBefore(restrictionsEffectiveOn);
	}

	boolean restricts(SharedRecipe post) {
		// 정리된 글은 설정이 잘못 되돌아가도 원본 본문이나 작성자 삭제를 다시 허용하지 않는다.
		return post.status() == SharedRecipe.Status.HIDDEN
				&& (post.title() == null || post.imageKey() == null || restrictionsActive());
	}

	BusinessException denied() {
		return new BusinessException(ErrorCode.FORBIDDEN,
				"운영자가 숨긴 공유 글입니다. 이 글은 수정하거나 삭제할 수 없습니다.",
				Map.of("status", "HIDDEN", "canEdit", false, "canDelete", false));
	}
}