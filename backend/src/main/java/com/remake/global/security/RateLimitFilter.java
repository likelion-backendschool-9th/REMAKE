package com.remake.global.security;

import java.io.IOException;
import java.time.Clock;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.remake.global.config.RateLimitProperties;
import com.remake.global.error.ErrorCode;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * 짧은 시간 과다 호출 제한(#444, QA COM-06). 한도를 넘으면 429 RATE_LIMITED와 Retry-After(초)를 돌려준다.
 * <ul>
 * <li>/api/v1/public/**: IP 기준 1분 publicPerMinute회</li>
 * <li>로그인한 /api/v1/user/**·/api/v1/admin/**: 회원 기준 1분 userPerMinute회</li>
 * <li>AI·OCR 호출 API({@link #HEAVY_PATHS}): 위와 별도로 회원 기준 1분 heavyPerMinute회</li>
 * <li>이벤트 전송({@link #EVENTS_PATH}): 회원 기준 1분 eventsPerMinute회. 일반 한도에는 넣지 않아 화면 API 한도를 줄이지 않는다.
 * 요청 하나에 최대 50개라 한 회원이 1분에 저장할 수 있는 이벤트는 eventsPerMinute × 50개까지다</li>
 * </ul>
 * 헬스 체크 등 /api/ 밖 경로와 OPTIONS는 세지 않는다.
 * 로그인하지 않은 사용자·운영자 API 요청은 보안 체인이 401로 막으므로 세지 않는다.
 * IP는 request.getRemoteAddr()다. 운영은 forward-headers-strategy: native라 프록시가 넘긴 사용자 IP가 들어온다.
 * 회원을 알아야 하므로 SecurityConfig가 AuthCookieFilter 뒤에 끼운다. @Component로 두지 않는다(서블릿 필터로 한 번 더 등록되지 않게).
 */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

	static final String EVENTS_PATH = "/api/v1/user/events";

	/** 한 번에 AI·OCR을 부르는 API. 실패하면 횟수가 차감되지 않아 연타하면 외부 비용만 나간다. */
	static final List<Pattern> HEAVY_PATHS = List.of(
			Pattern.compile("/api/v1/user/recipes/generate"),
			Pattern.compile("/api/v1/user/recipes/\\d+/regenerate"),
			Pattern.compile("/api/v1/user/meal-plans/generate"),
			Pattern.compile("/api/v1/user/meal-plan-slots/\\d+/replace"),
			Pattern.compile("/api/v1/user/receipts/scan"));

	private final RateLimitProperties properties;
	private final SecurityErrorWriter errorWriter;
	private final FixedWindowRateLimiter limiter;

	public RateLimitFilter(RateLimitProperties properties, SecurityErrorWriter errorWriter, Clock clock) {
		this.properties = properties;
		this.errorWriter = errorWriter;
		this.limiter = new FixedWindowRateLimiter(clock);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		long retryAfter = properties.enabled() ? retryAfterSeconds(request) : 0;
		if (retryAfter > 0) {
			log.info("호출 제한 초과: path={}, retryAfter={}s", request.getRequestURI(), retryAfter);
			response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter));
			errorWriter.write(response, ErrorCode.RATE_LIMITED);
			return;
		}
		filterChain.doFilter(request, response);
	}

	/** 이 요청을 센다. 한도 안이면 0, 넘었으면 다시 부를 수 있을 때까지 남은 초. */
	private long retryAfterSeconds(HttpServletRequest request) {
		String path = request.getRequestURI();
		if (HttpMethod.OPTIONS.matches(request.getMethod()) || !path.startsWith("/api/")) {
			return 0;
		}
		if (path.startsWith("/api/v1/public/")) {
			return limiter.tryAcquire("ip:" + request.getRemoteAddr(), properties.publicPerMinute());
		}
		Long userId = loginUserId();
		if (userId == null) {
			return 0;
		}
		if (EVENTS_PATH.equals(path)) {
			return limiter.tryAcquire("events:" + userId, properties.eventsPerMinute());
		}
		long general = limiter.tryAcquire("user:" + userId, properties.userPerMinute());
		if (!HttpMethod.POST.matches(request.getMethod()) || !isHeavy(path)) {
			return general;
		}
		long heavy = limiter.tryAcquire("heavy:" + userId, properties.heavyPerMinute());
		return Math.max(general, heavy);
	}

	private static boolean isHeavy(String path) {
		return HEAVY_PATHS.stream().anyMatch(p -> p.matcher(path).matches());
	}

	private static Long loginUserId() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication != null && authentication.getPrincipal() instanceof LoginUserPrincipal principal
				? principal.userId()
				: null;
	}
}
