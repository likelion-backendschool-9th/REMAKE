package com.remake.share.application.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * 회원별 계정 정지({@code ACCOUNT_BAN}) 조회 결과 짧은 TTL 캐시(#549).
 * 서버 메모리만 쓴다({@code FixedWindowRateLimiter}와 같음). 운영은 서버 1대라 충분하고,
 * 블루·그린 전환 중에는 슬롯마다 따로 둔다. 제재를 새로 걸면 {@link #evict(Long)}로 바로 지운다.
 */
@Component
public class AccountBanStatusCache {

	/** 제재 종료 시각을 캐시에 넣어 TTL보다 먼저 해제를 반영한다. */
	static final Duration TTL = Duration.ofSeconds(30);

	private static final int CLEANUP_THRESHOLD = 10_000;

	private final ConcurrentHashMap<Long, Entry> entries = new ConcurrentHashMap<>();
	/** {@link #evict(Long)}마다 올린다. 조회 중 지워진 뒤 옛 "정지 아님"이 다시 들어가지 않게 한다. */
	private final ConcurrentHashMap<Long, Long> generations = new ConcurrentHashMap<>();

	/** 조회를 시작하기 전의 세대. {@link #putIfGeneration}에 그대로 넘긴다. */
	long generation(Long userId) {
		return generations.getOrDefault(userId, 0L);
	}

	/**
	 * 신선하면 정지 여부. 캐시 없음·만료면 empty.
	 * 정지였는데 {@code endsAt}이 지났으면 false로 바꾸되, 읽은 항목이 그대로일 때만({@code replace}).
	 * 그 사이 다른 값(영구 정지 등)이 들어 있으면 비우지 않고 empty를 돌려 DB를 다시 보게 한다.
	 */
	Optional<Boolean> get(Long userId, LocalDateTime now, Instant instant) {
		Entry entry = entries.get(userId);
		if (entry == null) {
			return Optional.empty();
		}
		if (entry.cachedAt().plus(TTL).isBefore(instant)) {
			entries.remove(userId, entry);
			return Optional.empty();
		}
		if (entry.suspended() && entry.endsAt() != null && !entry.endsAt().isAfter(now)) {
			Entry cleared = new Entry(false, null, instant);
			if (!entries.replace(userId, entry, cleared)) {
				return Optional.empty();
			}
			return Optional.of(false);
		}
		return Optional.of(entry.suspended());
	}

	/**
	 * {@code expectedGeneration}이 조회 시작과 같을 때만 넣는다.
	 * 조회 중 {@link #evict}로 세대가 바뀌었으면 넣지 않아, 방금 지운 뒤 "정지 아님"이 30초 남는 일을 막는다.
	 */
	void putIfGeneration(
			Long userId, long expectedGeneration, boolean suspended, LocalDateTime endsAt, Instant instant) {
		if (generation(userId) != expectedGeneration) {
			return;
		}
		Entry written = new Entry(suspended, suspended ? endsAt : null, instant);
		entries.put(userId, written);
		if (generation(userId) != expectedGeneration) {
			entries.remove(userId, written);
			return;
		}
		if (entries.size() > CLEANUP_THRESHOLD) {
			Instant staleBefore = instant.minus(TTL);
			entries.values().removeIf(e -> e.cachedAt().isBefore(staleBefore));
		}
	}

	/** 테스트·직접 채우기용. 운영 조회 경로는 {@link #putIfGeneration}을 쓴다. */
	void put(Long userId, boolean suspended, LocalDateTime endsAt, Instant instant) {
		putIfGeneration(userId, generation(userId), suspended, endsAt, instant);
	}

	void evict(Long userId) {
		if (userId == null) {
			return;
		}
		generations.merge(userId, 1L, Long::sum);
		entries.remove(userId);
	}

	/** 통합 테스트가 DB를 비운 뒤 회원 id가 다시 1부터 쓰이므로, 테스트마다 호출해 옛 값을 지운다. */
	public void clear() {
		entries.clear();
		generations.clear();
	}

	private record Entry(boolean suspended, LocalDateTime endsAt, Instant cachedAt) {
	}
}
