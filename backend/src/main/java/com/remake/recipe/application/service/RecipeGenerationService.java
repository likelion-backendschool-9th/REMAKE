package com.remake.recipe.application.service;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.quota.application.port.in.ConsumeRecipeQuotaUseCase;
import com.remake.quota.application.port.in.GetUsageQuotasUseCase;
import com.remake.quota.domain.RecipeQuota;
import com.remake.recipe.application.port.in.GenerateRecipeCommand;
import com.remake.recipe.application.port.in.GenerateRecipeUseCase;
import com.remake.recipe.application.port.in.RegenerateRecipeUseCase;
import com.remake.recipe.application.port.out.GenerateRecipeAiPort;
import com.remake.recipe.application.port.out.GeneratedRecipe;
import com.remake.recipe.application.port.out.LoadRecipePort;
import com.remake.recipe.application.port.out.RecipeAiRequest;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.CustomOptions;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.user.application.port.in.GetUserGenerationPreferencesUseCase;
import com.remake.user.application.port.in.GetUserUseCase;
import com.remake.user.domain.AllergenCode;
import com.remake.user.domain.User;

import lombok.extern.slf4j.Slf4j;

/**
 * 레시피 생성(API 28)과 다시 받기(API 29).
 * <ol>
 * <li>입력 확인과 재료 고르기(INVALID_INPUT, INGREDIENT_NOT_FOUND)</li>
 * <li>남은 횟수 확인(GENERATION_LIMIT_EXCEEDED, quota_exceeded 이벤트)</li>
 * <li>재료 보충 OFF면 재료가 충분한지(NO_INGREDIENTS)</li>
 * <li>AI 호출과 응답 검증. 실패하면 잠깐 쉬고 1회 다시 시도(AI_* 코드)</li>
 * <li>한 트랜잭션에서 레시피 저장 + 횟수 차감</li>
 * </ol>
 * AI 호출은 트랜잭션 밖에서 한다(최대 60초 동안 DB 연결을 잡지 않음). 실패는 차감하지 않고 이벤트로만 남긴다.
 */
@Slf4j
@Service
class RecipeGenerationService implements GenerateRecipeUseCase, RegenerateRecipeUseCase {

	private static final int MAX_AI_ATTEMPTS = 2;
	private static final Set<ErrorCode> RETRYABLE = Set.of(ErrorCode.AI_UPSTREAM_ERROR, ErrorCode.AI_TIMEOUT,
			ErrorCode.AI_INVALID_RESPONSE);
	/** 다시 받기 시 A→B→A 반복을 막기 위해 AI에 넘길 최근 레시피 제목 최대 개수 */
	private static final int RECENT_TITLES_LIMIT = 5;
	/** 가구원 수를 아직 정하지 않은 회원의 빠른 생성 인분 */
	private static final int DEFAULT_SERVINGS = 1;
	private static final int MAX_SERVINGS = 50;

	private final GetUserUseCase getUserUseCase;
	private final GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase;
	private final GetFridgeUseCase getFridgeUseCase;
	private final ConsumeRecipeQuotaUseCase consumeRecipeQuotaUseCase;
	private final GetUsageQuotasUseCase getUsageQuotasUseCase;
	private final GenerateRecipeAiPort aiPort;
	private final SaveRecipePort saveRecipePort;
	private final LoadRecipePort loadRecipePort;
	private final EventTracker eventTracker;
	private final TransactionTemplate transactionTemplate;
	private final GetIngredientCatalogUseCase getIngredientCatalogUseCase;
	private final GetIngredientCategoriesUseCase getIngredientCategoriesUseCase;
	private final Duration retryDelay;

