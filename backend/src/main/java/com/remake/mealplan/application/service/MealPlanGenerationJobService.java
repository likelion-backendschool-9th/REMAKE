package com.remake.mealplan.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Service;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.mealplan.application.port.in.MealPlanGenerationJob;
import com.remake.mealplan.application.port.in.RunMealPlanGenerationUseCase;
import com.remake.mealplan.application.port.out.LoadMealPlanPort;
import com.remake.mealplan.application.port.out.LoadMealPlanSlotPort;
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.MealStepsAiPort;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealSteps;
import com.remake.mealplan.application.port.out.MealStepsAiPort.MealStepsRequest;
import com.remake.mealplan.application.service.MealPlanComposer.Assembled;
import com.remake.mealplan.application.service.MealPlanComposer.Kit;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlan;
import com.remake.mealplan.domain.MealPlanDishSelector.KnownMeal;
import com.remake.mealplan.domain.MealPlanDishSelector.PlanResult;
import com.remake.mealplan.domain.MealPlanDishSelector.Request;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealPlanStatus;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.StockLedger;
import com.remake.notification.domain.MealPlanFailReason;
import com.remake.user.application.port.in.GetUserGenerationPreferencesUseCase;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 생성 서버 작업(#707 구조2). 트랜잭션 없이 재료를 읽고 요리를 고르고 조리법 AI를 부른 뒤, 결과 저장만
 * MealPlanResultWriter의 한 트랜잭션에서 한다(AI를 기다리는 동안 DB 연결을 잡고 있지 않게).
 * <ol>
 * <li>남길 칸(기간 안의 요리 완료 칸)과 덮어쓸 칸(기간 안의 요리 안 한 칸, #78)을 정하고, 남는 다른 칸의 배정량을 뺀 장부를 만든다</li>
 * <li>서버가 칸마다 요리·재료·양을 고른다(MealPlanDishSelector, 씨앗 = 식단표 id). 반복 비교에는 시작일 전 이틀 칸과 남길 칸을 넣는다(Q1).
 * 첫날부터 고를 요리가 없으면 AI를 부르지 않고 재료 부족으로 끝낸다</li>
 * <li>고른 칸 전체의 조리법을 AI에 한 번 묻는다. 응답에 빠진 칸(단계 없음·알레르기 양념 포함)이 있으면 그 칸만 한 번 더 묻고,
 * 그래도 빠지면 AI_INVALID_RESPONSE(Q3)</li>
 * <li>AI 양념을 장부에 붙여 칸을 조립하고 저장한다. 날은 자르지 않는다(Q5)</li>
 * </ol>
 * <p>어떤 실패든 FAILED + 실패 알림으로 끝내고 예외를 밖으로 던지지 않는다. 실패하면 기존 식단과 횟수는 그대로다.
 * <p>AI 호출마다: 공급자 과부하·분당 한도 초과(MealPlanAiBusyException, Gemini 503·429)는 쉬는 시간을 3·5·7·9초로 늘리다가
 * 10초씩 쉬며 9번 더 부른다(11-24 사용자 결정). 다른 AI 오류(연결·시간 초과·응답 이상)는 retryDelay 뒤 한 번만 다시 부른다.
 * <p>작업 제한(#347, 접수 + 120초): 쉬고 나면 제한 시각에 닿는 재시도는 하지 않고 AI_TIMEOUT으로 실패한다. AI 답을 받은 뒤 저장
 * 전에도 확인한다. 제한 시각에 정확히 실패로 끝내는 것은 MealPlanGenerationJobAdapter의 타이머가 한다.
 */
@Slf4j
@Service
public class MealPlanGenerationJobService implements RunMealPlanGenerationUseCase {

	static final String NO_INGREDIENTS_CODE = "MEAL_PLAN_NO_INGREDIENTS";
	static final String UNEXPECTED_CODE = "INTERNAL_ERROR";
	/** 반복 비교에 넣는 시작일 전 날 수(Q1). */
	static final int KNOWN_DAYS_BEFORE = 2;
	private static final Set<ErrorCode> RETRYABLE = Set.of(ErrorCode.AI_UPSTREAM_ERROR, ErrorCode.AI_TIMEOUT,
			ErrorCode.AI_INVALID_RESPONSE);

	private final LoadMealPlanPort loadMealPlanPort;
	private final LoadMealPlanSlotPort loadMealPlanSlotPort;
	private final MealPlanStockReader stockReader;
	private final GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase;
	private final MealPlanComposer composer;
	private final MealStepsAiPort stepsAiPort;
	private final MealPlanResultWriter resultWriter;
	private final Clock clock;
	private final Duration retryDelay;
	private final List<Duration> busyRetryDelays;

	public MealPlanGenerationJobService(LoadMealPlanPort loadMealPlanPort, LoadMealPlanSlotPort loadMealPlanSlotPort,
			MealPlanStockReader stockReader, GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase,
			MealPlanComposer composer, MealStepsAiPort stepsAiPort, MealPlanResultWriter resultWriter, Clock clock,
			@Value("${remake.meal-plan.ai-retry-delay:1500ms}") Duration retryDelay,
			@Value("${remake.meal-plan.ai-busy-retry-delays:3s,5s,7s,9s,10s,10s,10s,10s,10s}") String busyRetryDelays) {
		this.loadMealPlanPort = loadMealPlanPort;
		this.loadMealPlanSlotPort = loadMealPlanSlotPort;
		this.stockReader = stockReader;
		this.getUserGenerationPreferencesUseCase = getUserGenerationPreferencesUseCase;
		this.composer = composer;
		this.stepsAiPort = stepsAiPort;
		this.resultWriter = resultWriter;
		this.clock = clock;
		this.retryDelay = retryDelay;
		this.busyRetryDelays = Arrays.stream(busyRetryDelays.split(","))
				.map(value -> DurationStyle.detectAndParse(value.strip()))
				.toList();
	}

	@Override
	public void run(MealPlanGenerationJob job) {
		try {
			generate(job);
		} catch (NoIngredientsException e) {
			fail(job, MealPlanFailReason.NO_INGREDIENTS, NO_INGREDIENTS_CODE);
		} catch (BusinessException e) {
			// 조리법 AI 포트가 던지는 AI_UPSTREAM_ERROR·AI_TIMEOUT·AI_INVALID_RESPONSE(재시도까지 실패)
			log.warn("식단표 생성 실패 mealPlanId={} code={}", job.mealPlanId(), e.getErrorCode());
			fail(job, MealPlanFailReason.GENERIC, e.getErrorCode().name());
		} catch (RuntimeException e) {
			log.error("식단표 생성 중 예상하지 못한 오류 mealPlanId={}", job.mealPlanId(), e);
			fail(job, MealPlanFailReason.GENERIC, UNEXPECTED_CODE);
		}
	}

	@Override
	public void abandon(MealPlanGenerationJob job) {
		log.error("식단표 생성 작업을 시작하지 못함 mealPlanId={}", job.mealPlanId());
		fail(job, MealPlanFailReason.GENERIC, UNEXPECTED_CODE);
	}

	@Override
	public void timeOut(MealPlanGenerationJob job) {
		log.warn("식단표 생성 작업 제한 시각이 지남 mealPlanId={} deadline={}", job.mealPlanId(), job.deadline());
		fail(job, MealPlanFailReason.GENERIC, ErrorCode.AI_TIMEOUT.name());
	}

	private void generate(MealPlanGenerationJob job) {
		MealPlan plan = loadMealPlanPort.loadById(job.mealPlanId())
				.orElseThrow(() -> new IllegalStateException("식단표가 없습니다: " + job.mealPlanId()));
		if (plan.status() != MealPlanStatus.GENERATING) {
			log.warn("이미 끝난 식단표라 작업을 건너뜀 mealPlanId={} status={}", plan.id(), plan.status());
			return;
		}
		LocalDate today = LocalDate.now(clock);
		LocalDate lastRequestedDay = plan.startDate().plusDays(job.maxDays() - 1L);

		// 내 다른 식단표의 오늘 이후 칸. 새 식단표에는 아직 칸이 없다.
		List<MealPlanSlot> futureSlots = loadMealPlanSlotPort.loadUserSlotsFrom(plan.userId(), today);
		List<MealPlanSlot> slotsInRange = futureSlots.stream()
				.filter(slot -> !slot.slotDate().isBefore(plan.startDate()) && !slot.slotDate().isAfter(lastRequestedDay))
				.toList();
		List<MealPlanSlot> keptSlots = slotsInRange.stream().filter(MealPlanSlot::isCooked).toList();
		// 덮어쓰기는 요청 기간 전체를 바꾼다(#78 11-24): 기간 안의 요리 안 한 칸은 성공하면 모두 지우고,
		// 그 재료는 처음부터 이번 생성이 쓸 수 있다. 고를 요리가 없어 못 만든 뒤쪽 날은 빈 날이 된다.
		// 덮어쓰기 없이 겹치면 접수에서 막히므로, 덮어쓰기가 아니면 이 목록은 비어 있다.
		List<Long> replacedSlotIds = slotsInRange.stream()
				.filter(slot -> !slot.isCooked())
				.map(MealPlanSlot::id)
				.toList();
		MealSchedule schedule = new MealSchedule(plan.startDate(), job.maxDays(), plan.mealTypes(),
				keptSlots.stream().map(slot -> new MealSlotKey(slot.slotDate(), slot.mealType()))
						.collect(Collectors.toSet()));

		List<FridgeStock> fridge = stockReader.loadFridge(plan.userId());
		Set<Long> replaced = Set.copyOf(replacedSlotIds);
		List<MealPlanSlot> remainingSlots = futureSlots.stream()
				.filter(slot -> !replaced.contains(slot.id()))
				.toList();
		StockLedger ledger = stockReader.ledger(plan.userId(), fridge, remainingSlots, today);
		// 시작일 전에 소비기한이 끝나는 재료는 어느 칸에도 쓸 수 없다
		List<FridgeStock> usable = ledger.usableOn(plan.startDate());
		if (usable.isEmpty()) {
			throw new NoIngredientsException();
		}
		AllergenIngredients allergens = AllergenIngredients.of(
				getUserGenerationPreferencesUseCase.getPreferences(plan.userId()).excludedAllergenCodes());

		Kit kit = composer.prepare(usable);
		List<KnownMeal> known = composer.knownMeals(plan.userId(), knownSlots(plan, keptSlots));
		PlanResult picked = kit.selector().selectPlan(schedule, ledger,
				new Request(plan.purpose(), plan.servings(), allergens, known, Set.of(), plan.id()));
		// 로그에는 개수만 남긴다(재료·요리 이름 없음)
		log.info("식단표 요리 고르기 mealPlanId={} candidates={} known={} days={}/{} slots={}", plan.id(),
				kit.candidates(), known.size(), picked.days(), job.maxDays(), picked.selected().size());
		if (picked.days() == 0) {
			throw new NoIngredientsException();
		}

		Assembled assembled = new Assembled(List.of(), picked.ledger());
		if (!picked.selected().isEmpty()) {
			MealStepsRequest stepsRequest = MealPlanComposer.stepsRequest(kit, plan.purpose(), plan.servings(),
					plan.startDate(), picked.selected(), allergens, usable);
			assembled = MealPlanComposer.assemble(kit, picked.selected(), writeSteps(job, stepsRequest, allergens),
					picked.ledger(), allergens);
		}
		// 제한 시각이 지난 뒤 온 답은 저장하지 않는다(타이머가 이미 실패 처리했거나 곧 한다)
		if (!clock.instant().isBefore(job.deadline())) {
			throw new BusinessException(ErrorCode.AI_TIMEOUT);
		}
		resultWriter.complete(job, assembled.slots(), picked.days(), MealPlanComposer.shortageCount(assembled.slots()),
				replacedSlotIds, kit.cartLine());
	}

	/** 반복 비교에 넣을 칸: 시작일 전 이틀(다른 식단표)과 기간 안에 남기는 요리 완료 칸(Q1). */
	private List<MealPlanSlot> knownSlots(MealPlan plan, List<MealPlanSlot> keptSlots) {
		List<MealPlanSlot> slots = new ArrayList<>(loadMealPlanSlotPort.loadUserSlotsBetween(plan.userId(),
				plan.startDate().minusDays(KNOWN_DAYS_BEFORE), plan.startDate().minusDays(1)));
		slots.addAll(keptSlots);
		return slots;
	}

	/**
	 * 고른 칸 전체의 조리법. 빠진 칸이 있으면 그 칸만 한 번 더 묻고(Q3), 그래도 빠지면 AI_INVALID_RESPONSE.
	 */
	private Map<MealSlotKey, MealSteps> writeSteps(MealPlanGenerationJob job, MealStepsRequest request,
			AllergenIngredients allergens) {
		Map<MealSlotKey, MealSteps> steps = new HashMap<>(
				MealPlanComposer.usableSteps(request, callWithRetry(job, request), allergens));
		Set<MealSlotKey> missing = missing(request, steps);
		if (missing.isEmpty()) {
			return steps;
		}
		// 작업 제한 시각이 이미 지났으면 다시 묻지 않는다. 늦게 온 답은 저장하지 않고 무료 한도만 쓴다(#707 B3)
		if (!clock.instant().isBefore(job.deadline())) {
			log.info("작업 제한 시각이 지나 빠진 칸을 다시 묻지 않음 mealPlanId={} missing={}/{}", job.mealPlanId(),
					missing.size(), request.slots().size());
			throw new BusinessException(ErrorCode.AI_TIMEOUT);
		}
		log.info("조리법 응답에 빠진 칸을 다시 물음 mealPlanId={} missing={}/{}", job.mealPlanId(), missing.size(),
				request.slots().size());
		MealStepsRequest retry = MealPlanComposer.only(request, missing);
		steps.putAll(MealPlanComposer.usableSteps(retry, callWithRetry(job, retry), allergens));
		Set<MealSlotKey> stillMissing = missing(request, steps);
		if (!stillMissing.isEmpty()) {
			log.warn("조리법 응답에 칸이 계속 빠짐 mealPlanId={} missing={}/{}", job.mealPlanId(), stillMissing.size(),
					request.slots().size());
			throw new BusinessException(ErrorCode.AI_INVALID_RESPONSE);
		}
		return steps;
	}

	private static Set<MealSlotKey> missing(MealStepsRequest request, Map<MealSlotKey, MealSteps> steps) {
		Set<MealSlotKey> missing = new LinkedHashSet<>();
		request.slots().stream()
				.map(slot -> new MealSlotKey(slot.date(), slot.mealType()))
				.filter(key -> !steps.containsKey(key))
				.forEach(missing::add);
		return missing;
	}

	/**
	 * 조리법 AI를 부른다. 과부하면 busyRetryDelays만큼 쉬며 다시 부르고, 다른 AI 오류는 retryDelay 뒤 한 번만 다시 부른다.
	 * 더 시도할 수 없으면 마지막 오류를 던지고, 쉬고 나면 작업 제한 시각에 닿으면 AI_TIMEOUT을 던진다.
	 */
	private List<MealSteps> callWithRetry(MealPlanGenerationJob job, MealStepsRequest request) {
		Long mealPlanId = job.mealPlanId();
		int busyRetries = 0;
		boolean retriedOnce = false;
		for (int attempt = 1;; attempt++) {
			try {
				return stepsAiPort.writePlan(request);
			} catch (MealPlanAiBusyException e) {
				log.info("식단표 조리법 AI 과부하({}회차) mealPlanId={}", attempt, mealPlanId);
				if (busyRetries >= busyRetryDelays.size()) {
					throw e;
				}
				pauseBeforeRetry(job, busyRetryDelays.get(busyRetries++));
			} catch (BusinessException e) {
				if (!RETRYABLE.contains(e.getErrorCode()) || retriedOnce) {
					throw e;
				}
				log.info("식단표 조리법 AI 실패({}회차) mealPlanId={} code={}", attempt, mealPlanId, e.getErrorCode());
				retriedOnce = true;
				pauseBeforeRetry(job, retryDelay);
			}
		}
	}

	/** 쉬고 나서도 작업 제한 시각 전이면 쉰다. 아니면 다시 부르지 않고 AI_TIMEOUT을 던진다. */
	private void pauseBeforeRetry(MealPlanGenerationJob job, Duration delay) {
		if (!clock.instant().plus(delay).isBefore(job.deadline())) {
			log.info("작업 제한 시각이 가까워 식단표 조리법 AI를 다시 부르지 않음 mealPlanId={}", job.mealPlanId());
			throw new BusinessException(ErrorCode.AI_TIMEOUT);
		}
		pause(delay);
	}

	private static void pause(Duration delay) {
		if (delay.isZero()) {
			return;
		}
		try {
			Thread.sleep(delay.toMillis());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new BusinessException(ErrorCode.AI_UPSTREAM_ERROR);
		}
	}

	private void fail(MealPlanGenerationJob job, MealPlanFailReason reason, String errorCode) {
		try {
			resultWriter.fail(job, reason, errorCode);
		} catch (RuntimeException e) {
			log.error("식단표 실패 처리 중 오류 mealPlanId={}", job.mealPlanId(), e);
		}
	}

	/** 쓸 수 있는 냉장고 재료가 없거나 하루도 만들 수 없음. */
	private static final class NoIngredientsException extends RuntimeException {
		NoIngredientsException() {
			super(null, null, false, false);
		}
	}
}
