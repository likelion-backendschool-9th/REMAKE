package com.remake.share.application.port.in;

import java.time.LocalDateTime;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

public interface GetSharedRecipeRankingUseCase {

	WeeklyTop weeklyTop();

	Ranking ranking(String sort, String query, int page, int size);

	Ranking rankingCursor(Long userId, String sort, String query, String cursor, int size);

	void deleteExpiredSnapshots();

	record WeeklyTop(List<TopItem> items) { }

	record TopItem(int rank, Long id, String title, String imageUrl, String ingredientSummary,
			int extraIngredientCount) { }

	record Ranking(String weekLabel, List<Item> content, int page, int size, long totalElements,
			boolean hasNext, @Schema(nullable = true) String nextCursor) {
		public Ranking(String weekLabel, List<Item> content, int page, int size, long totalElements, boolean hasNext) {
			this(weekLabel, content, page, size, totalElements, hasNext, null);
		}
	}

	/** latest의 순위·변동과 지난주 기록이 없는 변동은 null. 변동은 지난주 순위 - 이번 주 순위. */
	@Schema(name = "SharedRecipeRankingItem")
	record Item(Long id, @Schema(nullable = true) Integer rank, @Schema(nullable = true) Integer rankChange,
			String title, String imageUrl, String ingredientSummary, int extraIngredientCount, LocalDateTime sharedAt) { }
}
