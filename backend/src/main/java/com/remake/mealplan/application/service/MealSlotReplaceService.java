package com.remake.mealplan.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.remake.cart.application.port.in.AddCartItemsUseCase;
import com.remake.cart.application.port.in.CartAdditionCommand;
import com.remake.cart.application.port.in.CleanUpMealPlanSlotCartItemsUseCase;
import com.remake.cart.domain.CartSource;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.mealplan.application.port.in.ReplaceMealSlotUseCase;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.LoadMealPlanPort;
import com.remake.mealplan.application.port.out.LoadMealPlanSlotPort;
import com.remake.mealplan.application.port.out.MealPlanSlotPort;
import com.remake.mealplan.application.port.out.MealStepsAiPort;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.service.MealPlanComposer.Kit;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlan;
import com.remake.mealplan.domain.MealPlanDishSelector.KnownMeal;
import com.remake.mealplan.domain.MealPlanDishSelector.Request;
import com.remake.mealplan.domain.MealPlanDishSelector.SlotResult;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.SlotIngredient;
import com.remake.mealplan.domain.StockLedger;
import com.remake.quota.application.port.in.ConsumeRecipeQuotaUseCase;
import com.remake.quota.application.port.in.GetUsageQuotasUseCase;
import com.remake.quota.domain.RecipeQuota;
import com.remake.recipe.application.port.in.GetRecipeIngredientsUseCase;
import com.remake.recipe.application.port.in.GetRecipeListItemsUseCase;
import com.remake.recipe.application.port.in.RecipeIngredientLine;
import com.remake.recipe.application.port.in.RecipeListItem;
import com.remake.recipe.application.port.in.SaveMealPlanRecipesUseCase;
import com.remake.recipe.domain.IngredientSummary;
import com.remake.user.application.port.in.GetUserGenerationPreferencesUseCase;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단 칸 레시피 교체(API 42, #176, #707). 서버가 생성과 같은 규칙으로 요리를 하나 다시 고르고, 조리법 AI가 그 칸의 단계·팁·양념 양을 쓴다.
 * <ol>
 * <li>내 칸인지, 지난 날짜가 아닌지(SLOT_NOT_FOUND, PAST_DATE_NOT_ALLOWED)</li>
 * <li>레시피 하루 횟수가 남았는지(GENERATION_LIMIT_EXCEEDED, quota_exceeded 이벤트). 레시피 생성·다시 받기와 같은 횟수다</li>
 * <li>장부: 다른 칸(요리 안 한 칸)이 쓰기로 한 양을 빼고, 이 칸이 쓰던 양은 돌려받는다. 칸 날짜까지 쓸 수 있는 냉장고 재료가 없으면
 * AI를 부르지 않는다(MEAL_PLAN_NO_INGREDIENTS)</li>
 * <li>요리 고르기(S4): 지금 요리는 후보에서 뺀다. 반복 비교에는 칸 날짜 앞뒤 이틀의 내 칸과 같은 식단표의 다른 칸을 넣는다(같은 이름은
 * 다른 후보가 있으면 거른다). 같은 식단표 다른 칸이 이미 사기로 한 재료는 사는 재료 종류로 다시 세지 않는다.
 * 씨앗 = 31 × 칸 id + 지금 레시피 id. 알레르기 재료는 고르기가 거른다. 고를 요리가 없으면 AI를 부르지 않는다(MEAL_PLAN_NO_INGREDIENTS)</li>
 * <li>조리법 AI(writeSlot): 응답에 그 칸이 없거나 단계가 없거나 알레르기 양념을 쓰면 AI_INVALID_RESPONSE로 본다.
 * AI 오류(연결·시간 초과·응답 이상)면 잠깐 쉬고 1회 다시 부른다(25초 × 2 + 쉬는 시간 &lt; Nginx 60초, #50)</li>
 * <li>AI 양념을 장부에 붙여 칸을 조립한다. 재료 카테고리는 고르기·양념 넣기가 넣은 값이다(K3)</li>
 * <li>한 트랜잭션에서 새 레시피 저장 → 바꾸기 전 레시피로 그 칸에서 담은 장바구니 행 정리 → 칸의 레시피 변경(요리 완료 표시 지움)
 * → 새 레시피의 부족 재료 장바구니 담기 → 하루 횟수 차감. 하나라도 실패하면 모두 되돌린다</li>
 * </ol>
 * AI 호출은 트랜잭션 밖에서 한다. 실패는 차감하지 않고 meal_slot_replace_failed 이벤트로 남긴다
 * (재료 없음, AI 실패, AI 뒤 저장 직전에 칸이 없어졌거나 자정이 지난 경우). 로그에는 재료·요리 이름을 남기지 않는다.
 * 바꾸기 전 레시피는 남긴다. 그 레시피로 그 칸에서 담은 장바구니 행은 손대지 않았으면 지우고, 수량을 고쳤거나 저장해 둔 레시피면
 * 칸 연결만 비운다(#91, CleanUpMealPlanSlotCartItemsUseCase). 같은 칸의 recipe_id만 바뀌어 ON DELETE SET NULL이 걸리지 않으므로
 * 칸을 바꾸기 전에 부른다. 새 부족 재료는 생성과 같은 기준으로 담는다(MealPlanCartItems).
 */
@Slf4j
@Service
class MealSlotReplaceService implements ReplaceMealSlotUseCase {

	private static final int MAX_AI_ATTEMPTS = 2;
	private static final Set<ErrorCode> RETRYABLE = Set.of(ErrorCode.AI_UPSTREAM_ERROR, ErrorCode.AI_TIMEOUT,
			ErrorCode.AI_INVALID_RESPONSE);
	/** 반복 비교에 넣는 칸 날짜 앞뒤 날 수(S4). */
	static final int KNOWN_DAYS_AROUND = 2;

	private final MealPlanSlotPort mealPlanSlotPort;
	private final LoadMealPlanSlotPort loadMealPlanSlotPort;
	private final LoadMealPlanPort loadMealPlanPort;
	private final MealPlanStockReader stockReader;
	private final GetRecipeListItemsUseCase getRecipeListItemsUseCase;
	private final GetRecipeIngredientsUseCase getRecipeIngredientsUseCase;
	private final GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase;
	private final ConsumeRecipeQuotaUseCase consumeRecipeQuotaUseCase;
	private final GetUsageQuotasUseCase getUsageQuotasUseCase;
	private final SaveMealPlanRecipesUseCase saveMealPlanRecipesUseCase;
	private final AddCartItemsUseCase addCartItemsUseCase;
	private final CleanUpMealPlanSlotCartItemsUseCase cleanUpMealPlanSlotCartItemsUseCase;
	private final MealPlanComposer composer;
	private final MealStepsAiPort stepsAiPort;
	private final EventTracker eventTracker;
	private final TransactionTemplate transactionTemplate;
	private final Clock clock;
	private final Duration retryDelay;

	MealSlotReplaceService(MealPlanSlotPort mealPlanSlotPort, LoadMealPlanSlotPort loadMealPlanSlotPort,
			LoadMealPlanPort loadMealPlanPort, MealPlanStockReader stockReader,
			GetRecipeListItemsUseCase getRecipeListItemsUseCase, GetRecipeIngredientsUseCase getRecipeIngredientsUseCase,
			GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase,
			ConsumeRecipeQuotaUseCase consumeRecipeQuotaUseCase, GetUsageQuotasUseCase getUsageQuotasUseCase,
			SaveMealPlanRecipesUseCase saveMealPlanRecipesUseCase, AddCartItemsUseCase addCartItemsUseCase,
			CleanUpMealPlanSlotCartItemsUseCase cleanUpMealPlanSlotCartItemsUseCase, MealPlanComposer composer,
			MealStepsAiPort stepsAiPort, EventTracker eventTracker, TransactionTemplate transactionTemplate,
			Clock clock, @Value("${remake.meal-plan.ai-retry-delay:1500ms}") Duration retryDelay) {
		this.mealPlanSlotPort = mealPlanSlotPort;
		this.loadMealPlanSlotPort = loadMealPlanSlotPort;
		this.loadMealPlanPort = loadMealPlanPort;
		this.stockReader = stockReader;
		this.getRecipeListItemsUseCase = getRecipeListItemsUseCase;
		this.getRecipeIngredientsUseCase = getRecipeIngredientsUseCase;
		this.getUserGenerationPreferencesUseCase = getUserGenerationPreferencesUseCase;
		this.consumeRecipeQuotaUseCase = consumeRecipeQuotaUseCase;
		this.getUsageQuotasUseCase = getUsageQuotasUseCase;
		this.saveMealPlanRecipesUseCase = saveMealPlanRecipesUseCase;
		this.addCartItemsUseCase = addCartItemsUseCase;
		this.cleanUpMealPlanSlotCartItemsUseCase = cleanUpMealPlanSlotCartItemsUseCase;
		this.composer = composer;
		this.stepsAiPort = stepsAiPort;
		this.eventTracker = eventTracker;
		this.transactionTemplate = transactionTemplate;
		this.clock = clock;
		this.retryDelay = retryDelay;
	}

	@Override
	public ReplacedMealSlot replace(Long userId, Long slotId) {
		long start = System.nanoTime();
		MealPlanSlot slot = mealPlanSlotPort.findByIdAndUserId(slotId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));
		LocalDate today = LocalDate.now(clock);
		if (slot.isPast(today)) {
			throw new BusinessException(ErrorCode.PAST_DATE_NOT_ALLOWED);
		}
		MealPlan plan = loadMealPlanPort.loadById(slot.mealPlanId())
				.orElseThrow(() -> new IllegalStateException("칸의 식단표가 없습니다: " + slot.mealPlanId()));
		requireQuota(userId);

		// 이 칸은 바꿀 것이라 배정 목록에서 뺀다(그 칸 레시피가 쓰던 재료를 새 레시피가 쓸 수 있다)
		List<MealPlanSlot> futureSlots = loadMealPlanSlotPort.loadUserSlotsFrom(userId, today);
		List<MealPlanSlot> otherSlots = futureSlots.stream().filter(other -> !other.id().equals(slot.id())).toList();
		List<FridgeStock> fridge = stockReader.loadFridge(userId);
		StockLedger ledger = stockReader.ledger(userId, fridge, otherSlots, today);
		// 칸 날짜 전에 소비기한이 끝나는 재료는 쓸 수 없다
		List<FridgeStock> usable = ledger.usableOn(slot.slotDate());
		if (usable.isEmpty()) {
			trackFailure(userId, ErrorCode.MEAL_PLAN_NO_INGREDIENTS, start);
			throw new BusinessException(ErrorCode.MEAL_PLAN_NO_INGREDIENTS);
		}
		// 설정의 제외 재료(알레르기, #192): 고르기가 그 재료를 쓰는 요리·냉장고 줄을 거르고, 조리법 AI에는 avoid로 보낸다
		AllergenIngredients allergens = AllergenIngredients.of(
				getUserGenerationPreferencesUseCase.getPreferences(userId).excludedAllergenCodes());

		Composed composed;
		try {
			composed = compose(userId, slot, plan, usable, ledger, allergens);
		} catch (BusinessException e) {
			trackFailure(userId, e.getErrorCode(), start);
			throw e;
		}

		Saved saved;
		try {
			saved = transactionTemplate.execute(status -> save(userId, slotId, plan.servings(), composed));
		} catch (BusinessException e) {
			// 저장은 롤백됐다. 확인과 저장 사이에 다른 요청이 마지막 횟수를 썼으면 레시피 생성(E41)과 같이 quota_exceeded만 남긴다.
			// AI를 기다리는 동안 칸이 지워졌거나(SLOT_NOT_FOUND) 자정이 지났으면(PAST_DATE_NOT_ALLOWED) AI는 불렀지만 결과를
			// 못 남긴 것이라 실패 이벤트로 센다(M10 응답 시간, M16 호출 수에서 빠지지 않게).
			if (e.getErrorCode() == ErrorCode.GENERATION_LIMIT_EXCEEDED) {
				trackQuotaExceeded(userId);
			} else {
				trackFailure(userId, e.getErrorCode(), start);
			}
			throw e;
		}

		eventTracker.track(EventName.MEAL_SLOT_REPLACED, Screen.MEAL_PLAN_CALENDAR, Map.of(
				"meal_type", slot.mealType().name().toLowerCase(Locale.ROOT),
				"date_relation", slot.slotDate().equals(today) ? "today" : "future",
				"duration_ms", elapsedMillis(start),
				"remaining_quota", saved.quota().remaining()), EventTrackCommand.ofUser(userId));

		IngredientSummary summary = IngredientSummary.of(
				composed.slot().ingredients().stream().map(SlotIngredient::name).toList());
		return new ReplacedMealSlot(slotId, saved.recipeId(), composed.slot().title(), summary.summary(),
				summary.extraCount(), saved.cartAddedCount());
	}

	/**
	 * 요리를 다시 고르고(지금 요리 빼고) 조리법을 받아 저장할 칸을 만든다. 고를 요리가 없으면 AI를 부르지 않는다.
	 *
	 * @param usable 칸 날짜까지 쓸 수 있는 냉장고 재료(이 칸을 뺀 다른 칸 배정량을 뺀 장부 기준). 조리법 AI의 pantry도 여기서 정한다(생성과 같음)
	 */
	/** 저장할 칸과 그 칸의 장바구니 줄 변환(MealPlanComposer.Kit.cartLine). */
	private record Composed(GeneratedMealSlot slot, UnaryOperator<SlotIngredient> toCart) {
	}

	private Composed compose(Long userId, MealPlanSlot slot, MealPlan plan, List<FridgeStock> usable,
			StockLedger ledger, AllergenIngredients allergens) {
		Kit kit = composer.prepare(usable);
		List<MealPlanSlot> nearby = nearbySlots(userId, slot, plan);
		List<KnownMeal> known = composer.knownMeals(userId, nearby);
		Set<String> bought = boughtNames(userId, kit,
				nearby.stream().filter(other -> other.mealPlanId().equals(plan.id())).toList());
		Request request = new Request(plan.purpose(), plan.servings(), allergens, known, bought,
				31L * slot.id() + slot.recipeId());
		String currentTitle = currentTitle(userId, slot);
		Optional<SlotResult> picked = kit.selector().selectSlot(slot.slotDate(), slot.mealType(), ledger, request,
				currentTitle);
		// 로그에는 개수만 남긴다(재료·요리 이름 없음)
		log.info("식단 칸 교체 요리 고르기 slotId={} candidates={} known={} kept={}", slot.id(), kit.candidates(),
				known.size(), picked.map(p -> p.selected().candidates()).orElse(0));
		if (picked.isEmpty()) {
			throw new BusinessException(ErrorCode.MEAL_PLAN_NO_INGREDIENTS);
		}
		SlotResult result = picked.get();
		MealStepsRequest stepsRequest = MealPlanComposer.stepsRequest(kit, plan.purpose(), plan.servings(),
				slot.slotDate(), List.of(result.selected()), allergens, usable);
		Map<MealSlotKey, MealSteps> steps = writeSteps(slot.id(), stepsRequest, allergens);
		return new Composed(
				MealPlanComposer.assemble(kit, List.of(result.selected()), steps, result.ledger(), allergens).slots()
						.getFirst(),
				kit.cartLine());
	}

	/**
	 * 반복 비교에 넣을 칸(S4): 칸 날짜 앞뒤 이틀의 내 칸(다른 식단표 포함)과 같은 식단표의 다른 칸 전부. 이 칸은 뺀다.
	 * 같은 식단표의 지난 날짜 칸도 넣는다(같은 이름 거르기는 식단표 전체가 기준).
	 */
	private List<MealPlanSlot> nearbySlots(Long userId, MealPlanSlot slot, MealPlan plan) {
		LocalDate around = slot.slotDate().minusDays(KNOWN_DAYS_AROUND);
		LocalDate aroundEnd = slot.slotDate().plusDays(KNOWN_DAYS_AROUND);
		LocalDate planEnd = plan.endDate().orElse(plan.startDate().plusDays(MealPlan.MAX_DAYS - 1L));
		LocalDate from = around.isBefore(plan.startDate()) ? around : plan.startDate();
		LocalDate to = aroundEnd.isAfter(planEnd) ? aroundEnd : planEnd;
		Map<Long, MealPlanSlot> slots = new LinkedHashMap<>();
		for (MealPlanSlot other : loadMealPlanSlotPort.loadUserSlotsBetween(userId, from, to)) {
			boolean near = !other.slotDate().isBefore(around) && !other.slotDate().isAfter(aroundEnd);
			if (!other.id().equals(slot.id()) && (near || other.mealPlanId().equals(plan.id()))) {
				slots.putIfAbsent(other.id(), other);
			}
		}
		return List.copyOf(slots.values());
	}

	/**
	 * 같은 식단표 다른 칸이 이미 사기로 한 재료의 기준 이름(냉장고와 이어지지 않고 양이 있고 물이 아닌 줄, SlotIngredient.isShortage).
	 * 고르기가 사는 재료 종류(B)에 다시 세지 않게 넘긴다.
	 */
	private Set<String> boughtNames(Long userId, Kit kit, List<MealPlanSlot> planSlots) {
		if (planSlots.isEmpty()) {
			return Set.of();
		}
		List<Long> recipeIds = planSlots.stream().map(MealPlanSlot::recipeId).distinct().toList();
		Map<Long, List<RecipeIngredientLine>> lines = getRecipeIngredientsUseCase.getIngredients(userId, recipeIds);
		return lines.values().stream()
				.flatMap(List::stream)
				.filter(line -> line.name() != null && !line.name().isBlank())
				.map(line -> new SlotIngredient(line.ingredientId(), line.name(), line.amount(), line.unit(), null))
				.filter(SlotIngredient::isShortage)
				.map(line -> kit.names().canonical(line.name()))
				.collect(Collectors.toSet());
	}

	/** 지금 칸 레시피 제목(고르기에서 뺄 요리). 레시피를 못 찾으면 null(뺄 요리 없음). */
	private String currentTitle(Long userId, MealPlanSlot slot) {
		RecipeListItem item = getRecipeListItemsUseCase.getListItems(userId, List.of(slot.recipeId()))
				.get(slot.recipeId());
		return item == null ? null : item.title();
	}

	private void requireQuota(Long userId) {
		try {
			consumeRecipeQuotaUseCase.requireRecipeQuota(userId);
		} catch (BusinessException e) {
			if (e.getErrorCode() == ErrorCode.GENERATION_LIMIT_EXCEEDED) {
				trackQuotaExceeded(userId);
			}
			throw e;
		}
	}

	/**
	 * 그 칸의 조리법. 응답에 그 칸이 없거나(어댑터), 단계가 없거나 알레르기 양념을 쓰면(MealPlanComposer.usableSteps) AI_INVALID_RESPONSE로
	 * 본다. AI 오류(연결·시간 초과·응답 이상)면 retryDelay 뒤 한 번만 다시 부른다.
	 */
	private Map<MealSlotKey, MealSteps> writeSteps(Long slotId, MealStepsRequest request,
			AllergenIngredients allergens) {
		BusinessException last = null;
		for (int attempt = 1; attempt <= MAX_AI_ATTEMPTS; attempt++) {
			try {
				Map<MealSlotKey, MealSteps> steps = MealPlanComposer.usableSteps(request,
						List.of(stepsAiPort.writeSlot(request)), allergens);
				if (!steps.isEmpty()) {
					return steps;
				}
				throw invalid("단계가 없거나 알레르기 양념을 씀");
			} catch (BusinessException e) {
				if (!RETRYABLE.contains(e.getErrorCode())) {
					throw e;
				}
				last = e;
				log.info("식단 칸 교체 AI 실패({}회차) slotId={} code={}", attempt, slotId, e.getErrorCode());
				if (attempt < MAX_AI_ATTEMPTS) {
					pause();
				}
			}
		}
		throw last;
	}

	/**
	 * 저장 직전에 칸을 잠그고 다시 읽는다. AI를 기다리는 동안 칸이 지워졌거나(삭제·덮어쓰기) 자정이 지났으면 저장하지 않는다.
	 * 잠그는 이유: 덮어쓰기 완성(MealPlanResultWriter.complete)이 이 칸을 잠그고 지우는 중이면 끝날 때까지 기다려 SLOT_NOT_FOUND로
	 * 답하고(잠그지 않으면 마지막 UPDATE가 0행이 되어 500), 같은 칸 교체 2개가 겹치면 뒤 요청이 앞 요청의 새 레시피를 읽어 그 레시피로
	 * 담은 장바구니 행을 정리하게 한다(잠그지 않으면 둘 다 옛 레시피 기준으로 정리해 앞 요청의 행이 칸에 남는다).
	 * 요리 완료(MealSlotCookService)도 칸을 잠그고 읽는다.
	 * 바꾸기 전 레시피로 담은 장바구니 행을 정리하고, 새 레시피의 부족 재료를 이 칸 출처로 담는다.
	 * 새로 넣은 행 수는 응답 cartAddedCount가 된다(화면은 1 이상일 때 토스트).
	 */
	private Saved save(Long userId, Long slotId, int servings, Composed composed) {
		GeneratedMealSlot generated = composed.slot();
		MealPlanSlot current = mealPlanSlotPort.findByIdAndUserIdForUpdate(slotId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.SLOT_NOT_FOUND));
		if (current.isPast(LocalDate.now(clock))) {
			throw new BusinessException(ErrorCode.PAST_DATE_NOT_ALLOWED);
		}
		Long previousRecipeId = current.recipeId();
		Long recipeId = saveMealPlanRecipesUseCase.saveMealPlanRecipes(userId,
				List.of(MealPlanResultWriter.toRecipeCommand(generated, servings))).getFirst();
		cleanUpMealPlanSlotCartItemsUseCase.cleanUp(userId, Map.of(slotId, previousRecipeId));
		current.replaceRecipe(recipeId);
		mealPlanSlotPort.update(current);
		List<CartAdditionCommand> shortages = MealPlanCartItems.shortages(generated, recipeId, slotId, composed.toCart());
		int cartAddedCount = shortages.isEmpty() ? 0 : addCartItemsUseCase.add(userId, CartSource.MEAL_PLAN, shortages);
		return new Saved(recipeId, consumeRecipeQuotaUseCase.consumeRecipeQuota(userId), cartAddedCount);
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

	private void trackFailure(Long userId, ErrorCode code, long start) {
		eventTracker.track(EventName.MEAL_SLOT_REPLACE_FAILED, Screen.MEAL_PLAN_CALENDAR, Map.of(
				"error_code", code.name(),
				"duration_ms", elapsedMillis(start)), EventTrackCommand.ofUser(userId));
	}

	private void trackQuotaExceeded(Long userId) {
		RecipeQuota quota = getUsageQuotasUseCase.getRecipeQuota(userId);
		eventTracker.track(EventName.QUOTA_EXCEEDED, Screen.MEAL_PLAN_CALENDAR, Map.of(
				"limit_feature", "recipe",
				"limit_total", quota.limit() + quota.bonusRemaining(),
				"used_count", quota.used()), EventTrackCommand.ofUser(userId));
	}

	/** 응답 이상. 어느 검사에서 실패했는지만 남기고 레시피 내용은 남기지 않는다. */
	private static BusinessException invalid(String reason) {
		log.warn("식단 칸 교체 AI 응답 검사 실패: {}", reason);
		return new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
	}

	private static long elapsedMillis(long startNanos) {
		return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
	}

	private record Saved(Long recipeId, RecipeQuota quota, int cartAddedCount) {
	}
}
