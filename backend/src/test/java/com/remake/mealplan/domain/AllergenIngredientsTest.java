package com.remake.mealplan.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.remake.user.domain.AllergenCode;

class AllergenIngredientsTest {

	private static AllergenIngredients of(AllergenCode... codes) {
		return AllergenIngredients.of(List.of(codes));
	}

	@Test
	void 고른_코드가_없으면_아무것도_막지_않는다() {
		assertThat(AllergenIngredients.of(List.of()).matches("계란")).isFalse();
		assertThat(AllergenIngredients.of(null).isEmpty()).isTrue();
		assertThat(AllergenIngredients.of(List.of()).names()).isEmpty();
	}

	@Test
	void 원재료와_흔한_가공품을_이름으로_알아본다() {
		assertThat(of(AllergenCode.EGG).matches("메추리알 장조림")).isTrue();
		assertThat(of(AllergenCode.EGG).matches("마요네즈")).isTrue();
		assertThat(of(AllergenCode.MILK).matches("모짜렐라 치즈")).isTrue();
		assertThat(of(AllergenCode.SOYBEAN).matches("진간장")).isTrue();
		assertThat(of(AllergenCode.SOYBEAN).matches("콩나물")).isTrue();
		assertThat(of(AllergenCode.WHEAT).matches("진간장")).isTrue();
		assertThat(of(AllergenCode.WHEAT).matches("부침가루")).isTrue();
		assertThat(of(AllergenCode.OYSTER).matches("굴소스")).isTrue();
		assertThat(of(AllergenCode.SHRIMP).matches("새우젓")).isTrue();
		assertThat(of(AllergenCode.CHICKEN).matches("닭가슴살")).isTrue();
		assertThat(of(AllergenCode.SHELLFISH).matches("바지락")).isTrue();
		assertThat(of(AllergenCode.EGG).matches("수란")).isTrue();
		assertThat(of(AllergenCode.MILK).matches("요플레")).isTrue();
		assertThat(of(AllergenCode.SOYBEAN).matches("서리태")).isTrue();
		assertThat(of(AllergenCode.SOYBEAN).matches("데리야끼소스")).isTrue();
		assertThat(of(AllergenCode.WHEAT).matches("바게트")).isTrue();
		assertThat(of(AllergenCode.WHEAT).matches("된장")).isTrue();
		assertThat(of(AllergenCode.WHEAT).matches("쿠스쿠스")).isTrue();
		assertThat(of(AllergenCode.CRAB).matches("크래비")).isTrue();
		assertThat(of(AllergenCode.SQUID).matches("진미채")).isTrue();
		assertThat(of(AllergenCode.SHELLFISH).matches("해물육수")).isTrue();
		assertThat(of(AllergenCode.BEEF).matches("불고기")).isTrue();
	}

	@Test
	void 무엇인지_이름만으로_모르는_고기는_소고기와_돼지고기_둘_다_막는다() {
		assertThat(of(AllergenCode.BEEF).matches("다짐육")).isTrue();
		assertThat(of(AllergenCode.PORK).matches("다짐육")).isTrue();
		assertThat(of(AllergenCode.PORK).matches("소고기 다짐육")).isFalse();
		assertThat(of(AllergenCode.BEEF).matches("돼지고기 다짐육")).isFalse();
		assertThat(of(AllergenCode.BEEF).matches("돼지불고기")).isFalse();
	}

	@Test
	void 이름의_공백은_무시한다() {
		assertThat(of(AllergenCode.PORK).matches("돼지 고기")).isTrue();
		assertThat(of(AllergenCode.EGG).matches(" 달 걀 ")).isTrue();
	}

	@Test
	void 말이_들어_있지만_그_알레르기_재료가_아닌_이름은_통과한다() {
		assertThat(of(AllergenCode.OYSTER).matches("굴비")).isFalse();
		assertThat(of(AllergenCode.MILK).matches("땅콩버터")).isFalse();
		assertThat(of(AllergenCode.CRAB).matches("멍게")).isFalse();
		assertThat(of(AllergenCode.PORK).matches("우삼겹")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("쌀국수")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("밀크티")).isFalse();
		assertThat(of(AllergenCode.SOYBEAN).matches("완두콩")).isFalse();
		assertThat(of(AllergenCode.SOYBEAN).matches("땅콩")).isFalse();
		// 리뷰(PR #502)에서 찾은 것: 한 글자 말이 다른 재료 이름에 들어 있는 경우
		assertThat(of(AllergenCode.CRUSTACEAN, AllergenCode.CRAB).matches("스파게티면")).isFalse();
		assertThat(of(AllergenCode.CRUSTACEAN, AllergenCode.CRAB).matches("바게트")).isFalse();
		assertThat(of(AllergenCode.CRAB).matches("잘게 다진 새우젓")).isFalse();
		assertThat(of(AllergenCode.PINE_NUT).matches("겨잣가루")).isFalse();
		assertThat(of(AllergenCode.PORK).matches("돼지감자가루")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("곤약국수")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("쌀파스타면")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("튀김기름")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("오트밀")).isFalse();
		// 재료 이름에 붙는 손질 말(얇게·곱게·~하게)과 그 밖에 찾은 것
		assertThat(of(AllergenCode.CRAB).matches("얇게 썬 양파")).isFalse();
		assertThat(of(AllergenCode.CRAB).matches("납작하게 썬 애호박")).isFalse();
		assertThat(of(AllergenCode.PORK).matches("돈가스소스")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("치커리")).isFalse();
		assertThat(of(AllergenCode.WHEAT).matches("피자치즈")).isFalse();
		assertThat(of(AllergenCode.MILK).matches("아몬드밀크")).isFalse();
		assertThat(of(AllergenCode.SHELLFISH).matches("우렁쉥이")).isFalse();
	}

	@Test
	void 예외_이름을_지운_뒤에도_말이_남으면_막는다() {
		assertThat(of(AllergenCode.OYSTER).matches("굴비와 생굴")).isTrue();
		assertThat(of(AllergenCode.BEEF).matches("우삼겹")).isTrue();
		assertThat(of(AllergenCode.PEANUT).matches("땅콩버터")).isTrue();
		assertThat(of(AllergenCode.CRAB).matches("잘게 다진 게살")).isTrue();
		assertThat(of(AllergenCode.CRAB).matches("게살 스파게티")).isTrue();
	}

	@Test
	void 고르지_않은_알레르기_재료는_통과한다() {
		assertThat(of(AllergenCode.EGG).matches("대파")).isFalse();
		assertThat(of(AllergenCode.EGG).matches("간장")).isFalse();
	}

	@Test
	void 모든_코드에_재료_이름이_있다() {
		Arrays.stream(AllergenCode.values())
				.forEach(code -> assertThat(of(code).names()).as(code.name()).isNotEmpty());
	}

	@Test
	void 지시문에_보낼_이름은_코드_순서이고_중복이_없다() {
		// 갑각류와 새우는 새우·대하 등이 겹친다. 고른 순서와 관계없이 AllergenCode 순서(갑각류 먼저)
		List<String> names = of(AllergenCode.SHRIMP, AllergenCode.CRUSTACEAN).names();

		assertThat(names).doesNotHaveDuplicates().startsWith("새우", "대하", "쉬림프", "크릴", "게");
	}
}
