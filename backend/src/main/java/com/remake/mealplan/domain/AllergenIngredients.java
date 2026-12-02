package com.remake.mealplan.domain;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import com.remake.user.domain.AllergenCode;

/**
 * 설정의 제외 재료(알레르기)를 재료 이름으로 알아보는 표(#192 MEAL-11). 식단표 생성(38)·칸 교체(42)가 쓴다.
 * <ul>
 * <li>재료 이름에서 공백을 지우고, 그 알레르기의 예외 이름(굴비·땅콩버터 등)을 지운 뒤, 남은 이름에 표의 말이 하나라도 들어 있으면
 * 그 알레르기 재료로 본다</li>
 * <li>원재료와 성분이 분명한 흔한 가공품까지 넣는다(마요네즈 → 난류, 간장 → 대두·밀 등). 모르는 쪽은 막는 쪽으로 둔다</li>
 * <li>어패류(SHELLFISH)는 식약처 알레르기 표시 기준의 조개류(굴·전복·홍합 포함)로 본다. 해물·해산물은 무엇이 들었는지 몰라
 * 갑각류·새우·게·오징어·어패류에서 막는다</li>
 * <li>"게"는 짧아서 스파게티·바게트와 "잘게·얇게 썬"처럼 재료 이름에 붙는 말에도 들어 있다. 이런 말은 갑각류·게의 예외로 먼저 지운다</li>
 * <li>이름만 보므로 갈비·등심처럼 이름으로 소·돼지를 알 수 없는 재료와 첨가물(아황산류)은 다 막지 못한다</li>
 * </ul>
 * 표의 말은 서버가 정한 값이라 AI 지시문에 그대로 보내도 된다(사용자가 쓴 글이 아니다).
 */
public final class AllergenIngredients {

	private static final Map<AllergenCode, Rule> RULES = new EnumMap<>(AllergenCode.class);

	/** "게"가 들어 있지만 게가 아닌 이름. 갑각류·게가 같이 쓴다. */
	private static final List<String> NOT_CRAB = List.of("멍게", "성게", "스파게티", "바게트", "잘게", "얇게", "작게", "크게",
			"길게", "굵게", "곱게", "가늘게", "두껍게", "짧게", "넓게", "좋게", "하게");

