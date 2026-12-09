package com.remake.share.application.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.share.application.port.in.CaptureHourlyRecipeRanksUseCase;
import com.remake.share.application.port.out.HourlyRecipeRankPort;
import com.remake.share.domain.SharedRecipe;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class HourlyRecipeRankService implements CaptureHourlyRecipeRanksUseCase {
	private final HourlyRecipeRankPort ranks;
	private final Clock clock;

	@Override
	@Transactional
	public void capture() {
		var now = LocalDateTime.now(clock.withZone(ZoneId.of("Asia/Seoul")));
		var baselineAt = now.truncatedTo(ChronoUnit.HOURS);
		// 유일 키 선점과 기준 순위 저장을 함께 커밋한다. 빈 순위도 완료 기록을 남긴다.
		if (ranks.claim(baselineAt, now)) {
			ranks.capture(SharedRecipe.weekStart(now), baselineAt);
		}
		ranks.deleteBefore(baselineAt.minusHours(24));
	}
}
