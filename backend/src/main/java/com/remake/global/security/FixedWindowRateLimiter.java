package com.remake.global.security;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 키(회원·IP)별로 1분 고정 창 안의 호출 수를 센다. 서버 메모리에만 둔다.
 * 운영은 서버 1대라 충분하다. 블루·그린 전환 중 두 슬롯이 같이 떠 있는 몇십 초 동안은 슬롯마다 따로 센다.
 */
final class FixedWindowRateLimiter {

	static final long WINDOW_SECONDS = 60;

	/** 키가 이만큼 쌓이면 지난 창의 키를 지운다. */
	private static final int CLEANUP_THRESHOLD = 10_000;

	private final Clock clock;
	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

	FixedWindowRateLimiter(Clock clock) {
		this.clock = clock;
	}

	/** 한 번 센다. 한도 안이면 0, 넘었으면 다음 창이 열릴 때까지 남은 초(1 이상)를 돌려준다. */
	long tryAcquire(String key, int limit) {
		long now = clock.instant().getEpochSecond();
		long index = Math.floorDiv(now, WINDOW_SECONDS);
		Window window = windows.compute(key, (k, old) -> old == null || old.index() != index
				? new Window(index, 1)
				: new Window(index, old.count() + 1));
		if (windows.size() > CLEANUP_THRESHOLD) {
			windows.values().removeIf(w -> w.index() < index);
		}
		if (window.count() <= limit) {
			return 0;
		}
		return (index + 1) * WINDOW_SECONDS - now;
	}

	private record Window(long index, int count) {
	}
}
