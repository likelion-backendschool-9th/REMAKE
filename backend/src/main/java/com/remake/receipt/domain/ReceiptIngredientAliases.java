package com.remake.receipt.domain;

import java.util.Map;
import java.util.regex.Pattern;

public final class ReceiptIngredientAliases {

	private static final Map<String, String> NAMES = Map.ofEntries(
			Map.entry("오뚜기맛있는밥", "즉석밥"),
			Map.entry("미국산돼지삼겹살", "삼겹살"),
			Map.entry("풀무원다논그릭무가", "그릭요거트"),
			Map.entry("참송이버섯", "버섯"),
			Map.entry("크라운참크래커2번", "과자"),
			Map.entry("오리온치킨팝닭강정", "과자"),
			Map.entry("오리온썬핫스파이시", "과자"),
			Map.entry("오리온눈을감자", "과자"),
			Map.entry("삿포로(캔)", "맥주"),
			Map.entry("친환경복주머니양파", "양파"),
			Map.entry("복주머니양파", "양파"),
			Map.entry("아사히수퍼드라이생", "맥주"),
			Map.entry("생생닭곰탕OKCOOK", "즉석국"),
			Map.entry("볶은참깨", "참깨"),
			Map.entry("유정란", "달걀"),
			Map.entry("무정란", "달걀"),
			Map.entry("동원비피더스명장", "요구르트음료"));

	// 제조사에서 확인한 제품군만 연결한다. 용량과 포장 개수 표기는 유형 판정에만 무시한다.
	private static final Pattern NONGSHIM_SQUID_NOODLES = Pattern.compile(
			"^농심오징어짬뽕(?:[0-9]+(?:g|G))?[*#]?$");
	private static final Pattern CASS_FRESH_BEER = Pattern.compile(
			"^[△▲]?카스(?:후레쉬|프레시)(?:캔|병)?(?:[0-9]+m[lL1](?:[xX×*][0-9]+)?)?[*#]?$");
	// 호주산 등심이라는 표기만으로는 축종을 판정하지 않는다. AUS-MEAT 소고기 마블링 표기가 함께 필요하다.
	private static final Pattern AUSTRALIAN_BEEF_LOIN = Pattern.compile(
			"^MB[0-9]\\+?호주(?:산)?(?:냉장|냉동)?(?:채끝)?등심$");

	private ReceiptIngredientAliases() {
	}

	public static String resolve(String name) {
		// 글자 사이의 OCR 공백을 무시하되 등록한 상품명 전체가 같을 때만 연결한다.
		String compactName = name.replaceAll("\\s+", "");
		// P는 영수증의 행사 표기일 수 있다. 이후에도 전체 상품명이 일치해야 한다.
		if (compactName.startsWith("P")) {
			compactName = compactName.substring(1);
		}
		String knownName = NAMES.get(compactName);
		if (knownName != null) {
			return knownName;
		}
		if (NONGSHIM_SQUID_NOODLES.matcher(compactName).matches()) {
			return "라면";
		}
		if (CASS_FRESH_BEER.matcher(compactName).matches()) {
			return "맥주";
		}
		if (AUSTRALIAN_BEEF_LOIN.matcher(compactName).matches()) {
			return "소고기";
		}
		return null;
	}
}