	static {
		rule(AllergenCode.EGG, List.of("계란", "달걀", "메추리알", "오리알", "마요", "에그", "지단", "노른자", "흰자", "수란",
				"케이크", "카스텔라"), List.of("에그플랜트"));
		rule(AllergenCode.MILK, List.of("우유", "밀크", "치즈", "버터", "크림", "요거트", "요구르트", "연유", "분유", "유청",
				"라떼", "휘핑", "모짜렐라", "모차렐라", "파마산", "리코타", "마스카포네", "요플레", "마가린", "케이크", "카스텔라",
				"초코", "쵸코", "초콜릿", "초콜렛", "쵸콜릿", "누텔라", "피자", "그라탕"),
				List.of("땅콩버터", "피넛버터", "코코넛밀크", "코코넛크림", "아몬드밀크", "오트밀크", "라이스밀크", "버터헤드", "버터넛",
						"피자소스"));
		rule(AllergenCode.BUCKWHEAT, List.of("메밀", "냉면", "막국수"), List.of());
		rule(AllergenCode.PEANUT, List.of("땅콩", "피넛"), List.of());
		rule(AllergenCode.SOYBEAN, List.of("대두", "콩", "두부", "유부", "두유", "간장", "된장", "고추장", "쌈장", "청국장",
				"춘장", "짜장", "낫토", "메주", "비지", "쯔유", "서리태", "템페", "데리야끼", "데리야키"),
				List.of("땅콩", "강낭콩", "완두콩", "병아리콩", "렌틸콩", "작두콩"));
		rule(AllergenCode.WHEAT, List.of("밀", "부침가루", "튀김", "빵", "국수", "소면", "라면", "우동", "파스타",
				"스파게티", "마카로니", "만두", "수제비", "또띠아", "토르티야", "간장", "고추장", "춘장", "짜장", "카레", "쯔유",
				"돈가스", "돈까스", "어묵", "맛살", "크래미", "크래비", "크레미", "바게트", "바케트", "베이글", "크루통", "크래커",
				"비스킷", "쿠키", "과자", "케이크", "카스텔라", "와플", "크루아상", "크로와상", "피자", "핫도그", "샌드위치",
				"쿠스쿠스", "펜네", "푸실리", "라자냐", "링귀니", "페투치네", "생면", "쫄면", "냉면", "막국수", "떡볶이떡", "된장",
				"쌈장", "굴소스", "데리야끼", "데리야키", "커리", "막걸리"),
				List.of("밀크", "밀감", "밀푀유", "오트밀", "쌀국수", "곤약국수", "쌀파스타", "튀김기름", "쌀떡", "치커리", "커리잎", "피자치즈",
						"피자소스"));
		rule(AllergenCode.MACKEREL, List.of("고등어"), List.of());
		rule(AllergenCode.CRUSTACEAN, List.of("새우", "대하", "쉬림프", "크릴", "게", "크랩", "크래미", "맛살", "가재", "랍스터",
				"랍스타", "크래비", "크레미", "해물", "해산물"), plus(NOT_CRAB, "가재미"));
		rule(AllergenCode.PORK, List.of("돼지", "돈육", "삼겹", "목살", "항정", "앞다리", "뒷다리", "베이컨", "햄", "소시지",
				"소세지", "비엔나", "스팸", "족발", "순대", "돈가스", "돈까스", "제육", "차슈", "라드", "핫도그", "다짐육"),
				List.of("우삼겹", "돼지감자", "돈가스소스", "돈까스소스", "소고기다짐육", "쇠고기다짐육", "소다짐육", "닭고기다짐육",
						"닭다짐육"));
		rule(AllergenCode.SHRIMP, List.of("새우", "대하", "쉬림프", "크릴", "해물", "해산물"), List.of());
		rule(AllergenCode.SULFITE, List.of("아황산", "와인", "건포도"), List.of());
		rule(AllergenCode.PEACH, List.of("복숭아", "황도", "백도", "피치"), List.of("백도라지"));
		rule(AllergenCode.SQUID, List.of("오징어", "한치", "꼴뚜기", "진미채", "해물", "해산물"), List.of());
		rule(AllergenCode.CHICKEN, List.of("닭", "치킨", "계육"), List.of());
		rule(AllergenCode.BEEF, List.of("쇠고기", "소고기", "한우", "육우", "비프", "우삼겹", "차돌", "사태", "양지", "우둔",
				"홍두깨", "채끝", "부채살", "부챗살", "치마살", "사골", "우족", "소꼬리", "소갈비", "불고기", "육포", "다짐육"),
				List.of("돼지불고기", "닭불고기", "오리불고기", "돼지고기다짐육", "돼지다짐육", "닭고기다짐육", "닭다짐육"));
		rule(AllergenCode.OYSTER, List.of("굴", "석화"), List.of("굴비"));
		rule(AllergenCode.CRAB, List.of("게", "크랩", "크래미", "맛살", "크래비", "크레미", "해물", "해산물"), NOT_CRAB);
		rule(AllergenCode.PINE_NUT, List.of("잣"), List.of("겨잣"));
		rule(AllergenCode.SHELLFISH, List.of("조개", "바지락", "홍합", "전복", "가리비", "꼬막", "소라", "재첩", "대합", "백합",
				"동죽", "관자", "우렁", "골뱅이", "굴", "석화", "다슬기", "해물", "해산물"), List.of("굴비", "우렁쉥이"));
		if (RULES.size() != AllergenCode.values().length) {
			throw new IllegalStateException("제외 재료 코드마다 재료 이름 표가 필요합니다.");
		}
	}

	private static final AllergenIngredients NONE = new AllergenIngredients(Set.of());

	private final Set<AllergenCode> codes;

	private AllergenIngredients(Set<AllergenCode> codes) {
		this.codes = codes;
	}

	/** 회원이 고른 제외 재료 코드. 비었거나 null이면 아무것도 막지 않는다. */
	public static AllergenIngredients of(Collection<AllergenCode> codes) {
		if (codes == null || codes.isEmpty()) {
			return NONE;
		}
		return new AllergenIngredients(EnumSet.copyOf(codes));
	}

	public boolean isEmpty() {
		return codes.isEmpty();
	}

	/** 재료 이름이 고른 알레르기 재료 중 하나에 해당하는지. */
	public boolean matches(String ingredientName) {
		if (ingredientName == null || codes.isEmpty()) {
			return false;
		}
		String name = ingredientName.replaceAll("\\s+", "");
		return codes.stream().anyMatch(code -> RULES.get(code).matches(name));
	}

	/** AI 지시문에 보낼 "쓰지 말 재료 이름"(AllergenCode 순서, 중복 없음). 고른 코드가 없으면 빈 목록. */
	public List<String> names() {
		Set<String> names = new LinkedHashSet<>();
		codes.forEach(code -> names.addAll(RULES.get(code).words()));
		return List.copyOf(names);
	}

	private static void rule(AllergenCode code, List<String> words, List<String> exceptions) {
		RULES.put(code, new Rule(words, exceptions));
	}

	private static List<String> plus(List<String> base, String... more) {
		return Stream.concat(base.stream(), Stream.of(more)).toList();
	}

	/** words: 이름에 들어 있으면 해당. exceptions: 먼저 지우는 이름(말이 들어 있지만 그 알레르기 재료가 아닌 것). */
	private record Rule(List<String> words, List<String> exceptions) {

		boolean matches(String name) {
			String rest = name;
			for (String exception : exceptions) {
				rest = rest.replace(exception, " ");
			}
			String remaining = rest;
			return words.stream().anyMatch(remaining::contains);
		}
	}
}
