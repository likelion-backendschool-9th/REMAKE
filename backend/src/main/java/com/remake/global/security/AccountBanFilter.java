package com.remake.global.security;

import java.io.IOException;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.remake.global.error.ErrorCode;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

/**
 * 계정 정지(ACCOUNT_BAN) 중인 회원이 이미 발급된 액세스 토큰으로 보호 API를 호출하면 막는다(#448 제안 A).
 * 인증이 끝난 뒤, 요청마다 {@code user_sanctions}에서 유효한 ACCOUNT_BAN을 본다.
 * 로그인·토큰 갱신(공개 API)은 이 필터 대상이 아니고 {@code AuthService}가 막는다.
 */
@Component
@RequiredArgsConstructor
public class AccountBanFilter extends OncePerRequestFilter {

	private final CheckUserSanctionUseCase sanctions;
	private final SecurityErrorWriter securityErrorWriter;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
			throws ServletException, IOException {
		if (isProtectedApi(request) && isAccountSuspended()) {
			securityErrorWriter.write(response, ErrorCode.ACCOUNT_SUSPENDED);
			return;
		}
		filterChain.doFilter(request, response);
	}

	private static boolean isProtectedApi(HttpServletRequest request) {
		String path = request.getRequestURI();
		return path.startsWith("/api/v1/user/") || path.startsWith("/api/v1/admin/");
	}

	private boolean isAccountSuspended() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof LoginUserPrincipal principal)) {
			return false;
		}
		return sanctions.isAccountSuspended(principal.userId());
	}
}
