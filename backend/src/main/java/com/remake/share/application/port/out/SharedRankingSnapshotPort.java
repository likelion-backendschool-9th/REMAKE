package com.remake.share.application.port.out;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.remake.share.application.port.out.LoadSharedRecipeRankingPort.Row;

public interface SharedRankingSnapshotPort {
	void save(Snapshot snapshot, List<Row> rows);
	Optional<Snapshot> find(UUID id, Long userId, String queryHash, LocalDateTime cutoff);
	List<Row> visibleRows(UUID id);
	void deleteBefore(LocalDateTime cutoff);

	record Snapshot(UUID id, Long userId, String queryHash, LocalDateTime weekStart, LocalDateTime createdAt) { }
}
