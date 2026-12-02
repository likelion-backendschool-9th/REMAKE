package com.remake.mealplan.application.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Service;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.mealplan.application.port.in.MealPlanGenerationJob;
import com.remake.mealplan.application.port.in.RunMealPlanGenerationUseCase;
import com.remake.mealplan.application.port.out.GenerateMealPlanAiPort;
import com.remake.mealplan.application.port.out.GeneratedMealSlot;
import com.remake.mealplan.application.port.out.LoadMealPlanPort;
import com.remake.mealplan.application.port.out.MealPlanAiBusyException;
import com.remake.mealplan.application.port.out.LoadMealPlanSlotPort;
import com.remake.mealplan.application.port.out.MealPlanAiRequest;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlan;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealPlanStatus;
import com.remake.mealplan.domain.MealPlanTrimmer;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.StockLedger;
import com.remake.mealplan.domain.TrimResult;
import com.remake.notification.domain.MealPlanFailReason;
import com.remake.user.application.port.in.GetUserGenerationPreferencesUseCase;
import com.remake.user.domain.AllergenCode;

import lombok.extern.slf4j.Slf4j;

/**
 * 식단표 생성 서버 작업. 트랜잭션 없이 재료를 읽고 AI를 부른 뒤, 결과 저장만 MealPlanResultWriter의 한 트랜잭션에서 한다
 * (AI를 기다리는 동안 DB 연결을 잡고 있지 않게).
 *
 * <p>어떤 실패든 FAILED + 실패 알림으로 끝내고 예외를 밖으로 던지지 않는다. 실패하면 기존 식단과 횟수는 그대로다.
 * <p>AI 응답은 GeneratedMealPlanValidator, 조합 검사(MealPlanCombinationCheck, #288 F2), 제외 재료 검사(MealPlanAllergenCheck,
 * #192)로 검사하고, AI 오류(연결·시간 초과·응답 이상)면 한 번 더 부른다
 * (domain-rules "AI retries once automatically", 레시피 생성과 같은 기준).
 * 공급자 과부하·분당 한도 초과(MealPlanAiBusyException, Gemini 503·429)만은 쉬는 시간을 3·5·7·9초로 늘리다가 10초씩 쉬며 9번 더 부른다(총 10번, 쉬는 시간 합 74초).
 * 거절도 무료 한도에 요청으로 세므로(11-24 AI Studio 사용량 확인) 짧은 간격으로 몰아 부르지 않는다. 최대 간격 10초는 11-24 사용자 결정.
 * 서버 작업이라 사용자가 기다리지 않고, 11-24 실측에서 503이 잦았지만 잠시 뒤 성공했기 때문이다(문서 규칙과 다른 제안).
 * <p>작업 제한(#347, 접수 + 120초): 쉬고 나면 제한 시각에 닿는 재시도는 하지 않고 AI_TIMEOUT으로 실패한다(늦게 부른 호출은 결과가 버려지고
 * 무료 한도만 쓴다). AI 답을 받은 뒤 저장 전에도 확인한다. 제한 시각에 정확히 실패로 끝내는 것은 MealPlanGenerationJobAdapter의 타이머가 한다.
 */
@Slf4j
@Service
public class MealPlanGenerationJobService implements RunMealPlanGenerationUseCase {

	static final String NO_INGREDIENTS_CODE = "MEAL_PLAN_NO_INGREDIENTS";
	static final String UNEXPECTED_CODE = "INTERNAL_ERROR";
	private static final Set<ErrorCode> RETRYABLE = Set.of(ErrorCode.AI_UPSTREAM_ERROR, ErrorCode.AI_TIMEOUT,
			ErrorCode.AI_INVALID_RESPONSE);

	private final LoadMealPlanPort loadMealPlanPort;
	private final LoadMealPlanSlotPort loadMealPlanSlotPort;
	private final MealPlanStockReader stockReader;
	private final MealPlanIngredientCategories ingredientCategories;
	private final GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase;
	private final GenerateMealPlanAiPort generateMealPlanAiPort;
	private final MealPlanResultWriter resultWriter;
	private final MealPlanCombinationCheck combinationCheck;
	private final Clock clock;
	private final Duration retryDelay;
	private final List<Duration> busyRetryDelays;

