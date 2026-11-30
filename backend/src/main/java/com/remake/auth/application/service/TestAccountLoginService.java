package com.remake.auth.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.auth.application.port.in.TestAccountLoginUseCase;
import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.auth.application.port.out.SaveRefreshTokenPort;
import com.remake.auth.application.port.out.TokenHasherPort;
import com.remake.auth.domain.RefreshToken;
import com.remake.auth.domain.TestAccount;
import com.remake.auth.domain.TestAccountFridgeSeed;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.application.port.in.SeedIngredientsUseCase;
import com.remake.user.application.port.in.ChangeUserPlanUseCase;
import com.remake.user.application.port.in.CompleteOnboardingUseCase;
import com.remake.user.application.port.in.FindOrCreateSocialUserUseCase;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.User;

import lombok.extern.slf4j.Slf4j;

/**
 * 1·2차 테스트용 계정 로그인. 토큰·쿠키와 로그인 이벤트는 소셜 로그인과 같게 남긴다(provider 값만 test).
 * <p>
 * remake.test-account.login-enabled=false(기본)이거나 비밀번호가 {@value #MIN_PASSCODE_LENGTH}자보다 짧으면
 * 기능이 없는 것처럼 NOT_FOUND다. 레포가 공개라 아이디는 누구나 알 수 있으므로, 비밀번호는 서버 .env에만 두고 길게 정한다.
 * 아이디·비밀번호가 틀리면 어느 쪽이 틀렸는지 알리지 않고 OAUTH_FAILED다.
 * <p>
 * 처음 로그인하면 계정을 만들고 TestAccount의 요금제·가구원 수·알레르기로 온보딩까지 끝내고, 냉장고에 TestAccountFridgeSeed 재료를 넣는다
 * (시드라 지출·지표에 섞이지 않는다, SeedIngredientsUseCase).
 * 이벤트는 소셜 로그인처럼 signup_completed(처음만)·login_succeeded·login_failed와, 온보딩 저장의 onboarding_completed가 남는다.
 * 성공 이벤트는 커밋 뒤에, login_failed는 트랜잭션 밖에서 남긴다(AuthService와 같은 순서).
 */
@Slf4j
@Service
public class TestAccountLoginService implements TestAccountLoginUseCase {

	static final int MIN_PASSCODE_LENGTH = 16;

	private static final String PROVIDER = AuthProvider.TEST.wireName();

	private final FindOrCreateSocialUserUseCase findOrCreateUserUseCase;
	private final GetUserUseCase getUserUseCase;
	private final ChangeUserPlanUseCase changeUserPlanUseCase;
	private final CompleteOnboardingUseCase completeOnboardingUseCase;
	private final SeedIngredientsUseCase seedIngredientsUseCase;
	private final JwtTokenPort jwtTokenPort;
	private final TokenHasherPort tokenHasherPort;
	private final SaveRefreshTokenPort saveRefreshTokenPort;
	private final EventTracker eventTracker;
	private final Clock clock;
	private final TransactionTemplate transactionTemplate;
	private final boolean enabled;
	private final byte[] passcode;

	public TestAccountLoginService(FindOrCreateSocialUserUseCase findOrCreateUserUseCase,
			GetUserUseCase getUserUseCase,
			ChangeUserPlanUseCase changeUserPlanUseCase,
			CompleteOnboardingUseCase completeOnboardingUseCase,
			SeedIngredientsUseCase seedIngredientsUseCase,
			JwtTokenPort jwtTokenPort,
			TokenHasherPort tokenHasherPort,
			SaveRefreshTokenPort saveRefreshTokenPort,
			EventTracker eventTracker,
			Clock clock,
			TransactionTemplate transactionTemplate,
			@Value("${remake.test-account.login-enabled:false}") boolean loginEnabled,
			@Value("${remake.test-account.passcode:}") String passcode) {
		this.findOrCreateUserUseCase = findOrCreateUserUseCase;
		this.getUserUseCase = getUserUseCase;
		this.changeUserPlanUseCase = changeUserPlanUseCase;
		this.completeOnboardingUseCase = completeOnboardingUseCase;
		this.seedIngredientsUseCase = seedIngredientsUseCase;
		this.jwtTokenPort = jwtTokenPort;
		this.tokenHasherPort = tokenHasherPort;
		this.saveRefreshTokenPort = saveRefreshTokenPort;
		this.eventTracker = eventTracker;
		this.clock = clock;
		this.transactionTemplate = transactionTemplate;
		boolean passcodeUsable = passcode != null && passcode.length() >= MIN_PASSCODE_LENGTH;
		if (loginEnabled && !passcodeUsable) {
			log.warn("테스트 계정 로그인을 켰지만 비밀번호가 {}자보다 짧아 끈 상태로 둔다.", MIN_PASSCODE_LENGTH);
		}
		this.enabled = loginEnabled && passcodeUsable;
		this.passcode = passcodeUsable ? passcode.getBytes(StandardCharsets.UTF_8) : new byte[0];
	}

