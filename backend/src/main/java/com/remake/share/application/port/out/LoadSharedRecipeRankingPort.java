package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;

public interface LoadSharedRecipeRankingPort {

	Page<Row> popular(LocalDateTime weekStart, LocalDateTime now, String query, int page, int size);

	Page<Row> popularListing(LocalDateTime weekStart, LocalDateTime now, String query, int page, int size);

	List<Row> unrankedAfter(LocalDateTime weekStart, LocalDateTime now, LocalDateTime publishedBefore,
			String query, UUID snapshotId, LocalDateTime sharedAt, long id, int size);

	long countUnranked(LocalDateTime weekStart, LocalDateTime now, LocalDateTime publishedBefore,
			String query, UUID snapshotId);

	Page<Row> latest(String query, int page, int size);

	List<Row> latestAfter(String query, LocalDateTime sharedAt, long id, int size);

	record Row(Long id, Long recipeId, String title, LocalDateTime sharedAt, Integer rank,
			Integer previousRank, String imageKey, LocalDateTime editedAt) { }
}
