package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.List;

public interface ExpireHiddenSharedRecipePort {
	long countUnresolvedHiddenPosts();
	List<ExpiredPost> lockExpired(LocalDateTime cutoff);
	void purge(Long id, LocalDateTime now);

	record ExpiredPost(Long id, String imageKey) { }
}