	@Override
	public Result login(Command command) {
		if (!enabled) {
			throw new BusinessException(ErrorCode.NOT_FOUND);
		}
		TestAccount account = TestAccount.findByLoginId(command.loginId()).orElse(null);
		// 아이디가 없어도 비밀번호 비교는 하고, 어느 쪽이 틀렸는지 응답으로 구분되지 않게 한다
		boolean passcodeMatches = matchesPasscode(command.passcode());
		if (account == null || !passcodeMatches) {
			trackLoginFailed(ErrorCode.OAUTH_FAILED);
			throw new BusinessException(ErrorCode.OAUTH_FAILED);
		}
		try {
			return transactionTemplate.execute(status -> completeLogin(account));
		} catch (BusinessException ex) {
			trackLoginFailed(ex.getErrorCode());
			throw ex;
		}
	}

	private Result completeLogin(TestAccount account) {
		FindOrCreateSocialUserUseCase.Result created = findOrCreateUserUseCase.findOrCreate(
				AuthProvider.TEST, account.loginId(), null);
		User user = created.user();
		if (!user.isActive()) {
			throw new BusinessException(ErrorCode.OAUTH_FAILED);
		}
		if (created.newUser()) {
			changeUserPlanUseCase.changePlan(user.id(), TestAccount.PLAN);
			seedIngredientsUseCase.seedIngredients(fridgeSeed(user.id()));
			eventTracker.track(EventName.SIGNUP_COMPLETED, Screen.LOGIN, Map.of("provider", PROVIDER),
					EventTrackCommand.ofUser(user.id()));
		}
		if (!user.onboardingCompleted()) {
			completeOnboardingUseCase.complete(new CompleteOnboardingUseCase.Command(
					user.id(), TestAccount.HOUSEHOLD_SIZE, TestAccount.ALLERGEN_CODES));
		}
		User current = getUserUseCase.getUser(user.id())
				.orElseThrow(() -> new BusinessException(ErrorCode.OAUTH_FAILED));

		JwtTokenPort.IssuedTokens tokens = jwtTokenPort.issue(current.id(), current.role());
		saveRefreshTokenPort.save(RefreshToken.issue(current.id(), tokenHasherPort.hash(tokens.refreshToken()),
				LocalDateTime.ofInstant(tokens.refreshExpiresAt(), clock.getZone())));
		eventTracker.track(EventName.LOGIN_SUCCEEDED, Screen.LOGIN,
				Map.of("provider", PROVIDER, "is_new_user", created.newUser()),
				EventTrackCommand.ofUser(current.id()));
		return new Result(current.onboardingCompleted(), tokens.accessToken(), tokens.refreshToken(),
				tokens.refreshExpiresAt());
	}

	/** 로그인한 날 기준 소비기한으로 시드 재료를 만든다. 단위는 null로 두어 서버가 재료 사전 단위로 정한다 */
	private List<RegisterIngredientCommand> fridgeSeed(Long userId) {
		LocalDate today = LocalDate.now(clock);
		return TestAccountFridgeSeed.ITEMS.stream()
				.map(item -> new RegisterIngredientCommand(userId, item.name(), item.categoryCode(), item.storage(),
						today.plusDays(item.expiresInDays()), null, item.amount(), null, null, null))
				.toList();
	}

	private boolean matchesPasscode(String input) {
		byte[] given = input == null ? new byte[0] : input.getBytes(StandardCharsets.UTF_8);
		// 값에 따라 비교 시간이 달라지지 않는 MessageDigest.isEqual로 비교한다
		return MessageDigest.isEqual(passcode, given);
	}

	private void trackLoginFailed(ErrorCode errorCode) {
		eventTracker.track(EventName.LOGIN_FAILED, Screen.LOGIN,
				Map.of("provider", PROVIDER, "error_code", errorCode.name()),
				EventTrackCommand.ofUser(null));
	}
}
