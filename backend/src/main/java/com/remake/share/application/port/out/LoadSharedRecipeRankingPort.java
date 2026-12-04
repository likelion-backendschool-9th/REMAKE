package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.domain.Page;

public interface LoadSharedRecipeRankingPort {

	Page<Row> popular(LocalDateTime weekStart, LocalDateTime now, String query, int page, int size);

	Page<Row> latest(String query, int page, int size);

	List<Row> latestAfter(String query, LocalDateTime sharedAt, long id, int size);

	record Row(Long id, Long recipeId, String title, LocalDateTime sharedAt, Integer rank,
			Integer previousRank, String imageKey, LocalDateTime editedAt) { }
}
