package com.remake.global.security;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.remake.global.error.ErrorCode;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;

/**
 * 계정 정지(ACCOUNT_BAN) 중인 회원이 이미 발급된 액세스 토큰으로 API를 호출하면 막는다(#448 제안 A).
 * 인증된 요청이면 검사하되, 공개 API({@code /api/v1/public/**})와 아래 허용 목록은 통과시킨다.
 * <ul>
 * <li>공개 API: 정지 회원 쿠키가 남아 있어도 다른 계정 로그인·refresh가 되게</li>
 * <li>로그아웃·회원 탈퇴(공용 기기 탈출·개인정보 삭제권)</li>
 * <li>구독 해지·환불(기존 토큰이 살아 있는 동안; 정지 적용 때 이미 종료·환불된 구독이면 앱 환불은 대상 없음)</li>
 * <li>소유 VISIBLE 공유 글 삭제(domain-rules: 제재 중에도 삭제 유지)</li>
 * </ul>
 * 로그인·토큰 갱신의 계정 정지 판정은 {@code AuthService}가 한다(공개 API는 이 필터를 건너뜀).
 * {@code RateLimitFilter} 뒤에 두어 정지 회원의 연타도 호출 제한에 잡히게 한다.
 * {@code @Component}로 두지 않는다(서블릿 필터로 한 번 더 등록되지 않게).
 */
@Slf4j
public class AccountBanFilter extends OncePerRequestFilter {

	/** PathPattern `{id}`는 한 세그먼트만 맞추므로 `/shared-recipes/{id}/save`와는 겹치지 않는다. */
	private static final RequestMatcher PUBLIC_API;
	private static final List<RequestMatcher> ALLOWLIST;

	static {
		PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
		PUBLIC_API = paths.matcher("/api/v1/public/**");
		ALLOWLIST = List.of(
				paths.matcher(HttpMethod.POST, "/api/v1/user/auth/logout"),
				paths.matcher(HttpMethod.POST, "/api/v1/user/account/deletion-code"),
				paths.matcher(HttpMethod.POST, "/api/v1/user/account/deletion"),
				paths.matcher(HttpMethod.POST, "/api/v1/user/subscription/cancel"),
				paths.matcher(HttpMethod.POST, "/api/v1/user/subscription/refund"),
				paths.matcher(HttpMethod.DELETE, "/api/v1/user/shared-recipes/{id}"));
	}

	private final CheckUserSanctionUseCase sanctions;
	private final SecurityErrorWriter securityErrorWriter;

	public AccountBanFilter(CheckUserSanctionUseCase sanctions, SecurityErrorWriter securityErrorWriter) {
		this.sanctions = sanctions;
		this.securityErrorWriter = securityErrorWriter;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		// 공개 API는 ACCESS_TOKEN이 있어도 건너뛴다(정지 회원 쿠키로 다른 사람 로그인이 막히지 않게).
		if (PUBLIC_API.matches(request)) {
			filterChain.doFilter(request, response);
			return;
		}
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof LoginUserPrincipal principal)) {
			filterChain.doFilter(request, response);
			return;
		}
		if (isAllowlisted(request)) {
			filterChain.doFilter(request, response);
			return;
		}
		try {
			if (sanctions.isAccountSuspended(principal.userId())) {
				securityErrorWriter.write(response, ErrorCode.ACCOUNT_SUSPENDED);
				return;
			}
		}
		catch (RuntimeException ex) {
			log.warn("계정 정지 조회 실패: userId={}, path={}", principal.userId(), request.getRequestURI(), ex);
			securityErrorWriter.write(response, ErrorCode.SERVICE_UNAVAILABLE);
			return;
		}
		filterChain.doFilter(request, response);
	}

	private static boolean isAllowlisted(HttpServletRequest request) {
		for (RequestMatcher matcher : ALLOWLIST) {
			if (matcher.matches(request)) {
				return true;
			}
		}
		return false;
	}
}
