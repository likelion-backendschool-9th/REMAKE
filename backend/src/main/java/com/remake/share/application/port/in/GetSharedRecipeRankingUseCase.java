package com.remake.share.application.port.in;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
			boolean hasNext, @Schema(nullable = true) String nextCursor,
			@Schema(description = "해당 순위의 KST 주 시작 월요일 00시") LocalDateTime weekStart,
			@Schema(description = "현재 순위 계산 시각. 인기순 더 보기에서는 첫 조회 시각을 유지") LocalDateTime rankingAt,
			@Schema(nullable = true, description = "비교 대상 KST 정각. 실제 기록 존재를 보장하지 않으며 latest는 null")
			LocalDateTime rankBaselineAt) {
		public Ranking(String weekLabel, List<Item> content, int page, int size, long totalElements,
				boolean hasNext, String nextCursor) {
			this(weekLabel, content, page, size, totalElements, hasNext, nextCursor, null, null, null);
		}

		public Ranking withTiming(LocalDateTime weekStart, LocalDateTime rankingAt, boolean popular) {
			return new Ranking(weekLabel, content, page, size, totalElements, hasNext, nextCursor,
					weekStart, rankingAt, popular ? rankingAt.truncatedTo(ChronoUnit.HOURS) : null);
		}

		public Ranking(String weekLabel, List<Item> content, int page, int size, long totalElements, boolean hasNext) {
			this(weekLabel, content, page, size, totalElements, hasNext, null);
		}
	}

	/** latest의 순위·변동, 정각 기준 기록 없음·동일 순위는 null. 변동은 같은 주 정각 기준 순위 - 현재 순위. */
	@Schema(name = "SharedRecipeRankingItem")
	record Item(Long id, @Schema(nullable = true) Integer rank, @Schema(nullable = true) Integer rankChange,
			String title, String imageUrl, String ingredientSummary, int extraIngredientCount, LocalDateTime sharedAt) { }
}
