package com.remake.event.application.port.in;

/**
 * 서버 이벤트 공통 필드. platform·appVersion은 요청 헤더(X-Client-Platform, X-App-Version)에서 채운다.
 * sessionId가 없으면 null로 저장한다.
 */
public record EventTrackCommand(
		Long userId,
		String sessionId,
		String platform,
		String appVersion,
		boolean seed) {

	public static EventTrackCommand ofUser(Long userId) {
		return new EventTrackCommand(userId, null, null, null, false);
	}

	/** 시드 데이터가 만든 이벤트(is_seed=true). 사용자 행동이 아니라 실제 지표에서 뺀다. 예: 테스트 계정 냉장고 시드 */
	public static EventTrackCommand ofSeed(Long userId) {
		return new EventTrackCommand(userId, null, null, null, true);
	}

	public static EventTrackCommand of(Long userId, String sessionId, String platform, String appVersion) {
		return new EventTrackCommand(userId, sessionId, platform, appVersion, false);
	}
}
