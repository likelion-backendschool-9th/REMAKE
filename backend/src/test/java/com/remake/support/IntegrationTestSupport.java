package com.remake.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.remake.auth.adapter.out.oauth.SocialOAuthAdapter;
import com.remake.cart.application.service.CartDeductionService;
import com.remake.global.config.AsyncConfig;
import com.remake.global.config.RateLimitProperties;
import com.remake.global.config.UploadProperties;
import com.remake.global.security.RateLimitFilter;
import com.remake.global.security.TestLoginAttributeFilter;
import com.remake.ingredient.adapter.out.persistence.IngredientCatalogCache;
import com.remake.mealplan.adapter.out.ai.GeminiMealPlanAdapter;
import com.remake.notification.application.port.out.LoadNotificationPort;
import com.remake.share.application.port.in.CheckUserSanctionUseCase;
import com.remake.share.application.service.AccountBanStatusCache;
import com.remake.mealplan.application.port.out.MealPlanJobQueuePort;
import com.remake.receipt.adapter.out.ocr.GeminiReceiptTextAdapter;
import com.remake.receipt.application.port.out.ReceiptImageStoragePort;
import com.remake.recipe.adapter.out.ai.GeminiRecipeAdapter;
import com.remake.recipe.application.port.in.GetRecipeIngredientHaveUseCase;
import com.remake.user.adapter.out.mail.LoggingDeletionCodeMailAdapter;
import com.remake.subscription.adapter.out.payment.TossPaymentsAdapter;
import com.remake.user.domain.AuthProvider;

