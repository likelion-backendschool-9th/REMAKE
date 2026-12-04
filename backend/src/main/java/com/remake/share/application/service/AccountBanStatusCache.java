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

	/**
	 * 신선하면 정지 여부. 캐시 없음·만료면 empty.
	 * 정지였는데 {@code endsAt}이 지났으면 false로 바꾸고 캐시도 갱신한다.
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
			entries.put(userId, cleared);
			return Optional.of(false);
		}
		return Optional.of(entry.suspended());
	}

	void put(Long userId, boolean suspended, LocalDateTime endsAt, Instant instant) {
		entries.put(userId, new Entry(suspended, suspended ? endsAt : null, instant));
		if (entries.size() > CLEANUP_THRESHOLD) {
			Instant staleBefore = instant.minus(TTL);
			entries.values().removeIf(e -> e.cachedAt().isBefore(staleBefore));
		}
	}

	void evict(Long userId) {
		if (userId != null) {
			entries.remove(userId);
		}
	}

	/** 통합 테스트가 DB를 비운 뒤 회원 id가 다시 1부터 쓰이므로, 테스트마다 호출해 옛 값을 지운다. */
	public void clear() {
		entries.clear();
	}

	private record Entry(boolean suspended, LocalDateTime endsAt, Instant cachedAt) {
	}
}