	RecipeGenerationService(GetUserUseCase getUserUseCase,
			GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase, GetFridgeUseCase getFridgeUseCase,
			ConsumeRecipeQuotaUseCase consumeRecipeQuotaUseCase, GetUsageQuotasUseCase getUsageQuotasUseCase,
			GenerateRecipeAiPort aiPort,
			SaveRecipePort saveRecipePort, LoadRecipePort loadRecipePort, EventTracker eventTracker,
			TransactionTemplate transactionTemplate,
			GetIngredientCatalogUseCase getIngredientCatalogUseCase,
			GetIngredientCategoriesUseCase getIngredientCategoriesUseCase,
			@Value("${remake.recipe.ai-retry-delay:1500ms}") Duration retryDelay) {
		this.getUserUseCase = getUserUseCase;
		this.getUserGenerationPreferencesUseCase = getUserGenerationPreferencesUseCase;
		this.getFridgeUseCase = getFridgeUseCase;
		this.consumeRecipeQuotaUseCase = consumeRecipeQuotaUseCase;
		this.getUsageQuotasUseCase = getUsageQuotasUseCase;
		this.aiPort = aiPort;
		this.saveRecipePort = saveRecipePort;
		this.loadRecipePort = loadRecipePort;
		this.eventTracker = eventTracker;
		this.transactionTemplate = transactionTemplate;
		this.retryDelay = retryDelay;
		this.getIngredientCatalogUseCase = getIngredientCatalogUseCase;
		this.getIngredientCategoriesUseCase = getIngredientCategoriesUseCase;
	}