/**
 * 모든 통합 테스트의 부모 클래스. 테스트 클래스는 이 클래스를 상속만 하고 설정 어노테이션을 붙이지 않는다.
 * 설정이 모두 같아야 Spring 앱을 한 번만 띄우고 재사용한다. 규칙: docs/agent/backend-testing.md (한국어판 docs/developer/backend-testing.md)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTestSupport.TestConfig.class)
public abstract class IntegrationTestSupport {

	/**
	 * 마이그레이션이 넣는 기준 데이터 테이블. 테스트가 비우지 않는다.
	 * 기준 데이터를 넣는 마이그레이션을 만들면 같은 PR에서 여기에 추가한다. 빠뜨리면 앱이 뜰 때 TestDatabase가 알려 준다.
	 */
	static final Set<String> REFERENCE_TABLES = Set.of("ingredient_categories", "ingredient_catalog",
			"ingredient_volume_weights");

	@TestConfiguration(proxyBeanMethods = false)
	static class TestConfig {

		// 앱 하나에 PostgreSQL 컨테이너 하나. 개발 DB에는 연결하지 않는다. 운영(compose.prod.yml)의 PostgreSQL 버전을 바꾸면 여기도 바꾼다.
		@Bean
		@ServiceConnection
		PostgreSQLContainer postgres() {
			return new PostgreSQLContainer("postgres:17");
		}

		// 운영 Clock 대신 쓰는 시험용 시계. 테스트마다 기본 시각으로 돌아간다.
		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock();
		}

		// 앱이 뜬 직후 테이블을 검사하고, 테스트마다 기준 데이터 밖의 테이블을 비운다.
		@Bean
		TestDatabase testDatabase(JdbcTemplate jdbcTemplate) {
			return new TestDatabase(jdbcTemplate, REFERENCE_TABLES);
		}

		// MockMvc requestAttr(loginUserId)로 보안 체인에 로그인을 넣는다. src/main에는 두지 않는다(#137).
		@Bean
		TestLoginAttributeFilter testLoginAttributeFilter() {
			return new TestLoginAttributeFilter();
		}
	}

	@Autowired
	protected MockMvc mockMvc;

	@Autowired
	protected JdbcTemplate jdbcTemplate;

	// 저장 어댑터는 운영처럼 트랜잭션 안에서 부른다.
	@Autowired
	protected TransactionTemplate transactionTemplate;

	@Autowired
	protected MutableClock clock;

	@Autowired
	private TestDatabase testDatabase;

	@Autowired
	private UploadProperties uploadProperties;

	// 요청 제한 필터(RateLimitFilter)의 호출 횟수 기록을 테스트마다 지우려고 보안 필터 목록을 받는다.
	@Autowired
	private FilterChainProxy filterChainProxy;

	// 계정 정지 조회 캐시(#549). DB를 비운 뒤 회원 id가 다시 쓰이므로 테스트마다 지운다.
	@Autowired
	private AccountBanStatusCache accountBanStatusCache;

	@Autowired
	private CheckUserSanctionUseCase checkUserSanctionUseCase;

	// 재료 사전 캐시(#620). 사전을 직접 바꾼 테스트가 있으면 다음 테스트가 옛 값을 보지 않게 테스트마다 지운다.
	@Autowired
	private IngredientCatalogCache ingredientCatalogCache;

	// 이벤트 비동기 적재가 truncate 전에 끝나게 기다린다. SyncTaskExecutor로 바꾸지 않는다.
	@Autowired
	@Qualifier(AsyncConfig.EVENT_TASK_EXECUTOR)
	private ThreadPoolTaskExecutor eventTaskExecutor;

	// 식단표 생성 서버 작업. 작업이 끝난 뒤에 비우도록 기다린다(작업이 이벤트도 남기므로 이벤트보다 먼저 기다린다).
	@Autowired
	@Qualifier(AsyncConfig.MEAL_PLAN_TASK_EXECUTOR)
	private ThreadPoolTaskExecutor mealPlanTaskExecutor;

	// 외부 서비스 어댑터는 여기서 어댑터 클래스 단위로 가짜로 바꾼다.
	@MockitoBean
	protected SocialOAuthAdapter socialOAuthAdapter;

	// AI 레시피 생성. 실제 Gemini를 부르지 않는다. 테스트마다 필요한 응답·예외를 stub한다.
	@MockitoBean
	protected GeminiRecipeAdapter geminiRecipeAdapter;

	// 식단표 조리법 AI(#707). 실제 Gemini를 부르지 않는다. 테스트마다 writePlan·writeSlot의 조리법·예외를 stub한다.
	// stub하지 않으면 빈 목록(모든 칸이 빠짐 → 다시 물어도 빠져 AI_INVALID_RESPONSE)이다. 요리는 실제 요리 목록에서 서버가 고른다.
	@MockitoBean
	protected GeminiMealPlanAdapter mealPlanAiAdapter;

	// 식단표 작업 대기열 상태. 진짜 구현을 그대로 쓰되, 짧은 식단표 다시 만들기 테스트가 "기다리는 작업 있음"을 끼워 넣는다(#511).
	@MockitoSpyBean
	protected MealPlanJobQueuePort mealPlanJobQueue;

	// 계정 삭제 인증번호 메일. 실제 SMTP를 쓰지 않고 테스트가 평문 번호를 가로챈다.
	// (MockedAdapterWiringTest가 구체 어댑터 생성자를 검사하므로 포트가 아니라 어댑터를 바꾼다.)
	@MockitoBean
	protected LoggingDeletionCodeMailAdapter deletionCodeMailAdapter;

	// 영수증 사진 판독(OCR). 실제 Gemini를 부르지 않는다. 테스트마다 판독 결과 문자열·예외를 stub한다.
	@MockitoBean
	protected GeminiReceiptTextAdapter receiptText;

	// 영수증 사진 저장소. 진짜 구현을 그대로 쓰되 호출을 지켜보고 일부 호출만 실패시킬 수 있다.
	// 테스트 클래스마다 따로 선언하면 Spring 컨텍스트가 하나 더 떠서(앱·DB 기동 2회) 여기 한 곳에 둔다.
	@MockitoSpyBean
	protected ReceiptImageStoragePort images;

	// 영수증 등록의 장바구니 자동 차감. 진짜 구현을 그대로 쓰되 일부 테스트가 실패를 끼워 넣어 롤백을 확인한다.
	@MockitoSpyBean
	protected CartDeductionService cartDeductionService;

	// 알림 확인 쿼리. 진짜 구현을 그대로 쓰되, 9시 배치가 "오늘 알림 없음"을 확인한 직후 저장 직후 알림이 먼저 커밋되는 순서를
	// 끼워 넣는다(#631). 테스트 클래스에서 선언하면 Spring 컨텍스트가 하나 더 떠서 여기 둔다.
	@MockitoSpyBean
	protected LoadNotificationPort loadNotificationPort;

	// 레시피 재료 보유 여부. 진짜 구현을 그대로 쓰되, 생성·다시 받기 테스트가 조회 실패를 끼워 넣어 응답이 성공으로 남는지 확인한다.
	@MockitoSpyBean
	protected GetRecipeIngredientHaveUseCase recipeIngredientHave;

	// 짧은 시간 과다 호출 제한 설정. test 프로필은 꺼 두고(application-test.yml) RateLimitApiTest만 enabled()를 stub해 켠다.
	// 설정값을 테스트 클래스에서 바꾸면(@TestPropertySource) 앱이 하나 더 뜨므로 여기서 바꾼다.
	// 켠 채로 다음 테스트로 넘어가면 다른 테스트가 429로 실패하므로, Spring의 자동 되돌림에 기대지 않고 cleanUp에서 직접 되돌린다.
	@MockitoSpyBean
	protected RateLimitProperties rateLimitProperties;

	// 토스 자동결제. 실제 토스를 부르지 않는다. 테스트마다 발급·결제 응답을 stub한다.
	@MockitoBean
	protected TossPaymentsAdapter tossPaymentsAdapter;

	/** 테스트용 회원 한 명을 넣고 id를 돌려준다. provider_user_id는 호출마다 다르게 만든다. */
	/**
	 * 회원 행을 다른 트랜잭션이 잠근 동안 같은 요청을 requests번 동시에 보내고, 모두 그 잠금을 기다리는 것을 확인한 뒤 푼다.
	 * 회원 행 잠금으로 동시 요청을 한 줄로 세우는 코드(#192 AUTH-27·59)를 시간 운 없이 검증한다.
	 * 요청이 잠금을 기다리지 않으면(잠그지 않는 코드) 15초 뒤 실패한다. 결과는 보낸 순서대로 돌려준다.
	 */
	protected <T> List<T> sendWhileUserRowLocked(Long userId, int requests, Callable<T> request) throws Exception {
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(requests + 1)) {
			Future<?> holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
				jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
				locked.countDown();
				try {
					release.await(15, TimeUnit.SECONDS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}));
			try {
				if (!locked.await(15, TimeUnit.SECONDS)) {
					throw new IllegalStateException("회원 행을 잠그지 못했습니다.");
				}
				List<Future<T>> sent = new ArrayList<>();
				for (int i = 0; i < requests; i++) {
					sent.add(executor.submit(request));
				}
				Awaitility.await().atMost(Duration.ofSeconds(15)).until(() -> {
					Integer waiting = jdbcTemplate.queryForObject("""
							SELECT count(*) FROM pg_stat_activity
							WHERE datname = current_database() AND wait_event_type = 'Lock'
							""", Integer.class);
					return waiting != null && waiting >= requests;
				});
				release.countDown();
				holder.get(15, TimeUnit.SECONDS);
				List<T> results = new ArrayList<>();
				for (Future<T> future : sent) {
					results.add(future.get(15, TimeUnit.SECONDS));
				}
				return results;
			} finally {
				release.countDown();
			}
		}
	}

	protected Long createUser() {
		return createUser(AuthProvider.KAKAO, "test-" + System.nanoTime());
	}

	protected Long createUser(AuthProvider provider, String providerUserId) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO users (provider, provider_user_id, email, role, plan, onboarding_completed,
				                   recipe_supplement_enabled, notification_enabled, created_at, updated_at)
				VALUES (?, ?, NULL, 'USER', 'BASIC', false, false, true, ?, ?)
				RETURNING id
				""", Long.class, provider.name(), providerUserId, now, now);
	}

	/** 서버 EventTracker(@Async) 적재가 끝날 때까지 기다린다. */
	protected void awaitEventWrites() {
		awaitIdle(eventTaskExecutor, Duration.ofSeconds(3));
	}

	/** 식단표 생성 서버 작업이 모두 끝날 때까지 기다린다. */
	protected void awaitMealPlanJobs() {
		awaitIdle(mealPlanTaskExecutor, Duration.ofSeconds(10));
	}

	/*
	 * Awaitility는 기본으로 첫 확인 전에 100ms를 쉰다. cleanUp이 테스트마다 두 번 부르므로 그대로 두면
	 * 통합 테스트 하나에 200ms씩 그냥 늘어난다. 0ms가 아니라 10ms인 이유: idle()은 작업자 스레드가
	 * 대기열에서 작업을 막 꺼냈지만 아직 실행 중으로 표시되기 전인 짧은 순간을 "비어 있음"으로 볼 수 있다.
	 * 전역 기본값(Awaitility.setDefaultPollDelay)은 다른 테스트의 대기까지 바꾸므로 쓰지 않는다.
	 */
	private static void awaitIdle(ThreadPoolTaskExecutor executor, Duration atMost) {
		Awaitility.await()
				.pollDelay(Duration.ofMillis(10))
				.pollInterval(Duration.ofMillis(10))
				.atMost(atMost)
				.until(() -> idle(executor));
	}

	private static boolean idle(ThreadPoolTaskExecutor executor) {
		ThreadPoolExecutor pool = executor.getThreadPoolExecutor();
		return executor.getActiveCount() == 0 && pool.getQueue().isEmpty();
	}

	/** 재료 카테고리 id. 기준 데이터 id는 하드코딩하지 않고 code로 찾는다(예: categoryId("MEAT")). */
	protected Long categoryId(String code) {
		return jdbcTemplate.queryForObject("SELECT id FROM ingredient_categories WHERE code = ?", Long.class, code);
	}

	/**
	 * 냉장고 재료 한 건을 넣고 id를 돌려준다. 단위·양은 기본값(EA, 1)이고 생성·수정 시각은 시험용 시계를 따른다.
	 * 사용자는 createUser()로 먼저 만든다. 없는 사용자 번호면 외래 키 오류로 실패한다.
	 */
	protected Long createIngredient(Long userId, String categoryCode, String name, LocalDate expirationDate) {
		return createIngredient(userId, categoryCode, name, expirationDate, null);
	}

	protected Long createIngredient(Long userId, String categoryCode, String name, LocalDate expirationDate,
			Long price) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO ingredients (user_id, category_id, name, storage, expiration_date, amount, initial_amount,
				                         unit, price, created_at, updated_at)
				VALUES (?, ?, ?, 'FRIDGE', ?, 1, 1, 'EA', ?, ?, ?)
				RETURNING id
				""", Long.class, userId, categoryId(categoryCode), name, expirationDate, price, now, now);
	}

	/**
	 * 레시피 한 건(빠른 생성, 1인분, 10분)을 넣고 id를 돌려준다. 재료·단계는 넣지 않는다.
	 * 식단 칸·장바구니·저장 목록처럼 레시피 id만 필요한 테스트가 쓴다(레시피 FK가 있어 없는 번호는 넣을 수 없다).
	 * 사용자는 createUser()로 먼저 만든다.
	 */
	protected Long createRecipe(Long userId) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO recipes (user_id, source, title, servings, cook_minutes, created_at)
				VALUES (?, 'QUICK', '테스트 레시피', 1, 10, ?)
				RETURNING id
				""", Long.class, userId, LocalDateTime.now(clock));
	}

	// 출처 외래 키를 만족하도록 테스트에서 실제 영수증 품목을 만든다.
	protected Long createReceiptItem(Long userId, String name, String categoryCode) {
		LocalDateTime now = LocalDateTime.now(clock);
		Long receiptId = jdbcTemplate.queryForObject("""
				INSERT INTO receipts (user_id, purchased_on, store_name, image_key, created_at)
				VALUES (?, ?, '동네마트', 'test-image', ?) RETURNING id
				""", Long.class, userId, now.toLocalDate(), now);
		return jdbcTemplate.queryForObject("""
				INSERT INTO receipt_items (receipt_id, category_id, name, storage, created_at)
				VALUES (?, ?, ?, 'FRIDGE', ?) RETURNING id
				""", Long.class, receiptId, categoryId(categoryCode), name, now);
	}

	/*
	 * 요청 제한의 호출 횟수는 앱 메모리에 남는다. DB를 비우면 회원 id가 다시 1부터 시작하고 시계도 처음으로 돌아가므로,
	 * 지우지 않으면 다음 테스트가 앞 테스트의 횟수(user:1 등)를 이어받아 429를 받을 수 있다.
	 * 기록은 RateLimitFilter 안의 비공개 필드(limiter.windows)라서 운영 코드를 바꾸지 않고 이름으로 꺼내 지운다.
	 * 운영 코드에서 필드 이름을 바꾸면 여기서 IllegalArgumentException이 나므로 같이 고친다.
	 */
	private void clearRateLimitCounts() {
		filterChainProxy.getFilterChains().stream()
				.flatMap(chain -> chain.getFilters().stream())
				.filter(RateLimitFilter.class::isInstance)
				.forEach(filter -> {
					Object limiter = ReflectionTestUtils.getField(filter, "limiter");
					((Map<?, ?>) ReflectionTestUtils.getField(limiter, "windows")).clear();
				});
	}

	/**
	 * JDBC로 {@code ACCOUNT_BAN}을 넣은 뒤 호출한다. 로그인·보호 API가 캐시에 남은 "미정지"를 쓰지 않게 한다(#549).
	 * 운영 경로(신고 처리)는 저장 커밋 후 스스로 {@link CheckUserSanctionUseCase#evictAccountBanCache}를 부른다.
	 */
	protected void evictAccountBanCache(Long userId) {
		checkUserSanctionUseCase.evictAccountBanCache(userId);
	}

	/** JDBC로 {@code ingredient_catalog}를 바꾼 뒤 호출한다. 캐시에 남은 옛 사전을 버리고 다음 조회에서 다시 읽게 한다(#620). */
	protected void clearIngredientCatalogCache() {
		ingredientCatalogCache.clear();
	}

	@AfterEach
	void cleanUp() throws IOException {
		awaitMealPlanJobs();
		awaitEventWrites();
		clock.reset();
		Mockito.reset(rateLimitProperties);
		clearRateLimitCounts();
		accountBanStatusCache.clear();
		ingredientCatalogCache.clear();
		testDatabase.cleanUp();
		// 파일 저장 어댑터는 가짜로 바꾸지 않는다. 테스트 전용 폴더의 파일만 지운다.
		Path root = Path.of(uploadProperties.rootDirectory());
		try (var files = Files.walk(root)) {
			for (Path file : files.filter(path -> !Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)).toList()) {
				Files.deleteIfExists(file);
			}
		}
	}
}
