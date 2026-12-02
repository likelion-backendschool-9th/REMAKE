package com.remake.share.application.port.in;

import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

public interface UpdateSharedRecipeUseCase {
	Result update(Long userId, Long id, String title, SharedRecipePhotoUpload photo);

	@Schema(name = "UpdatedSharedRecipe")
	record Result(Long id, String title, String imageUrl, LocalDateTime sharedAt,
			@Schema(nullable = true) LocalDateTime editedAt) { }
}
