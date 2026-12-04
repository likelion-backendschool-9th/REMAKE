package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class AccountBanStatusCacheTest {

	private final AccountBanStatusCache cache = new AccountBanStatusCache();

	@Test
	void 없으면_empty다() {
		assertThat(cache.get(1L, LocalDateTime.parse("2026-12-04T09:00:00"), Instant.parse("2026-12-04T00:00:00Z")))
				.isEmpty();
	}

	@Test
	void TTL_안이면_정지_여부를_돌려준다() {
		LocalDateTime now = LocalDateTime.parse("2026-12-04T09:00:00");
		Instant instant = Instant.parse("2026-12-04T00:00:00Z");
		cache.put(1L, true, now.plusDays(30), instant);

		assertThat(cache.get(1L, now, instant)).contains(true);
		assertThat(cache.get(1L, now, instant.plus(AccountBanStatusCache.TTL).minusSeconds(1))).contains(true);
	}

	@Test
	void TTL이_지나면_empty다() {
		LocalDateTime now = LocalDateTime.parse("2026-12-04T09:00:00");
		Instant instant = Instant.parse("2026-12-04T00:00:00Z");
		cache.put(1L, true, now.plusDays(30), instant);

		assertThat(cache.get(1L, now, instant.plus(AccountBanStatusCache.TTL).plusMillis(1))).isEmpty();
	}

	@Test
	void 정지_종료_시각이_지났으면_false로_바꾼다() {
		LocalDateTime endsAt = LocalDateTime.parse("2026-12-04T09:10:00");
		Instant cachedAt = Instant.parse("2026-12-04T00:00:00Z");
		cache.put(1L, true, endsAt, cachedAt);

		Optional<Boolean> afterEnd = cache.get(1L, endsAt.plusMinutes(1), cachedAt.plusSeconds(5));
		assertThat(afterEnd).contains(false);
		assertThat(cache.get(1L, endsAt.plusMinutes(1), cachedAt.plusSeconds(6))).contains(false);
	}

	@Test
	void evict하면_다시_empty다() {
		LocalDateTime now = LocalDateTime.parse("2026-12-04T09:00:00");
		Instant instant = Instant.parse("2026-12-04T00:00:00Z");
		cache.put(1L, false, null, instant);
		cache.evict(1L);

		assertThat(cache.get(1L, now, instant)).isEmpty();
	}

	@Test
	void 영구_정지는_종료_시각_없이_true를_유지한다() {
		LocalDateTime now = LocalDateTime.parse("2026-12-04T09:00:00");
		Instant instant = Instant.parse("2026-12-04T00:00:00Z");
		cache.put(1L, true, null, instant);

		assertThat(cache.get(1L, now.plusYears(1), instant.plus(Duration.ofSeconds(1)))).contains(true);
	}
}
