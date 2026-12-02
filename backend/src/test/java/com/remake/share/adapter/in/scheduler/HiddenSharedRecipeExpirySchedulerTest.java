package com.remake.share.adapter.in.scheduler;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import com.remake.share.application.port.in.ExpireHiddenSharedRecipesUseCase;
import org.junit.jupiter.api.Test;

class HiddenSharedRecipeExpirySchedulerTest {
	@Test
	void 기존숨김_시각검증을_포함한_앱준비가_끝나기전에는_정리하지않는다() {
		var expiry = mock(ExpireHiddenSharedRecipesUseCase.class);
		var scheduler = new HiddenSharedRecipeExpiryScheduler(expiry);
		scheduler.expire(); verifyNoInteractions(expiry);
		scheduler.ready(); scheduler.expire(); verify(expiry).expire();
	}
}
