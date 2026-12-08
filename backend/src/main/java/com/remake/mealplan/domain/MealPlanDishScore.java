package com.remake.mealplan.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Set;

/**
 * 식단표 후보 요리의 점수(#707, base.md 5-2~5-6). 점수 = 목적 점수 + 재고 점수 − 반복 감점 (+ 공유 레시피 가점).
 * 기호는 모두 0~1이고, 목적마다 계수만 바뀐다.
 *
 * <ul>
 * <li>V 채소 수 ÷ 3, P 단백질 재료 1가지 0.5·2가지 이상 1, T 1 − 조리 시간 ÷ 간편 기준(아침 15분, 점심·저녁 20분)</li>
 * <li>F 쓰는 냉장고 재료 수 ÷ 4, U 기한 임박(부르는 쪽이 {@link #urgency}로 1 − Π(1 − 역할 가중 × u)를 모음), B 새로 살 재료 종류 ÷ 3</li>
 * <li>R 반복: 이미 정해진 칸마다 비슷함 × 끼니 사이 가중의 합(최대 1)</li>
 * <li>공유 레시피 가점(가정 G3, 바뀔 수 있음): 0.5 × min(저장 수, 10) ÷ 10</li>
 * </ul>
 */
public final class MealPlanDishScore {

	/** 1등과 이 점수 차 안의 후보 중 같은 확률로 고른다(5-1). */
	public static final double BAND = 0.5;
	/** 공유 레시피 가점의 최댓값과, 가점이 다 차는 저장 수(가정 G3). */
	static final double SHARED_BONUS_MAX = 0.5;
	static final int SHARED_SAVE_FULL = 10;
	/** 유형을 모르는 공유 레시피의 유형 코드(SharedDishEstimator.OTHER_CODE와 같음). */
	static final String UNKNOWN_CODE = SharedDishEstimator.OTHER_CODE;
	/** X99끼리의 묶음·유형 부분 비슷함. */
	static final double UNKNOWN_TYPE_SIMILARITY = 0.3;
	/** 시간 순서로 몇 칸 떨어졌나(앞뒤 같음)별 끼니 사이 가중(5-5 표). 7칸 이상은 0. */
	private static final double[] GAP_WEIGHT = { 0, 1, 0.5, 1, 0.25, 0.25, 0.5 };

	private MealPlanDishScore() {
	}

	/** 목적별 계수(5-6). 음수는 감점. */
	public record Coefficients(double v, double p, double t, double f, double u, double b, double r) {
	}

	public static Coefficients coefficients(MealPurpose purpose) {
		return switch (purpose) {
			case BALANCED -> new Coefficients(0, 0, 0, 1, 1, -1, -2);
			case DIET -> new Coefficients(2, 0, 0, 1, 1, -1, -2);
			case HIGH_PROTEIN -> new Coefficients(0, 2, 0, 1, 1, -1, -2);
			case SIMPLE -> new Coefficients(0, 0, 2, 1, 1, -1, -2);
			case SAVING -> new Coefficients(0, 0, 0, 3, 3, -3, -2);
		};
	}

	/** 간편 기준 조리 시간(분): 아침 15, 점심·저녁 20. 간편 목적의 거르기와 T에 쓴다. */
	public static int simpleLimit(MealType mealType) {
		return mealType == MealType.BREAKFAST ? 15 : 20;
	}

	/**
	 * 후보 하나의 재료 사실.
	 *
	 * @param proteins   단백질 재료 종류 수
	 * @param fridgeUsed 냉장고에서 쓰는 재료 수(쌀·기본 양념 제외)
	 * @param urgency    U(0~1)
	 * @param newBuys    이번 식단표에서 처음 사는 곁재료 종류 수(쌀·계란·기본 양념 제외)
	 * @param repetition R(0~1)
	 * @param saveCount  공유 레시피 저장 수(요리 목록은 0)
	 */
	public record Facts(int vegetables, int proteins, int minutes, MealType mealType, int fridgeUsed, double urgency,
			int newBuys, double repetition, int saveCount) {
	}

