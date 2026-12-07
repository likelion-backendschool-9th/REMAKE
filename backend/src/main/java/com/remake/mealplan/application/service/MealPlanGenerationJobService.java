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
import com.remake.mealplan.application.port.out.MealPlanJobQueuePort;
import com.remake.mealplan.domain.AllergenIngredients;
import com.remake.mealplan.domain.FridgeStock;
import com.remake.mealplan.domain.MealPlan;
import com.remake.mealplan.domain.MealPlanCoreIngredients;
import com.remake.mealplan.domain.MealPlanMainAssignment;
import com.remake.mealplan.domain.MealPlanMainPortion;
import com.remake.mealplan.domain.MealPlanPurposeAmounts;
import com.remake.mealplan.domain.MealPlanSlot;
import com.remake.mealplan.domain.MealPlanStatus;
import com.remake.mealplan.domain.MealPlanTrimmer;
import com.remake.mealplan.domain.MealPurpose;
import com.remake.mealplan.domain.MealSchedule;
import com.remake.mealplan.domain.MealSlotKey;
import com.remake.mealplan.domain.MealType;
import com.remake.mealplan.domain.PlannedSlot;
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
 * <p>짧은 식단표 다시 만들기(12-02 사용자 결정, #511): 재고(장부)가 모자라 잘린 결과가 최대 일수의 절반 미만이면 한 번 더 만들어
 * 더 긴 쪽을 저장한다. 일수가 주는 것은 대부분 AI가 레시피에 재료를 재고보다 많이 써서이고(12-01 실측 14번 중 13번),
 * 같은 조건에서도 2~5일로 갈려 다시 만들면 길어질 때가 많다. 차감은 그대로 1회다.
 * AI가 직접 "못 만듦"으로 보내 짧아진 경우는 재료가 정말 모자란 것이라 다시 만들지 않는다.
 * 다시 만들기는 선택 단계라 처음 결과를 잃지 않게 한다: 재시도 없이 짧은 호출(최대 35초, GenerateMealPlanAiPort.generateOnce)
 * 한 번만 하고, 제한 시각까지 shortRetryMinRemaining(40초) 이상 남았을 때만 시작한다. 대기열에 기다리는 작업이 있으면
 * 다른 회원 작업이 120초에 걸리지 않게 하지 않는다. 다시 만들기가 어떤 예외로 실패해도 처음 결과를 쓴다.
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
	private final MealPlanJobQueuePort jobQueuePort;
	private final MealPlanResultWriter resultWriter;
	private final MealPlanCombinationCheck combinationCheck;
	private final MealPlanReferenceRecipeFinder referenceRecipeFinder;
	private final Clock clock;
	private final Duration retryDelay;
	private final List<Duration> busyRetryDelays;
	private final Duration shortRetryMinRemaining;

	/**
	 * @param shortRetryMinRemaining 짧은 식단표 다시 만들기를 시작할 때 제한 시각까지 남아 있어야 하는 시간.
	 *                               generateOnce 호출 한 번의 최대 시간(연결 5초 + 읽기 30초, GeminiMealPlanClientConfig)에
	 *                               검사·저장 여유 5초를 더한 40초다. 호출 제한을 바꾸면 같이 바꾼다
	 */
	public MealPlanGenerationJobService(LoadMealPlanPort loadMealPlanPort, LoadMealPlanSlotPort loadMealPlanSlotPort,
			MealPlanStockReader stockReader, MealPlanIngredientCategories ingredientCategories,
			GetUserGenerationPreferencesUseCase getUserGenerationPreferencesUseCase,
			GenerateMealPlanAiPort generateMealPlanAiPort, MealPlanJobQueuePort jobQueuePort,
			MealPlanResultWriter resultWriter, MealPlanCombinationCheck combinationCheck,
			MealPlanReferenceRecipeFinder referenceRecipeFinder, Clock clock,
			@Value("${remake.meal-plan.ai-retry-delay:1500ms}") Duration retryDelay,
			@Value("${remake.meal-plan.ai-busy-retry-delays:3s,5s,7s,9s,10s,10s,10s,10s,10s}") String busyRetryDelays,
			@Value("${remake.meal-plan.short-retry-min-remaining:40s}") Duration shortRetryMinRemaining) {
		this.loadMealPlanPort = loadMealPlanPort;
		this.loadMealPlanSlotPort = loadMealPlanSlotPort;
		this.stockReader = stockReader;
		this.ingredientCategories = ingredientCategories;
		this.getUserGenerationPreferencesUseCase = getUserGenerationPreferencesUseCase;
		this.generateMealPlanAiPort = generateMealPlanAiPort;
		this.jobQueuePort = jobQueuePort;
		this.resultWriter = resultWriter;
		this.combinationCheck = combinationCheck;
		this.referenceRecipeFinder = referenceRecipeFinder;
		this.clock = clock;
		this.retryDelay = retryDelay;
		this.busyRetryDelays = Arrays.stream(busyRetryDelays.split(","))
				.map(value -> DurationStyle.detectAndParse(value.strip()))
				.toList();
		this.shortRetryMinRemaining = shortRetryMinRemaining;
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

		// 칸마다 주재료를 서버가 정한다(D4). 다시 부를 때도 같은 배정을 쓴다. 로그에는 칸·날 수만 남긴다(재료 이름 없음)
		MealPlanMainAssignment.Result mainAssignment = MealPlanMainAssignment.assign(schedule, available,
				plan.servings());
		log.info("식단표 주재료 배정 mealPlanId={} slots={} days={}/{}", plan.id(), mainAssignment.slots().size(),
				mainAssignment.days(), job.maxDays());
		// 참고 레시피(#576): 공개 공유 레시피 가운데 냉장고 재료와 겹치는 것. 다시 부를 때도 같은 목록을 쓴다
		MealPlanAiRequest aiRequest = new MealPlanAiRequest(plan.purpose(), plan.servings(), schedule, available,
				excludedAllergens, List.of(), List.of(),
				referenceRecipeFinder.find(available, AllergenIngredients.of(excludedAllergens), plan.id()),
				mainAssignment);
		TrimmedPlan chosen = trim(schedule, generateWithRetry(job, schedule, aiRequest), fridge, ledger,
				plan.servings(), job.mealPlanId(), mainAssignment, plan.purpose());
		if (shouldRetryShort(job, chosen)) {
			chosen = longerAfterShortRetry(job, schedule, aiRequest, fridge, ledger, chosen);
		}
		List<GeneratedMealSlot> generated = chosen.generated();
		TrimResult trim = chosen.trim();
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
	 * 냉장고 연결을 고치고 끼니 기준(주재료 n인분·재료 3가지)을 못 지킨 칸을 "못 만듦"으로 바꾼 뒤(skipIncompleteSlots), 재고로
	 * 만들 수 있는 날까지 자른다. 장부는 바뀌지 않는다. 처음 결과와 다시 만든 결과에 똑같이 써서, 양을 줄이거나 재료 하나로 길게
	 * 만든 결과가 더 긴 쪽으로 뽑히지 않게 한다.
	 * <p>
	 * 냉장고 연결을 고친 뒤 서버가 정한 주재료 줄이 배정량보다 많으면 배정량으로 줄인다(D4, MealPlanMainAssignment.Result.limitMain).
	 * 시제품에서 AI가 배정량보다 조금 더 써서(두부 0.6 → 0.7모) 같은 주재료를 받은 다음 칸이 모자랐다.
	 */
	private static TrimmedPlan trim(MealSchedule schedule, List<GeneratedMealSlot> checked, List<FridgeStock> fridge,
			StockLedger ledger, int servings, Long mealPlanId, MealPlanMainAssignment.Result mainAssignment,
			MealPurpose purpose) {
		Map<Long, FridgeStock> fridgeById = fridge.stream()
				.collect(Collectors.toMap(FridgeStock::ingredientId, Function.identity(), (first, second) -> first));
		List<GeneratedMealSlot> normalized = checked.stream()
				.map(slot -> MealPlanStockReader.normalizeFridgeLinks(slot, fridge, servings))
				.map(slot -> slot.withIngredients(mainAssignment.limitMain(slot.key(), slot.ingredients(), fridgeById)))
				// 목적별 양(D7): 가벼운 식단은 쌀 줄을 1인분 0.3컵으로
				.map(slot -> slot.withIngredients(MealPlanPurposeAmounts.limit(purpose, servings, slot.ingredients())))
				.toList();
		List<GeneratedMealSlot> generated = skipIncompleteSlots(normalized, fridge, servings, mealPlanId);
		TrimResult trim = MealPlanTrimmer.trim(schedule,
				// "못 만듦" 칸은 빠진 칸으로 넘겨 그날에서 자르기가 멈추게 한다
				generated.stream().filter(slot -> !slot.skipped()).map(GeneratedMealSlot::toPlannedSlot).toList(),
				ledger);
		if (trim.stop() != TrimResult.Stop.COMPLETE) {
			// 일수가 왜 줄었는지 운영·실측에서 알 수 있게 남긴다(재료 이름 대신 냉장고 id, StockLedger.explainDay)
			log.info("식단표 자르기 멈춤 mealPlanId={} days={} stop={} detail={}", mealPlanId, trim.generatedDays(),
					trim.stop(), trim.stopDetail());
		}
		return new TrimmedPlan(withReservedIngredients(generated, trim), trim,
				stoppedByServerCheck(schedule, normalized, generated, trim));
	}

	/**
	 * 서버 끼니 기준 때문에 멈췄는지: 멈춘 날에 AI는 레시피를 보냈는데 서버가 "못 만듦"으로 바꾼 칸이 있다.
	 * AI가 직접 "못 만듦"으로 보낸 칸만 있으면 재료가 정말 모자란 것이라 아니다.
	 */
	private static boolean stoppedByServerCheck(MealSchedule schedule, List<GeneratedMealSlot> before,
			List<GeneratedMealSlot> after, TrimResult trim) {
		if (trim.stop() != TrimResult.Stop.SKIPPED_BY_AI) {
			return false;
		}
		LocalDate stopDate = schedule.startDate().plusDays(trim.generatedDays());
		for (int i = 0; i < before.size(); i++) {
			if (before.get(i).date().equals(stopDate) && !before.get(i).skipped() && after.get(i).skipped()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 남긴 칸의 재료를 장부가 실제로 배정한 줄로 바꾼다(같은 이름 다른 냉장고 줄로 넘긴 경우, StockLedger). 그래야 저장된 레시피가
	 * 남은 양이 있는 줄을 가리켜 다음 생성의 배정량 계산이 맞다(요리 완료 차감은 저장된 id가 아니라 이름으로 기한 빠른 줄을 고른다).
	 * 자른 날의 칸은 저장하지 않으므로 그대로 둔다.
	 */
	private static List<GeneratedMealSlot> withReservedIngredients(List<GeneratedMealSlot> generated, TrimResult trim) {
		Map<MealSlotKey, PlannedSlot> reserved = trim.slots().stream()
				.collect(Collectors.toMap(PlannedSlot::key, Function.identity()));
		return generated.stream()
				.map(slot -> reserved.containsKey(slot.key())
						? slot.withIngredients(reserved.get(slot.key()).ingredients())
						: slot)
				.toList();
	}

	/**
	 * 짧은 식단표를 다시 만들지. 모두 맞아야 한다.
	 * <ul>
	 * <li>재고(장부)가 모자라 잘렸거나, 서버 끼니 기준(주재료 n인분·재료 3가지)으로 바꾼 칸에서 잘렸다(#556, 12-04 실측에서
	 * 15칸 중 8칸이 걸려 1일이 됐는데 다시 만들지 않았다). AI가 "못 만듦"으로 보낸 경우는 재료가 정말 모자란 것이라 다시 불러도 같다.</li>
	 * <li>만든 일수가 최대 일수의 절반 미만이다(5일이면 0~2일, 7일이면 0~3일, 0일 포함).</li>
	 * <li>접수 + 120초까지 shortRetryMinRemaining(40초) 이상 남았다. generateOnce가 최대 35초라 제한 시각 전에 끝난다.</li>
	 * <li>대기열에 기다리는 작업이 없다. 있으면 다시 만드는 시간만큼 다른 회원 작업이 늦어져 120초에 걸릴 수 있다.</li>
	 * </ul>
	 */
	private boolean shouldRetryShort(MealPlanGenerationJob job, TrimmedPlan plan) {
		TrimResult trim = plan.trim();
		return (trim.stoppedByStock() || plan.stoppedByServerCheck())
				&& trim.generatedDays() * 2 < job.maxDays()
				&& !clock.instant().plus(shortRetryMinRemaining).isAfter(job.deadline())
				&& !jobQueuePort.hasWaitingJobs();
	}

	/**
	 * 짧게 나온 식단표를 한 번 더 만들어 더 긴 쪽을 고른다. 같으면 처음 것을 쓴다.
	 * 재시도 없이 짧은 호출 한 번만 하고, 어떤 예외로 실패해도 처음 결과를 쓴다(0일이면 원래대로 재료 부족 실패).
	 */
	private TrimmedPlan longerAfterShortRetry(MealPlanGenerationJob job, MealSchedule schedule,
			MealPlanAiRequest aiRequest, List<FridgeStock> fridge, StockLedger ledger, TrimmedPlan first) {
		int firstDays = first.trim().generatedDays();
		log.info("식단표가 짧게 나와 한 번 더 만듦 mealPlanId={} days={}/{}", job.mealPlanId(), firstDays, job.maxDays());
		try {
			TrimmedPlan second = trim(schedule,
					check(schedule, aiRequest, generateMealPlanAiPort.generateOnce(aiRequest), job.mealPlanId()), fridge,
					ledger, aiRequest.servings(), job.mealPlanId(), aiRequest.mainAssignment(), aiRequest.purpose());
			int secondDays = second.trim().generatedDays();
			log.info("식단표 다시 만들기 결과 mealPlanId={} days={}→{}", job.mealPlanId(), firstDays, secondDays);
			return secondDays > firstDays ? second : first;
		} catch (BusinessException e) {
			log.info("식단표 다시 만들기 실패, 처음 결과를 씀 mealPlanId={} code={}", job.mealPlanId(), e.getErrorCode());
			return first;
		} catch (RuntimeException e) {
			// 선택 단계라 예상하지 못한 오류에도 이미 만든 처음 결과를 지킨다
			log.warn("식단표 다시 만들기 중 예상하지 못한 오류, 처음 결과를 씀 mealPlanId={}", job.mealPlanId(), e);
			return first;
		}
	}

	/** AI 응답(냉장고 연결을 고친 것)과 그 자르기 결과, 서버 끼니 기준 때문에 멈췄는지. */
	private record TrimmedPlan(List<GeneratedMealSlot> generated, TrimResult trim, boolean stoppedByServerCheck) {
	}

	/**
	 * 끼니 기준을 못 지킨 칸은 "못 만듦"으로 바꿔 그날에서 자르기가 멈추게 한다(#556). 재고가 모자라면 양을 줄이지 않고 일수를
	 * 줄이는 규칙(#78)과 같다. AI에 기준을 지시해도 어긴 칸을 막는 안전장치다.
	 * <ul>
	 * <li>주재료가 n인분에 못 미침(MealPlanMainPortion.meets)</li>
	 * <li>양념·물과 쌀·면·빵을 빼고 재료가 3가지보다 적음(MealPlanCoreIngredients.meets, 12-04 사용자 결정, 아침 포함)</li>
	 * </ul>
	 */
	static List<GeneratedMealSlot> skipIncompleteSlots(List<GeneratedMealSlot> slots, List<FridgeStock> fridge,
			int servings, Long mealPlanId) {
		Map<Long, FridgeStock> fridgeById = fridge.stream()
				.collect(Collectors.toMap(FridgeStock::ingredientId, Function.identity(), (first, second) -> first));
		List<String> thin = new ArrayList<>();
		List<String> few = new ArrayList<>();
		List<GeneratedMealSlot> result = new ArrayList<>(slots.size());
		for (GeneratedMealSlot slot : slots) {
			if (slot.skipped()) {
				result.add(slot);
				continue;
			}
			boolean mainOk = MealPlanMainPortion.meets(slot.ingredients(), fridgeById, servings);
			boolean countOk = MealPlanCoreIngredients.meets(slot.ingredients(), fridgeById);
			if (!mainOk) {
				thin.add(slot.date() + " " + slot.mealType());
			}
			if (!countOk) {
				few.add(slot.date() + " " + slot.mealType());
			}
			result.add(mainOk && countOk ? slot : GeneratedMealSlot.skipped(slot.date(), slot.mealType()));
		}
		// 자르기 로그에는 AI가 보낸 "못 만듦" 칸과 똑같이 빠진 끼니로 보이므로 어느 칸인지 남긴다
		if (!thin.isEmpty()) {
			log.info("주재료가 인분보다 적은 칸을 못 만든 칸으로 봄 mealPlanId={} slots={} servings={} at={}", mealPlanId,
					thin.size(), servings, thin);
		}
		if (!few.isEmpty()) {
			log.info("재료가 {}가지보다 적은 칸을 못 만든 칸으로 봄 mealPlanId={} slots={} at={}", MealPlanCoreIngredients.MIN,
					mealPlanId, few.size(), few);
		}
		return result;
	}

	/**
	 * AI를 부르고 검사한다. 과부하면 busyRetryDelays만큼 쉬며 다시 부르고, 다른 AI 오류는 retryDelay 뒤 한 번만 다시 부른다.
	 * 더 시도할 수 없으면 마지막 오류를 던지고, 쉬고 나면 작업 제한 시각에 닿으면 AI_TIMEOUT을 던진다.
	 */
	private List<GeneratedMealSlot> generateWithRetry(MealPlanGenerationJob job, MealSchedule schedule,
			MealPlanAiRequest request) {
		Long mealPlanId = job.mealPlanId();
		int busyRetries = 0;
		boolean retriedOnce = false;
		for (int attempt = 1;; attempt++) {
			try {
				return check(schedule, request, generateMealPlanAiPort.generate(request), mealPlanId);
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

	/** AI 응답을 형식·조합·제외 재료 순으로 검사한다. 걸리면 AI_INVALID_RESPONSE를 던진다. */
	private List<GeneratedMealSlot> check(MealSchedule schedule, MealPlanAiRequest request,
			List<GeneratedMealSlot> slots, Long mealPlanId) {
		return MealPlanAllergenCheck.check(combinationCheck.check(GeneratedMealPlanValidator.validate(schedule, slots)),
				AllergenIngredients.of(request.excludedAllergenCodes()), "mealPlanId=" + mealPlanId);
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