	public MealPlanGenerationJobService(LoadMealPlanPort loadMealPlanPort, LoadMealPlanSlotPort loadMealPlanSlotPort,
			MealPlanStockReader stockReader, MealPlanIngredientCategories ingredientCategories,
			GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase,
			GenerateMealPlanAiPort generateMealPlanAiPort, MealPlanResultWriter resultWriter,
			MealPlanCombinationCheck combinationCheck, Clock clock,
			@Value("${remake.meal-plan.ai-retry-delay:1500ms}") Duration retryDelay,
			@Value("${remake.meal-plan.ai-busy-retry-delays:3s,5s,7s,9s,10s,10s,10s,10s,10s}") String busyRetryDelays) {
		this.loadMealPlanPort = loadMealPlanPort;
		this.loadMealPlanSlotPort = loadMealPlanSlotPort;
		this.stockReader = stockReader;
		this.ingredientCategories = ingredientCategories;
		this.getUserGenerationPreferencesUseCase = getUserGenerationPreferencesUseCase;
		this.generateMealPlanAiPort = generateMealPlanAiPort;
		this.resultWriter = resultWriter;
		this.combinationCheck = combinationCheck;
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
			// AI 포트·검사기가 던지는 AI_UPSTREAM_ERROR·AI_TIMEOUT·AI_INVALID_RESPONSE(재시도까지 실패)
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
		Set<MealSlotKey> keptSlots = slotsInRange.stream()
				.filter(MealPlanSlot::isCooked)
				.map(slot -> new MealSlotKey(slot.slotDate(), slot.mealType()))
				.collect(Collectors.toSet());
		// 덮어쓰기는 요청 기간 전체를 바꾼다(#78 11-24): 기간 안의 요리 안 한 칸은 성공하면 모두 지우고,
		// 그 재료는 처음부터 이번 생성이 쓸 수 있다. 재료가 모자라 못 만든 뒤쪽 날은 빈 날이 된다.
		// 덮어쓰기 없이 겹치면 접수에서 막히므로, 덮어쓰기가 아니면 이 목록은 비어 있다.
		List<Long> replacedSlotIds = slotsInRange.stream()
				.filter(slot -> !slot.isCooked())
				.map(MealPlanSlot::id)
				.toList();
		MealSchedule schedule = new MealSchedule(plan.startDate(), job.maxDays(), plan.mealTypes(), keptSlots);

		List<FridgeStock> fridge = stockReader.loadFridge(plan.userId());
		Set<Long> replaced = Set.copyOf(replacedSlotIds);
		List<MealPlanSlot> remainingSlots = futureSlots.stream()
				.filter(slot -> !replaced.contains(slot.id()))
				.toList();
		StockLedger ledger = stockReader.ledger(plan.userId(), fridge, remainingSlots, today);
		// 시작일 전에 소비기한이 끝나는 재료는 식단표 어느 날에도 쓸 수 없어 보내지 않는다(usableUntilDay가 1 미만).
		// 식약처 요리에 안 나오는 재료(콜라·과자 등)도 보내지 않는다(#288 F1).
		// 설정의 제외 재료(알레르기)는 항상 AI에 "쓰지 말 재료"로 보내고(domain-rules 공통 규칙, #201과 같은 기준),
		// 냉장고 재료에서도 빼며, 결과에 들어 있으면 형식 오류로 본다(#192 MEAL-11)
		List<AllergenCode> excludedAllergens = getUserGenerationPreferencesUseCase.getPreferences(plan.userId())
				.excludedAllergenCodes();
		List<FridgeStock> available = MealPlanAllergenCheck.forAi(combinationCheck.forAi(ledger.available().stream()
				.filter(stock -> !stock.expirationDate().isBefore(plan.startDate()))
				.toList()), AllergenIngredients.of(excludedAllergens));
		if (available.isEmpty()) {
			throw new NoIngredientsException();
		}

		MealPlanAiRequest aiRequest = new MealPlanAiRequest(plan.purpose(), plan.servings(), schedule, available,
				excludedAllergens);
		List<GeneratedMealSlot> generated = generateWithRetry(job, schedule, aiRequest).stream()
				.map(slot -> MealPlanStockReader.normalizeFridgeLinks(slot, fridge))
				.toList();
		TrimResult trim = MealPlanTrimmer.trim(schedule,
				// "못 만듦" 칸은 빠진 칸으로 넘겨 그날에서 자르기가 멈추게 한다
				generated.stream().filter(slot -> !slot.skipped()).map(GeneratedMealSlot::toPlannedSlot).toList(),
				ledger);
		if (trim.hasNoDays()) {
			throw new NoIngredientsException();
		}

		// 재료 카테고리(장바구니 담기·레시피 저장용)는 남긴 칸만 정한다(사전 조회를 줄이려고)
		List<GeneratedMealSlot> slotsToSave = ingredientCategories.resolve(
				slotsToSave(schedule, trim.generatedDays(), generated), fridge);
		// 제한 시각이 지난 뒤 온 답은 저장하지 않는다(타이머가 이미 실패 처리했거나 곧 한다)
		if (!clock.instant().isBefore(job.deadline())) {
			throw new BusinessException(ErrorCode.AI_TIMEOUT);
		}
		resultWriter.complete(job, slotsToSave, trim.generatedDays(), trim.shortages().size(), replacedSlotIds,
				fridge);
	}

