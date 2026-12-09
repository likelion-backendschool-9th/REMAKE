package com.remake.auth.adapter.in.web;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.remake.global.config.AuthProperties;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AuthCookieWriter {

	private final AuthProperties authProperties;
	private final Clock clock;

	/**
	 * 액세스 쿠키도 리프레시 쿠키와 같은 수명으로 둔다(#691). 액세스 토큰(JWT)은 30분에 만료되지만 쿠키가 남아 있어야
	 * 만료 뒤 요청이 UNAUTHORIZED가 아닌 TOKEN_EXPIRED로 답하고, 프론트가 refresh 1회 후 다시 보낸다.
	 */
	public void writeLoginCookies(HttpServletResponse response, String accessToken, String refreshToken,
			Instant refreshExpiresAt) {
		long maxAge = secondsUntil(refreshExpiresAt);
		response.addHeader(HttpHeaders.SET_COOKIE, accessCookie(accessToken, maxAge).toString());
		response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie(refreshToken, maxAge).toString());
	}

	/** refresh 때 새 액세스 쿠키. 수명은 남은 리프레시 토큰 기간과 같다. */
	public void writeAccessCookie(HttpServletResponse response, String accessToken, Instant refreshExpiresAt) {
		response.addHeader(HttpHeaders.SET_COOKIE,
				accessCookie(accessToken, secondsUntil(refreshExpiresAt)).toString());
	}

	public void clearAuthCookies(HttpServletResponse response) {
		response.addHeader(HttpHeaders.SET_COOKIE, accessCookie("", 0).toString());
		response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie("", 0).toString());
	}

	private long secondsUntil(Instant expiresAt) {
		return Math.max(0, Duration.between(clock.instant(), expiresAt).getSeconds());
	}

	private ResponseCookie accessCookie(String value, long maxAgeSeconds) {
		return baseCookie(authProperties.accessCookieName(), value, maxAgeSeconds);
	}

	private ResponseCookie refreshCookie(String value, long maxAgeSeconds) {
		return baseCookie(authProperties.refreshCookieName(), value, maxAgeSeconds);
	}

	private ResponseCookie baseCookie(String name, String value, long maxAgeSeconds) {
		return ResponseCookie.from(name, value)
				.httpOnly(true)
				.secure(authProperties.cookieSecure())
				.sameSite("Lax")
				.path("/")
				.maxAge(maxAgeSeconds)
				.build();
	}
}
