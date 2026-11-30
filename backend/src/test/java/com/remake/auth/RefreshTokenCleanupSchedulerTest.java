package com.remake.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.auth.application.port.in.DeleteRefreshTokensForUserUseCase;
import com.remake.support.IntegrationTestSupport;

class RefreshTokenCleanupSchedulerTest extends IntegrationTestSupport {

	@Autowired
	private DeleteRefreshTokensForUserUseCase deleteRefreshTokensForUserUseCase;

	@Test
	void 만료된_리프레시_토큰만_삭제한다() {
		Long userA = createUser();
		Long userB = createUser();
		LocalDateTime now = LocalDateTime.now(clock);

		insertRefreshToken(userA, "expired-before", now.minusSeconds(1), now.minusDays(2));
		insertRefreshToken(userA, "expired-at", now, now.minusDays(1));
		insertRefreshToken(userA, "valid-after", now.plusSeconds(1), now);
		insertRefreshToken(userB, "valid-future", now.plusDays(1), now);

		int deleted = deleteRefreshTokensForUserUseCase.purgeExpired();

		assertThat(deleted).isEqualTo(2);
		assertThat(countByHash("expired-before")).isZero();
		assertThat(countByHash("expired-at")).isZero();
		assertThat(countByHash("valid-after")).isOne();
		assertThat(countByHash("valid-future")).isOne();
	}

	@Test
	void 반복_실행해도_추가_삭제가_없다() {
		Long user = createUser();
		LocalDateTime now = LocalDateTime.now(clock);

		insertRefreshToken(user, "expired-once", now.minusMinutes(5), now.minusDays(1));
		assertThat(deleteRefreshTokensForUserUseCase.purgeExpired()).isEqualTo(1);

		assertThat(deleteRefreshTokensForUserUseCase.purgeExpired()).isZero();
	}

	private void insertRefreshToken(Long userId, String hash, LocalDateTime expiresAt, LocalDateTime createdAt) {
		jdbcTemplate.update("""
				INSERT INTO refresh_tokens (user_id, token_hash, expires_at, created_at)
				VALUES (?, ?, ?, ?)
				""", userId, hash, expiresAt, createdAt);
	}

	private int countByHash(String hash) {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, hash);
	}
}