	/**
	 * AI를 부르고 검사한다. 과부하면 busyRetryDelays만큼 쉬며 다시 부르고, 다른 AI 오류는 retryDelay 뒤 한 번만 다시 부른다.
	 * 더 시도할 수 없으면 마지막 오류를 던지고, 쉬고 나면 작업 제한 시각에 닿으면 AI_TIMEOUT을 던진다.
	 */
	private List<GeneratedMealSlot> generateWithRetry(MealPlanGenerationJob job, MealSchedule schedule,
			MealPlanAiRequest request) {
		Long mealPlanId = job.mealPlanId();
		AllergenIngredients allergens = AllergenIngredients.of(request.excludedAllergenCodes());
		int busyRetries = 0;
		boolean retriedOnce = false;
		for (int attempt = 1;; attempt++) {
			try {
				return MealPlanAllergenCheck.check(combinationCheck.check(
						GeneratedMealPlanValidator.validate(schedule, generateMealPlanAiPort.generate(request))),
						allergens, "mealPlanId=" + mealPlanId);
			} catch (MealPlanAiBusyException e) {
				log.info("식단표 AI 과부하({}회차) mealPlanId={}", attempt, mealPlanId);
				if (busyRetries >= busyRetryDelays.size()) {
					throw e;
				}
				pauseBeforeRetry(job, busyRetryDelays.get(busyRetries++));
			} catch (BusinessException e) {
				if (!RETRYABLE.contains(e.getErrorCode()) || retriedOnce) {
					throw e;
				}
				log.info("식단표 AI 실패({}회차) mealPlanId={} code={}", attempt, mealPlanId, e.getErrorCode());
				retriedOnce = true;
				pauseBeforeRetry(job, retryDelay);
			}
		}
	}

	/** 쉬고 나서도 작업 제한 시각 전이면 쉰다. 아니면 다시 부르지 않고 AI_TIMEOUT을 던진다. */
	private void pauseBeforeRetry(MealPlanGenerationJob job, Duration delay) {
		if (!clock.instant().plus(delay).isBefore(job.deadline())) {
			log.info("작업 제한 시각이 가까워 식단표 AI를 다시 부르지 않음 mealPlanId={}", job.mealPlanId());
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

	/** 남긴 날들에서 새로 채울 칸(날짜·끼니 순). 자르기를 통과했으므로 모두 있다. */
	private static List<GeneratedMealSlot> slotsToSave(MealSchedule schedule, int generatedDays,
			List<GeneratedMealSlot> generated) {
		Map<MealSlotKey, GeneratedMealSlot> byKey = generated.stream()
				.collect(Collectors.toMap(GeneratedMealSlot::key, Function.identity(), (first, second) -> first));
		List<GeneratedMealSlot> result = new ArrayList<>();
		for (LocalDate date : schedule.dates().subList(0, generatedDays)) {
			for (MealType mealType : schedule.mealTypesOn(date)) {
				result.add(byKey.get(new MealSlotKey(date, mealType)));
			}
		}
		return result;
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
