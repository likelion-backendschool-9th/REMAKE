package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.remake.mealplan.domain.MealPlanDishScore.Facts;
import com.remake.mealplan.domain.MealPlanDishScore.Profile;

class MealPlanDishScoreTest {

	private static final LocalDate DAY = LocalDate.of(2026, 3, 4);

	private static Facts facts(int vegetables, int proteins, int minutes, MealType mealType, int fridgeUsed,
			double urgency, int newBuys, double repetition, int saveCount) {
		return new Facts(vegetables, proteins, minutes, mealType, fridgeUsed, urgency, newBuys, repetition, saveCount);
	}

	@Test
	void 균형은_재고_점수와_반복_감점만_본다() {
		// F 2/4 + U 0.5 − B 1/3 − 2 × R 0.5
		double score = MealPlanDishScore.score(MealPurpose.BALANCED,
				facts(3, 2, 10, MealType.LUNCH, 2, 0.5, 1, 0.5, 0));

		assertThat(score).isCloseTo(0.5 + 0.5 - 1 / 3.0 - 1, within(1e-9));
	}

	@Test
	void 목적마다_계수가_바뀌고_기호는_0에서_1로_자른다() {
		Facts f = facts(5, 3, 0, MealType.BREAKFAST, 6, 0, 5, 2, 0);

		// V·P·T·F·B·R 모두 최대값 1
		assertThat(MealPlanDishScore.score(MealPurpose.DIET, f)).isCloseTo(2 + 1 - 1 - 2, within(1e-9));
		assertThat(MealPlanDishScore.score(MealPurpose.HIGH_PROTEIN, f)).isCloseTo(2 + 1 - 1 - 2, within(1e-9));
		assertThat(MealPlanDishScore.score(MealPurpose.SIMPLE, f)).isCloseTo(2 + 1 - 1 - 2, within(1e-9));
		assertThat(MealPlanDishScore.score(MealPurpose.SAVING, f)).isCloseTo(3 - 3 - 2, within(1e-9));
	}

	@Test
	void 단백질은_한_가지면_절반이고_간편_시간은_끼니마다_기준이_다르다() {
		assertThat(MealPlanDishScore.score(MealPurpose.HIGH_PROTEIN, facts(0, 1, 0, MealType.LUNCH, 0, 0, 0, 0, 0)))
				.isCloseTo(1, within(1e-9));
		// 아침 15분 기준 → 15분이면 T = 0, 점심 20분 기준 → 10분이면 T = 0.5
		assertThat(MealPlanDishScore.score(MealPurpose.SIMPLE, facts(0, 0, 15, MealType.BREAKFAST, 0, 0, 0, 0, 0)))
				.isCloseTo(0, within(1e-9));
		assertThat(MealPlanDishScore.score(MealPurpose.SIMPLE, facts(0, 0, 10, MealType.DINNER, 0, 0, 0, 0, 0)))
				.isCloseTo(1, within(1e-9));
	}

	@Test
	void 공유_레시피_가점은_저장_수_10에서_0점5로_찬다() {
		assertThat(MealPlanDishScore.score(MealPurpose.BALANCED, facts(0, 0, 10, MealType.LUNCH, 0, 0, 0, 0, 4)))
				.isCloseTo(0.2, within(1e-9));
		assertThat(MealPlanDishScore.score(MealPurpose.BALANCED, facts(0, 0, 10, MealType.LUNCH, 0, 0, 0, 0, 300)))
				.isCloseTo(0.5, within(1e-9));
	}

	@Test
	void 기한_임박은_오늘_1에서_4일_뒤_0까지_내려간다() {
		assertThat(MealPlanDishScore.urgency(DAY, DAY)).isEqualTo(1);
		assertThat(MealPlanDishScore.urgency(DAY.plusDays(1), DAY)).isEqualTo(0.75);
		assertThat(MealPlanDishScore.urgency(DAY.plusDays(3), DAY)).isEqualTo(0.25);
		assertThat(MealPlanDishScore.urgency(DAY.plusDays(9), DAY)).isZero();
	}