	@Override
	public Recipe generate(Long userId, GenerateRecipeCommand command) {
		User user = getUserUseCase.getUser(userId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		RecipeSource mode = command.mode();
		if (mode != RecipeSource.QUICK && mode != RecipeSource.CUSTOM) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "생성 방식은 QUICK 또는 CUSTOM입니다.");
		}
		int servings = servingsOf(user, command);
		List<FridgeIngredient> fridge = getFridgeUseCase.getFridgeIngredients(userId, null, null, null);
		// 고른 줄(대표 id)을 묶음(#614)의 원본 id 전부로 펼친다. 다시 받기도 같은 원본으로 만들도록 펼친 id를 저장한다
		List<Long> chosenIds = mode == RecipeSource.CUSTOM
				? GenerationIngredients.expandGroups(fridge, command.ingredientIds())
				: List.of();
		List<FridgeIngredient> selected = GenerationIngredients.select(fridge, chosenIds);
		CustomOptions options = mode == RecipeSource.CUSTOM
				? new CustomOptions(servings, chosenIds, command.taste(), command.cookTime(),
						command.tool(), command.method(), command.cuisine(), command.allergenCodes())
				: null;
		List<AllergenCode> allergens = excludedAllergens(userId,
				mode == RecipeSource.CUSTOM ? command.allergenCodes() : List.of());
		RecipeAiRequest request = new RecipeAiRequest(mode, servings, user.recipeSupplementEnabled(),
				GenerationIngredients.toAiItems(selected), options, allergens);
		return run(userId, request, selected, false);
	}

	/**
	 * 다시 받기. 빠른 생성은 지금의 가구원 수·냉장고로, 커스텀은 저장해 둔 선택값(custom_options)으로 다시 만든다.
	 * 커스텀에서 고른 재료 중 그 사이 없어진 것은 빼고 만든다. 재료 보충 설정은 지금 값을 쓴다(설정은 이후 생성에 적용).
	 * 식단표 레시피(MEAL_PLAN)는 식단 칸 교체(API 42)로 바꾸므로 여기서는 받지 않는다.
	 */
	@Override
	public Recipe regenerate(Long userId, Long recipeId) {
		Recipe original = loadRecipePort.loadByIdAndUserId(recipeId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.RECIPE_NOT_FOUND));
		if (original.source() == RecipeSource.MEAL_PLAN) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "식단표 레시피는 식단 칸 교체로 바꿉니다.");
		}
		User user = getUserUseCase.getUser(userId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
		CustomOptions options = original.customOptions();
		List<FridgeIngredient> fridge = getFridgeUseCase.getFridgeIngredients(userId, null, null, null);
		List<FridgeIngredient> selected;
		int servings;
		List<AllergenCode> allergens;
		if (original.source() == RecipeSource.CUSTOM) {
			selected = GenerationIngredients.selectRemaining(fridge, options.ingredientIds());
			servings = options.servings();
			allergens = excludedAllergens(userId, options.allergenCodes());
		} else {
			selected = GenerationIngredients.select(fridge, List.of());
			servings = servingsOf(user, GenerateRecipeCommand.quick());
			allergens = excludedAllergens(userId, List.of());
		}
		List<String> previousTitles = Stream.concat(
				Stream.of(original.title()),
				loadRecipePort.loadRecentTitles(userId, RECENT_TITLES_LIMIT).stream())
				.filter(t -> t != null && !t.isBlank())
				.distinct()
				.limit(RECENT_TITLES_LIMIT)
				.toList();
		RecipeAiRequest request = new RecipeAiRequest(original.source(), servings, user.recipeSupplementEnabled(),
				GenerationIngredients.toAiItems(selected), options, allergens, previousTitles);
		return run(userId, request, selected, true);
	}

	/**
	 * AI에 보낼 제외 알레르기. 설정의 제외 재료(지금 값)는 빠른 생성·커스텀·다시 받기 모두 항상 넣고,
	 * 커스텀에서 고른 칩을 더한다. 중복 없이 ERD 부록 B 순서로 보낸다.
	 */
	private List<AllergenCode> excludedAllergens(Long userId, List<AllergenCode> chosen) {
		EnumSet<AllergenCode> codes = EnumSet.noneOf(AllergenCode.class);
		codes.addAll(getUserGenerationPreferencesUseCase.getPreferences(userId).excludedAllergenCodes());
		codes.addAll(chosen);
		return List.copyOf(codes);
	}

	/** 횟수 확인부터 저장까지. 생성과 다시 받기가 같이 쓴다. */
	Recipe run(Long userId, RecipeAiRequest request, List<FridgeIngredient> selected, boolean regenerated) {
		long start = System.nanoTime();
		// 이벤트 코드 값은 정의서 소문자(quick·custom, recipe)
		String mode = request.source().name().toLowerCase(Locale.ROOT);
		Screen screen = request.source() == RecipeSource.CUSTOM ? Screen.RECIPE_CUSTOM : Screen.RECIPE_CREATE;

		requireQuota(userId, screen);
		if (!request.supplementEnabled() && !GenerationIngredients.enoughWithoutSupplement(selected)) {
			trackFailure(userId, screen, mode, regenerated, ErrorCode.NO_INGREDIENTS, start);
			throw new BusinessException(ErrorCode.NO_INGREDIENTS);
		}

		Recipe draft;
		try {
			draft = generateWithRetry(userId, request);
		} catch (BusinessException e) {
			trackFailure(userId, screen, mode, regenerated, e.getErrorCode(), start);
			throw e;
		}
		// 알레르기는 AI 지시로만 가서, AI가 고른 재료를 빼면 실제로 쓴 재료가 모자랄 수 있다. 결과로 다시 센다(저장·차감 전)
		if (!request.supplementEnabled()
				&& !GenerationIngredients.usesEnoughWithoutSupplement(draft, request.fridgeIngredients())) {
			trackFailure(userId, screen, mode, regenerated, ErrorCode.NO_INGREDIENTS, start);
			throw new BusinessException(ErrorCode.NO_INGREDIENTS);
		}

		Saved result;
		try {
			result = transactionTemplate.execute(status -> new Saved(saveRecipePort.save(draft),
					consumeRecipeQuotaUseCase.consumeRecipeQuota(userId)));
		} catch (BusinessException e) {
			// 확인과 저장 사이에 다른 요청이 마지막 횟수를 썼다. 저장은 롤백됐다.
			if (e.getErrorCode() == ErrorCode.GENERATION_LIMIT_EXCEEDED) {
				trackQuotaExceeded(userId, screen);
			}
			throw e;
		}

		Set<Long> expiringIds = request.fridgeIngredients().stream()
				.filter(RecipeAiRequest.FridgeItem::expiringSoon)
				.map(RecipeAiRequest.FridgeItem::ingredientId)
				.collect(Collectors.toSet());
		Recipe saved = result.recipe();
		List<RecipeIngredient> ingredients = saved.ingredients();
		eventTracker.track(EventName.RECIPE_GENERATED, screen, Map.of(
				"recipe_id", saved.id(),
				"recipe_mode", mode,
				"is_regenerated", regenerated,
				"duration_ms", elapsedMillis(start),
				"expiring_used_count", ingredients.stream().filter(i -> expiringIds.contains(i.ingredientId())).count(),
				"shortage_count", ingredients.stream()
						.filter(i -> i.ingredientId() == null && !GeneratedRecipeValidator.isWater(i.name())).count(),
				"remaining_quota", result.quota().remaining()), EventTrackCommand.ofUser(userId));
		return saved;
	}

	private void requireQuota(Long userId, Screen screen) {
		try {
			consumeRecipeQuotaUseCase.requireRecipeQuota(userId);
		} catch (BusinessException e) {
			if (e.getErrorCode() == ErrorCode.GENERATION_LIMIT_EXCEEDED) {
				trackQuotaExceeded(userId, screen);
			}
			throw e;
		}
	}

	/** 재료 이름이 사전 이름과 정확히 같으면 그 사전 카테고리(#76, 장바구니 담기용). */
	private Optional<IngredientCategoryCode> catalogCategory(String name) {
		return getIngredientCatalogUseCase.findCatalogItemByName(name)
				.map(item -> getIngredientCategoriesUseCase.getIngredientCategory(item.categoryId()).code());
	}

	private Recipe generateWithRetry(Long userId, RecipeAiRequest request) {
		BusinessException last = null;
		for (int attempt = 1; attempt <= MAX_AI_ATTEMPTS; attempt++) {
			try {
				GeneratedRecipe generated = aiPort.generate(request);
				return GeneratedRecipeValidator.toRecipe(userId, request, generated, this::catalogCategory);
			} catch (BusinessException e) {
				if (!RETRYABLE.contains(e.getErrorCode())) {
					throw e;
				}
				last = e;
				log.info("AI 레시피 생성 실패({}회차): {}", attempt, e.getErrorCode());
				if (attempt < MAX_AI_ATTEMPTS) {
					pause();
				}
			}
		}
		throw last;
	}

	private void pause() {
		if (retryDelay.isZero()) {
			return;
		}
		try {
			Thread.sleep(retryDelay.toMillis());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
	}

	private static int servingsOf(User user, GenerateRecipeCommand command) {
		if (command.mode() == RecipeSource.QUICK) {
			Integer household = user.householdSize();
			return household == null || household < 1 ? DEFAULT_SERVINGS : household;
		}
		Integer servings = command.servings();
		if (servings == null || servings < 1 || servings > MAX_SERVINGS) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "식사 인원은 1~" + MAX_SERVINGS + "명입니다.");
		}
		return servings;
	}

	private void trackFailure(Long userId, Screen screen, String mode, boolean regenerated, ErrorCode code,
			long start) {
		eventTracker.track(EventName.RECIPE_GENERATE_FAILED, screen, Map.of(
				"recipe_mode", mode,
				"is_regenerated", regenerated,
				"error_code", code.name(),
				"duration_ms", elapsedMillis(start)), EventTrackCommand.ofUser(userId));
	}

	private void trackQuotaExceeded(Long userId, Screen screen) {
		RecipeQuota quota = getUsageQuotasUseCase.getRecipeQuota(userId);
		int limitTotal = quota.limit() + quota.bonusRemaining();
		int used = quota.used();
		eventTracker.track(EventName.QUOTA_EXCEEDED, screen, Map.of(
				"limit_feature", "recipe",
				"limit_total", limitTotal,
				"used_count", used), EventTrackCommand.ofUser(userId));
	}

	private record Saved(Recipe recipe, RecipeQuota quota) {
	}

	private static long elapsedMillis(long startNanos) {
		return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
	}
}
