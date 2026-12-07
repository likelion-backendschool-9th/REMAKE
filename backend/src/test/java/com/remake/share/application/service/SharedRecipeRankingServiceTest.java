package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.share.application.port.in.GetSharedRecipeRankingUseCase.Item;
import com.remake.share.application.port.out.LoadSharedRecipeRankingPort;
import com.remake.share.application.port.out.LoadSharedRecipeRankingPort.Row;
import com.remake.share.application.port.out.SharedRankingSnapshotPort;

class SharedRecipeRankingServiceTest {
	private final LoadSharedRecipeRankingPort rankings = mock(LoadSharedRecipeRankingPort.class);
	private final GetRecipeIngredientSummariesUseCase recipes = mock(GetRecipeIngredientSummariesUseCase.class);
	private final SharedRankingSnapshotPort snapshots = mock(SharedRankingSnapshotPort.class);
	private final Clock clock = Clock.fixed(Instant.parse("2026-03-04T01:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final SharedRecipeRankingService service = new SharedRecipeRankingService(rankings, recipes, clock, snapshots);

	@ParameterizedTest
	@ValueSource(strings = {"popular", "latest", "popularCursor", "latestCursor", "top"})
	void 현재_페이지의_중복없는_ID만_일괄조회하고_응답순서와_순위를_유지한다(String mode) {
		var rows = List.of(row(8L, 30L, 2), row(7L, 10L, 4), row(6L, 30L, 5));
		stub(mode, rows);
		// 조회 결과 순서와 응답 순서는 다르며 재료 0개도 유효한 요약이다.
		Map<Long, IngredientSummary> summaries = new LinkedHashMap<>();
		summaries.put(10L, new IngredientSummary("", 0));
		summaries.put(30L, new IngredientSummary("물 · 소금 · 대파", 2));
		when(recipes.getIngredientSummaries(any())).thenReturn(summaries);

		var items = read(mode);

		assertThat(items).extracting(Item::id).containsExactly(8L, 7L, 6L);
		assertThat(items).extracting(Item::rank).containsExactly(2, 4, 5);
		assertThat(items).extracting(Item::ingredientSummary).containsExactly("물 · 소금 · 대파", "", "물 · 소금 · 대파");
		assertThat(items).extracting(Item::extraIngredientCount).containsExactly(2, 0, 2);
		verify(recipes).getIngredientSummaries(List.of(30L, 10L));
	}

	@ParameterizedTest
	@ValueSource(strings = {"popular", "latest", "popularCursor", "latestCursor", "top"})
	void 요약에서_없는_원본이_빠져도_기존_RECIPE_NOT_FOUND를_유지한다(String mode) {
		stub(mode, List.of(row(8L, 30L, 2), row(7L, 10L, 4)));
		when(recipes.getIngredientSummaries(any())).thenReturn(Map.of(30L, new IngredientSummary("물", 0)));

		assertThatThrownBy(() -> read(mode)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RECIPE_NOT_FOUND));
	}

	@ParameterizedTest
	@ValueSource(strings = {"popular", "latest", "popularCursor", "latestCursor", "top"})
	void 빈_페이지에서는_요약을_조회하지않는다(String mode) {
		stub(mode, List.of());

		assertThat(read(mode)).isEmpty();
		verifyNoInteractions(recipes);
	}

	private void stub(String mode, List<Row> rows) {
		var page = new PageImpl<>(rows);
		switch (mode) {
			case "popular" -> when(rankings.popularListing(any(), any(), anyString(), anyInt(), anyInt())).thenReturn(page);
			case "latest" -> when(rankings.latest(anyString(), anyInt(), anyInt())).thenReturn(page);
			case "top" -> when(rankings.popular(any(), any(), anyString(), anyInt(), anyInt())).thenReturn(page);
			case "popularCursor" -> {
				var candidates = new ArrayList<>(rows);
				// 스냅샷 후보여도 현재 페이지 밖이면 요약을 읽지 않는다.
				if (!rows.isEmpty()) {
					candidates.add(row(99L, 999L, 6));
				}
				when(rankings.popular(any(), any(), anyString(), anyInt(), anyInt()))
						.thenReturn(new PageImpl<>(candidates));
			}
			case "latestCursor" -> {
				var candidates = new ArrayList<>(rows);
				if (!rows.isEmpty()) {
					candidates.add(row(99L, 999L, 6));
				}
				when(rankings.latestAfter(anyString(), any(), anyLong(), anyInt())).thenReturn(candidates);
				when(rankings.latest(anyString(), anyInt(), anyInt())).thenReturn(page);
			}
			default -> throw new IllegalArgumentException(mode);
		}
	}

	private List<Item> read(String mode) {
		return switch (mode) {
			case "top" -> service.weeklyTop().items().stream().map(i -> new Item(i.id(), i.rank(), null,
					i.title(), i.imageUrl(), i.ingredientSummary(), i.extraIngredientCount(), null)).toList();
			case "popularCursor" -> service.rankingCursor(1L, "popular", "", "", 3).content();
			case "latestCursor" -> service.rankingCursor(1L, "latest", "", "", 3).content();
			default -> service.ranking(mode, "", 0, 3).content();
		};
	}

	private Row row(Long id, Long recipeId, int rank) {
		return new Row(id, recipeId, "공유 " + id, LocalDateTime.now(clock), rank, rank + 1, "photo.jpg", null);
	}
}