	@Test
	void 끼니_사이_가중은_앞뒤가_같고_7칸부터_0이다() {
		long lunch = MealPlanDishScore.slotOrder(DAY, MealType.LUNCH);
		long yesterdayLunch = MealPlanDishScore.slotOrder(DAY.minusDays(1), MealType.LUNCH);
		long tomorrowBreakfast = MealPlanDishScore.slotOrder(DAY.plusDays(1), MealType.BREAKFAST);

		assertThat(MealPlanDishScore.gapWeight((int) (lunch - yesterdayLunch))).isEqualTo(1);
		assertThat(MealPlanDishScore.gapWeight((int) (lunch - tomorrowBreakfast))).isEqualTo(0.5);
		assertThat(MealPlanDishScore.gapWeight(0)).isZero();
		assertThat(MealPlanDishScore.gapWeight(7)).isZero();
	}

	@Test
	void 비슷함은_묶음_유형_주된_재료의_몫을_더한다() {
		Profile tunaMayo = new Profile("참치마요덮밥", "R01", Set.of("참치캔", "마요네즈"));

		assertThat(MealPlanDishScore.similarity(tunaMayo, new Profile("제육덮밥", "R01", Set.of("돼지고기"))))
				.isCloseTo(0.6, within(1e-9));
		assertThat(MealPlanDishScore.similarity(tunaMayo, new Profile("참치김치찌개", "S01", Set.of("참치캔", "김치"))))
				.isCloseTo(0.4, within(1e-9));
		assertThat(MealPlanDishScore.similarity(tunaMayo, new Profile("김치볶음밥", "R03", Set.of("김치"))))
				.isCloseTo(0.2, within(1e-9));
		// 요리 목록에서 못 찾은 옛 레시피는 주된 재료만 본다
		assertThat(MealPlanDishScore.similarity(tunaMayo, new Profile("옛 레시피", null, Set.of("마요네즈"))))
				.isCloseTo(0.4, within(1e-9));
	}

	@Test
	void 같은_요리는_이름이_같거나_유형과_주된_재료가_모두_같다() {
		Profile catalog = new Profile("두부조림", "M03", Set.of("두부"));

		assertThat(MealPlanDishScore.sameDish(catalog, new Profile(" 두부조림 ", null, Set.of()))).isTrue();
		assertThat(MealPlanDishScore.sameDish(catalog, new Profile("매콤 두부조림", "M03", Set.of("두부")))).isTrue();
		assertThat(MealPlanDishScore.sameDish(catalog, new Profile("두부감자조림", "M03", Set.of("두부", "감자"))))
				.isFalse();
		assertThat(MealPlanDishScore.sameDish(new Profile("된장찌개", "S01", Set.of()),
				new Profile("고추장찌개", "S01", Set.of()))).isFalse();
	}

	@Test
	void 유형을_모르는_공유_레시피끼리는_묶음_유형_부분을_가운데_값으로_본다() {
		Profile salmon = new Profile("연어 포케", "X99", Set.of("연어"));
		Profile chicken = new Profile("닭가슴살 부리또", "X99", Set.of("닭가슴살"));

		assertThat(MealPlanDishScore.similarity(salmon, chicken)).isCloseTo(0.3, within(1e-9));
		assertThat(MealPlanDishScore.similarity(salmon, new Profile("연어덮밥", "X99", Set.of("연어"))))
				.isCloseTo(0.7, within(1e-9));
		// 요리 목록 요리와는 묶음 글자가 달라 그 부분이 0
		assertThat(MealPlanDishScore.similarity(salmon, new Profile("제육덮밥", "R01", Set.of("돼지고기")))).isZero();
		// 주된 재료까지 같은 X99 두 개는 같은 요리로 거름
		assertThat(MealPlanDishScore.sameDish(salmon, new Profile("연어 샐러드볼", "X99", Set.of("연어")))).isTrue();
	}
}
