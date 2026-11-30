package com.remake.auth.adapter.in.web;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.remake.auth.application.port.in.TestAccountLoginUseCase;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * 1·2차 테스트용 계정 로그인. 소셜 로그인과 따로 두어 테스트가 끝나면 이 파일과 서비스만 지우면 되게 한다.
 * 서버 설정(remake.test-account.login-enabled)이 꺼져 있으면 NOT_FOUND다.
 */
@Tag(name = "인증")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public/auth/test-account")
public class TestAccountLoginController {

	private final TestAccountLoginUseCase testAccountLoginUseCase;
	private final AuthCookieWriter authCookieWriter;

	@Operation(summary = "테스트 계정 로그인", description = """
			1·2차 테스트용 고정 계정(tester01~tester24)과 공용 비밀번호로 로그인합니다. 처음이면 계정을 만들고 온보딩과 냉장고 재료까지 채웁니다.
			성공하면 소셜 로그인과 같은 액세스·리프레시 토큰 쿠키를 내려주고, 본문에는 온보딩 완료 여부(항상 true)를 담습니다.
			아이디나 비밀번호가 틀리면 OAUTH_FAILED, 서버에서 기능을 끈 상태면 NOT_FOUND입니다.""")
	@PostMapping
	public OAuthLoginResponse login(@Valid @RequestBody TestAccountLoginRequest request,
			HttpServletResponse response) {
		TestAccountLoginUseCase.Result result = testAccountLoginUseCase.login(
				new TestAccountLoginUseCase.Command(request.loginId(), request.passcode()));
		authCookieWriter.writeLoginCookies(response, result.accessToken(), result.refreshToken(),
				result.refreshExpiresAt());
		return new OAuthLoginResponse(result.onboardingCompleted());
	}
}
