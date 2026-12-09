package com.remake.share.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.recipe.application.port.in.GetRecipeIngredientSummariesUseCase;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.share.application.port.in.GetSharedRecipeRankingUseCase;
import com.remake.share.application.port.out.LoadSharedRecipeRankingPort;
import com.remake.share.application.port.out.LoadSharedRecipeRankingPort.Row;
import com.remake.share.application.port.out.SharedRankingSnapshotPort;
import com.remake.share.application.port.out.SharedRankingSnapshotPort.Snapshot;
import com.remake.share.domain.SharedRecipe;
import com.remake.share.domain.SharedRecipeRankingPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SharedRecipeRankingService implements GetSharedRecipeRankingUseCase {
	private final LoadSharedRecipeRankingPort rankings;
	private final GetRecipeIngredientSummariesUseCase recipes;
	private final Clock clock;
	private final SharedRankingSnapshotPort snapshots;

	@Override
	public WeeklyTop weeklyTop() {
		var rows = rankings.popular(SharedRecipe.weekStart(clock), now(), "", 0,
				SharedRecipeRankingPolicy.TOP_LIMIT);
		var summaries = summaries(rows.getContent());
		return new WeeklyTop(rows.getContent().stream().map(row -> {
			var summary = summary(row, summaries);
			return new TopItem(row.rank(), row.id(), row.title(), imageUrl(row), summary.summary(),
					summary.extraCount());
		}).toList());
	}

	@Override
	public Ranking ranking(String sort, String query, int page, int size) {
		if ((!"popular".equals(sort) && !"latest".equals(sort)) || page < 0 || size < 1
				|| size > SharedRecipeRankingPolicy.MAX_PAGE_SIZE) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String search = query == null ? "" : query.strip();
		LocalDateTime rankingAt = now();
		LocalDateTime weekStart = SharedRecipe.weekStart(rankingAt);
		var rows = "popular".equals(sort) ? rankings.popularListing(weekStart, rankingAt, search, page, size)
				: rankings.latest(search, page, size);
		return new Ranking(SharedRecipeRankingPolicy.weekLabel(weekStart.toLocalDate()),
				items(rows.getContent()), page, size, rows.getTotalElements(),
				rows.hasNext()).withTiming(weekStart, rankingAt, "popular".equals(sort));
	}

	// PostgreSQL의 같은 스냅샷에서 순서·공개 상태를 읽는다. 이후 요청은 공개 상태만 새로 확인한다.
	@Override
	@Transactional(isolation = Isolation.REPEATABLE_READ)
	public Ranking rankingCursor(Long userId, String sort, String query, String cursor, int size) {
		if ((!"popular".equals(sort) && !"latest".equals(sort)) || size < 1
				|| size > SharedRecipeRankingPolicy.MAX_PAGE_SIZE || cursor.length() > 512) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		String search = query == null ? "" : query.strip();
		String queryHash = hash(search);
		return "popular".equals(sort) ? popularCursor(userId, search, queryHash, cursor, size)
				: latestCursor(search, queryHash, cursor, size);
	}

	private Ranking popularCursor(Long userId, String search, String queryHash, String cursor, int size) {
		Snapshot snapshot;
		List<Row> rows;
		int after = 0;
		boolean unranked = false;
		LocalDateTime tailTime = null;
		long tailId = 0;
		if (cursor.isEmpty()) {
			var rankingAt = now();
			var weekStart = SharedRecipe.weekStart(rankingAt);
			rows = rankings.popular(weekStart, rankingAt, search, 0, SharedRecipeRankingPolicy.POPULAR_LIMIT).getContent();
			snapshot = new Snapshot(UUID.randomUUID(), userId, queryHash, weekStart, rankingAt);
			// 순위 구간에서 저장이 취소되어도 추가 목록에 같은 글을 다시 반환하지 않는다.
			if (!rows.isEmpty() || rankings.countUnranked(weekStart, now(), snapshot.createdAt(), search, snapshot.id()) > 0) {
				snapshots.save(snapshot, rows);
			}
		} else {
			UUID id;
			try {
				String[] parts = cursor.split("\\.", -1);
				if (parts.length != 3 || (!parts[0].equals("p") && !parts[0].equals("z"))) {
					throw new IllegalArgumentException();
				}
				id = UUID.fromString(parts[1]);
				unranked = parts[0].equals("z");
				if (unranked) {
					if (!parts[2].equals("_")) {
						String[] boundary = new String(Base64.getUrlDecoder().decode(parts[2]), StandardCharsets.UTF_8).split("\\|", -1);
						if (boundary.length != 2) { throw new IllegalArgumentException(); }
						tailTime = LocalDateTime.parse(boundary[0]);
						tailId = Long.parseLong(boundary[1]);
						if (tailId < 1 || tailTime.getYear() < 1 || tailTime.getYear() > 9999) { throw new IllegalArgumentException(); }
					}
				} else {
					after = Integer.parseInt(parts[2]);
					if (after < 1 || after >= SharedRecipeRankingPolicy.POPULAR_LIMIT) { throw new IllegalArgumentException(); }
				}
			} catch (java.time.DateTimeException | IllegalArgumentException e) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			snapshot = snapshots.find(id, userId, queryHash, now().minusHours(24))
					.orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT));
			if (!snapshot.weekStart().equals(SharedRecipe.weekStart(clock))) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
			rows = snapshots.visibleRows(id);
		}
		final int boundary = after;
		var remaining = unranked ? List.<Row>of() : rows.stream().filter(row -> row.rank() > boundary).toList();
		var selected = new ArrayList<>(remaining.stream().limit(size).toList());
		String next = null;
		if (remaining.size() > size) {
			next = "p." + snapshot.id() + "." + selected.getLast().rank();
		} else {
			int available = size - selected.size();
			var tail = rankings.unrankedAfter(snapshot.weekStart(), now(), snapshot.createdAt(), search,
					snapshot.id(), tailTime, tailId, available + 1);
			selected.addAll(tail.stream().limit(available).toList());
			if (tail.size() > available) {
				String key = "_";
				if (available > 0) {
					Row last = selected.getLast();
					key = Base64.getUrlEncoder().withoutPadding().encodeToString(
							(last.sharedAt() + "|" + last.id()).getBytes(StandardCharsets.UTF_8));
				}
				next = "z." + snapshot.id() + "." + key;
			}
		}
		long total = rows.size() + rankings.countUnranked(snapshot.weekStart(), now(), snapshot.createdAt(), search, snapshot.id());
		return new Ranking(SharedRecipeRankingPolicy.weekLabel(snapshot.weekStart().toLocalDate()),
				items(selected), 0, size, total, next != null, next)
				.withTiming(snapshot.weekStart(), snapshot.createdAt(), true);
	}

	private Ranking latestCursor(String search, String queryHash, String cursor, int size) {
		LocalDateTime time = null;
		long id = 0;
		if (!cursor.isEmpty()) {
			try {
				String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
				String[] parts = decoded.split("\\|", -1);
				if (parts.length != 4 || !parts[0].equals("l") || !parts[3].equals(queryHash)) {
					throw new IllegalArgumentException();
				}
				time = LocalDateTime.parse(parts[1]);
				id = Long.parseLong(parts[2]);
				if (id < 1 || time.getYear() < 1 || time.getYear() > 9999) {
					throw new IllegalArgumentException();
				}
			} catch (java.time.DateTimeException | IllegalArgumentException e) {
				throw new BusinessException(ErrorCode.INVALID_INPUT);
			}
		}
		var rows = rankings.latestAfter(search, time, id, size + 1);
		var selected = rows.stream().limit(size).toList();
		boolean hasNext = rows.size() > size;
		String next = null;
		if (hasNext) {
			var last = selected.getLast();
			next = Base64.getUrlEncoder().withoutPadding().encodeToString(
					("l|" + last.sharedAt() + "|" + last.id() + "|" + queryHash).getBytes(StandardCharsets.UTF_8));
		}
		var rankingAt = now();
		var weekStart = SharedRecipe.weekStart(rankingAt);
		return new Ranking(SharedRecipeRankingPolicy.weekLabel(weekStart.toLocalDate()),
				items(selected), 0, size,
				rankings.latest(search, 0, 1).getTotalElements(), hasNext, next)
				.withTiming(weekStart, rankingAt, false);
	}

	private String hash(String value) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	@Transactional
	public void deleteExpiredSnapshots() {
		snapshots.deleteBefore(now().minusHours(24));
	}

	private List<Item> items(List<Row> rows) {
		var summaries = summaries(rows);
		return rows.stream().map(row -> item(row, summaries)).toList();
	}

	private Item item(Row row, Map<Long, IngredientSummary> summaries) {
		var summary = summary(row, summaries);
		return new Item(row.id(), row.rank(), SharedRecipeRankingPolicy.rankChange(row.rank(), row.previousRank()),
				row.title(), imageUrl(row), summary.summary(), summary.extraCount(), row.sharedAt());
	}

	private Map<Long, IngredientSummary> summaries(List<Row> rows) {
		if (rows.isEmpty()) {
			return Map.of();
		}
		return recipes.getIngredientSummaries(rows.stream().map(Row::recipeId).distinct().toList());
	}

	private IngredientSummary summary(Row row, Map<Long, IngredientSummary> summaries) {
		var summary = summaries.get(row.recipeId());
		if (summary == null) {
			throw new BusinessException(ErrorCode.RECIPE_NOT_FOUND);
		}
		return summary;
	}

	private String imageUrl(Row row) {
		return SharedRecipe.imageUrl(row.id(), row.imageKey(), row.editedAt());
	}

	private LocalDateTime now() {
		return LocalDateTime.now(clock.withZone(ZoneId.of("Asia/Seoul")));
	}
}
