package com.remake.auth.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.auth.application.port.in.TestAccountLoginUseCase;
import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.auth.application.port.out.SaveRefreshTokenPort;
import com.remake.auth.application.port.out.TokenHasherPort;
import com.remake.event.application.port.in.EventTracker;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.SeedIngredientsUseCase;
import com.remake.user.application.port.in.ChangeUserPlanUseCase;
import com.remake.user.application.port.in.CompleteOnboardingUseCase;
import com.remake.user.application.port.in.FindOrCreateSocialUserUseCase;
import com.remake.user.application.port.in.GetUserUseCase;

// 테스트 계정 로그인이 꺼진 상태(설정 false·비밀번호 없음·짧은 비밀번호)는 기능이 없는 것처럼 NOT_FOUND이고 아무것도 만들지 않는다.
// 켜진 상태의 동작은 TestAccountLoginApiTest가 확인한다.
@ExtendWith(MockitoExtension.class)
class TestAccountLoginServiceTest {

	private static final String LONG_PASSCODE = "long-enough-passcode-1234";

	@Mock
	private FindOrCreateSocialUserUseCase findOrCreateUserUseCase;
	@Mock
	private GetUserUseCase getUserUseCase;
	@Mock
	private ChangeUserPlanUseCase changeUserPlanUseCase;
	@Mock
	private CompleteOnboardingUseCase completeOnboardingUseCase;
	@Mock
	private SeedIngredientsUseCase seedIngredientsUseCase;
	@Mock
	private JwtTokenPort jwtTokenPort;
	@Mock
	private TokenHasherPort tokenHasherPort;
	@Mock
	private SaveRefreshTokenPort saveRefreshTokenPort;
	@Mock
	private EventTracker eventTracker;
	@Mock
	private TransactionTemplate transactionTemplate;

	private TestAccountLoginService service(boolean enabled, String passcode) {
		return new TestAccountLoginService(findOrCreateUserUseCase, getUserUseCase, changeUserPlanUseCase,
				completeOnboardingUseCase, seedIngredientsUseCase, jwtTokenPort, tokenHasherPort, saveRefreshTokenPort,
				eventTracker, Clock.systemUTC(), transactionTemplate, enabled, passcode);
	}

	private void assertDisabled(TestAccountLoginService service, String passcode) {
		assertThatThrownBy(() -> service.login(new TestAccountLoginUseCase.Command("tester01", passcode)))
				.isInstanceOf(BusinessException.class)
				.extracting("errorCode")
				.isEqualTo(ErrorCode.NOT_FOUND);
		verifyNoInteractions(findOrCreateUserUseCase, seedIngredientsUseCase, jwtTokenPort, saveRefreshTokenPort,
				eventTracker, transactionTemplate);
	}

	@Test
	void 설정이_꺼져_있으면_비밀번호가_맞아도_NOT_FOUND다() {
		assertDisabled(service(false, LONG_PASSCODE), LONG_PASSCODE);
	}

	@Test
	void 켜도_비밀번호가_비어_있으면_NOT_FOUND다() {
		assertDisabled(service(true, ""), "");
	}

	@Test
	void 켜도_비밀번호가_16자보다_짧으면_NOT_FOUND다() {
		String shortPasscode = "a".repeat(TestAccountLoginService.MIN_PASSCODE_LENGTH - 1);
		assertDisabled(service(true, shortPasscode), shortPasscode);
	}
}
