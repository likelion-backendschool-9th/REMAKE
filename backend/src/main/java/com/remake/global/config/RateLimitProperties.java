package com.remake.global.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 짧은 시간 과다 호출 제한(#444). 1분 동안 셀 수 있는 호출 수다.
 * <ul>
 * <li>publicPerMinute: 로그인 전 공개 API(/api/v1/public/**), IP 기준</li>
 * <li>userPerMinute: 로그인 후 사용자·운영자 API, 회원 기준</li>
 * <li>heavyPerMinute: AI 생성·다시 받기·식단 생성·식단 칸 교체·영수증 OCR, 회원 기준(userPerMinute와 따로 센다)</li>
 * <li>eventsPerMinute: 이벤트 전송(/api/v1/user/events), 회원 기준(userPerMinute와 따로 센다).
 * 화면은 최대 50개씩 모아 30초마다 보내 1분 2~3번이 정상이다</li>
 * </ul>
 * 통합 테스트는 같은 시계·같은 IP로 많이 호출하므로 test 프로필에서 enabled=false로 끈다.
 */
@ConfigurationProperties(prefix = "remake.rate-limit")
public record RateLimitProperties(
		@DefaultValue("true") boolean enabled,
		@DefaultValue("20") int publicPerMinute,
		@DefaultValue("120") int userPerMinute,
		@DefaultValue("5") int heavyPerMinute,
		@DefaultValue("30") int eventsPerMinute) {
}
