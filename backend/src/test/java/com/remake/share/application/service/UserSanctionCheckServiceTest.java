package com.remake.share.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.remake.share.application.port.out.ActiveAccountBan;
import com.remake.share.application.port.out.LoadActiveUserSanctionPort;

@ExtendWith(MockitoExtension.class)
class UserSanctionCheckServiceTest {

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");
	private static final Instant T0 = Instant.parse("2026-12-04T00:00:00Z");

	@Mock
	private LoadActiveUserSanctionPort sanctions;

	private AccountBanStatusCache cache;
	private Clock clock;
	private UserSanctionCheckService service;

	@BeforeEach
	void setUp() {
		cache = new AccountBanStatusCache();
		clock = Clock.fixed(T0, KST);
		service = new UserSanctionCheckService(sanctions, cache, clock);
	}

	@Test
	void 계정_정지는_첫_조회만_DB를_보고_다음은_캐시를_쓴다() {
		LocalDateTime now = LocalDateTime.now(clock);
		when(sanctions.findActiveAccountBan(1L, now))
				.thenReturn(Optional.of(new ActiveAccountBan(now.plusDays(30))));

		assertThat(service.isAccountSuspended(1L)).isTrue();
		assertThat(service.isAccountSuspended(1L)).isTrue();

		verify(sanctions, times(1)).findActiveAccountBan(eq(1L), any());
	}

	@Test
	void 캐시를_지우면_다시_DB를_본다() {
		LocalDateTime now = LocalDateTime.now(clock);
		when(sanctions.findActiveAccountBan(1L, now))
				.thenReturn(Optional.empty())
				.thenReturn(Optional.of(new ActiveAccountBan(null)));

		assertThat(service.isAccountSuspended(1L)).isFalse();
		service.evictAccountBanCache(1L);
		assertThat(service.isAccountSuspended(1L)).isTrue();

		verify(sanctions, times(2)).findActiveAccountBan(eq(1L), any());
	}

	@Test
	void 정지_종료_시각이_지나면_TTL_안에서도_DB_없이_해제된다() {
		LocalDateTime bannedAt = LocalDateTime.now(clock);
		when(sanctions.findActiveAccountBan(1L, bannedAt))
				.thenReturn(Optional.of(new ActiveAccountBan(bannedAt.plusSeconds(10))));
		assertThat(service.isAccountSuspended(1L)).isTrue();

		// TTL(30초) 안·endsAt 지남 → 캐시만으로 false, DB는 첫 조회뿐
		clock = Clock.fixed(T0.plusSeconds(15), KST);
		service = new UserSanctionCheckService(sanctions, cache, clock);
		assertThat(service.isAccountSuspended(1L)).isFalse();
		verify(sanctions, times(1)).findActiveAccountBan(eq(1L), any());
		verify(sanctions, never()).existsActive(any(), any(), any());
	}

	@Test
	void 조회_중_evict되면_옛_미정지를_캐시에_넣지_않는다() {
		LocalDateTime now = LocalDateTime.now(clock);
		when(sanctions.findActiveAccountBan(1L, now)).thenAnswer(invocation -> {
			service.evictAccountBanCache(1L);
			return Optional.empty();
		});

		assertThat(service.isAccountSuspended(1L)).isFalse();

		when(sanctions.findActiveAccountBan(1L, now))
				.thenReturn(Optional.of(new ActiveAccountBan(null)));
		assertThat(service.isAccountSuspended(1L)).isTrue();
		verify(sanctions, times(2)).findActiveAccountBan(eq(1L), any());
	}
}
