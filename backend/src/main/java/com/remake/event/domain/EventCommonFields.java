package com.remake.event.domain;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 이벤트 공통 필드(platform·app_version·session_id·screen·client_event_id)를 저장할 수 있는 값으로 정리한다(#196, COM-15).
 * 헤더·본문에서 온 값이 형식에 맞지 않거나 events 컬럼보다 길면 null로 바꾼다. 값이 틀려도 이벤트 자체는 버리지 않는다.
 * 컬럼 길이: platform 10, app_version 50, session_id 100, screen 100(V3).
 */
public final class EventCommonFields {

	/** 정의서 공통 필드 platform 값(헤더 X-Client-Platform) */
	public static final Set<String> PLATFORMS = Set.of("TWA", "PWA", "WEB");
	public static final int APP_VERSION_MAX_LENGTH = 50;
	public static final int SESSION_ID_MAX_LENGTH = 100;
	public static final int SCREEN_MAX_LENGTH = 100;
	/** client_event_id(V55) 길이. 프론트는 UUID(36자)를 보낸다 */
	public static final int CLIENT_EVENT_ID_MAX_LENGTH = 64;
	private static final Pattern CLIENT_EVENT_ID = Pattern.compile("[A-Za-z0-9_-]+");

	private EventCommonFields() {
	}

	/** TWA·PWA·WEB(대소문자 무관)만 대문자로 남긴다 */
	public static String platform(String raw) {
		String value = trimToNull(raw);
		if (value == null) {
			return null;
		}
		String upper = value.toUpperCase(Locale.ROOT);
		return PLATFORMS.contains(upper) ? upper : null;
	}

	public static String appVersion(String raw) {
		return withinLength(raw, APP_VERSION_MAX_LENGTH);
	}

	public static String sessionId(String raw) {
		return withinLength(raw, SESSION_ID_MAX_LENGTH);
	}

	public static String screen(String raw) {
		return withinLength(raw, SCREEN_MAX_LENGTH);
	}

	/** 영문·숫자·-·_만, 64자까지. 아니면 null(이벤트는 저장하되 중복을 거르지 않는다) */
	public static String clientEventId(String raw) {
		String value = withinLength(raw, CLIENT_EVENT_ID_MAX_LENGTH);
		return value != null && CLIENT_EVENT_ID.matcher(value).matches() ? value : null;
	}

	private static String withinLength(String raw, int maxLength) {
		String value = trimToNull(raw);
		return value != null && value.length() <= maxLength ? value : null;
	}

	private static String trimToNull(String raw) {
		if (raw == null) {
			return null;
		}
		String value = raw.trim();
		return value.isEmpty() ? null : value;
	}
}