	public static double score(MealPurpose purpose, Facts facts) {
		Coefficients k = coefficients(purpose);
		double v = Math.min(facts.vegetables(), 3) / 3.0;
		double p = facts.proteins() <= 0 ? 0 : (facts.proteins() == 1 ? 0.5 : 1);
		double t = Math.max(0, 1 - facts.minutes() / (double) simpleLimit(facts.mealType()));
		double f = Math.min(facts.fridgeUsed(), 4) / 4.0;
		double b = Math.min(facts.newBuys(), 3) / 3.0;
		double r = Math.min(facts.repetition(), 1);
		double bonus = SHARED_BONUS_MAX * Math.min(Math.max(facts.saveCount(), 0), SHARED_SAVE_FULL) / SHARED_SAVE_FULL;
		return k.v() * v + k.p() * p + k.t() * t + k.f() * f + k.u() * facts.urgency() + k.b() * b + k.r() * r + bonus;
	}

	/** 재료 하나의 기한 임박 u = 1 − d ÷ 4 (d = 재료 기한 − 칸 날짜, 4일 이상이면 0). */
	public static double urgency(LocalDate expirationDate, LocalDate slotDate) {
		long d = ChronoUnit.DAYS.between(slotDate, expirationDate);
		return Math.max(0, Math.min(1, 1 - d / 4.0));
	}

	/** 칸 순서 차이(앞뒤 같음)의 끼니 사이 가중. 같은 칸·7칸 이상은 0. */
	public static double gapWeight(int gap) {
		int g = Math.abs(gap);
		return g < GAP_WEIGHT.length ? GAP_WEIGHT[g] : 0;
	}

	/** 날짜·끼니의 시간 순서 번호(하루 세 칸). 두 칸의 차가 gapWeight의 인자다. */
	public static long slotOrder(LocalDate date, MealType mealType) {
		return date.toEpochDay() * 3 + mealType.ordinal();
	}

	/**
	 * 반복 비교에 쓰는 요리 모양.
	 *
	 * @param code 공통 유형 코드. 요리 목록에서 찾지 못한 옛 레시피는 null(주된 재료만 비교)
	 * @param main 주된 재료(필수 재료에서 쌀·기본 양념을 뺀 기준 이름)
	 */
	public record Profile(String name, String code, Set<String> main) {

		public Profile {
			main = main == null ? Set.of() : Set.copyOf(main);
		}
	}

	/**
	 * 비슷함(5-5): 같은 묶음 0.2 + 같은 유형 0.4 + 주된 재료 하나라도 겹침 0.4.
	 * 유형을 모르는 공유 레시피(X99)끼리는 묶음·유형 부분을 같음(0.6)과 다름(0)의 가운데인 0.3으로 둔다(#707 B1).
	 * X99와 요리 목록 요리는 묶음 글자가 달라 그 부분이 0이다.
	 */
	public static double similarity(Profile a, Profile b) {
		double s = 0;
		if (UNKNOWN_CODE.equals(a.code()) && UNKNOWN_CODE.equals(b.code())) {
			s += UNKNOWN_TYPE_SIMILARITY;
		} else if (a.code() != null && b.code() != null) {
			if (a.code().charAt(0) == b.code().charAt(0)) {
				s += 0.2;
			}
			if (a.code().equals(b.code())) {
				s += 0.4;
			}
		}
		if (!Collections.disjoint(a.main(), b.main())) {
			s += 0.4;
		}
		return s;
	}

	/**
	 * 같은 요리인지(반복 거르기): 이름이 같거나, 유형 코드와 주된 재료가 모두 같다(공유 레시피 ↔ 요리 목록, #707 이슈).
	 * 주된 재료가 없는 요리는 이름으로만 본다.
	 */
	public static boolean sameDish(Profile a, Profile b) {
		if (a.name().strip().equals(b.name().strip())) {
			return true;
		}
		return a.code() != null && a.code().equals(b.code()) && !a.main().isEmpty() && a.main().equals(b.main());
	}
}
