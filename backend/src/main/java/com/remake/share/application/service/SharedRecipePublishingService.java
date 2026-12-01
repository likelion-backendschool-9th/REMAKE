package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeForSharingUseCase;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.application.port.in.StoreSharedRecipePhotoUseCase;
import com.remake.share.application.port.out.LoadSharedRecipePort;
import com.remake.share.application.port.out.SaveSharedRecipePort;
import com.remake.share.domain.SharedRecipe;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class SharedRecipePublishingService implements PublishSharedRecipeUseCase {
	private final GetRecipeForSharingUseCase recipes;
	private final CheckUserSanctionUseCase sanctions;
	private final LoadSharedRecipePort sharedRecipes;
	private final SaveSharedRecipePort saveSharedRecipe;
	private final StoreSharedRecipePhotoUseCase photos;
	private final EventTracker events;
	private final Clock clock;

	@Override
	@Transactional
	public Long publish(Long userId, Long recipeId, String title, SharedRecipePhotoUpload photo) {
		if (recipeId == null || recipeId <= 0 || title == null || title.isBlank()
				|| title.length() > SharedRecipe.TITLE_MAX_LENGTH) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		// 계정 정지(3·4차)는 이미 발급된 액세스 토큰(30분)으로도 글을 올리지 못하게 막는다. 로그인과 같은 ACCOUNT_SUSPENDED로 응답한다.
		if (sanctions.isAccountSuspended(userId)) {
			throw new BusinessException(ErrorCode.ACCOUNT_SUSPENDED);
		}
		// 공유 정지(1·2차)는 공유 기능만 막는다.
		if (sanctions.isShareSuspended(userId)) {
			throw new BusinessException(ErrorCode.SHARE_SUSPENDED);
		}
		recipes.getForPublishing(userId, recipeId);
		LocalDateTime start = SharedRecipe.weekStart(clock);
		if (sharedRecipes.existsInWeek(recipeId, start, start.plusWeeks(1))) {
			throw new BusinessException(ErrorCode.ALREADY_SHARED);
		}
		String key = photos.store(photo);
		Long id = saveSharedRecipe.save(recipeId, title.strip(), key);
		events.track(EventName.SHARED_RECIPE_PUBLISHED, Screen.SHARED_WRITE,
				Map.of("shared_recipe_id", id), EventTrackCommand.ofUser(userId));
		return id;
	}
}
