package com.remake.receipt.domain;

import java.math.BigDecimal;
import java.util.Set;
import java.util.regex.Pattern;

/** 상품명에 명시된 포장과 내부 개수를 읽는다. 구매 수량 열과는 별개다. */
public final class ReceiptPackaging {

	private static final Set<String> WHOLE_PRODUCE = Set.of("수박", "양배추", "배추");
	private static final String LABEL = "(?:봉지|봉|팩|망|판|캔|병|통|세트|묶음)";
	private static final String COUNT = "[0-9]{1,7}";
	private static final Pattern PACKAGE_SUFFIX = Pattern.compile(
			"(?<=[^\\d\\s])(?:\\h+(?:" + COUNT + ")?|" + COUNT + ")" + LABEL + "$");
	// 괄호 안의 묶음 표기에서 낱개 수를 추정하지 않는다.
	private static final Pattern PARENTHESIZED_PACKAGE_SUFFIX = Pattern.compile(
			"\\h*\\(\\h*(?:봉지|봉|팩|망|판|세트|묶음)\\h*\\)$");
	private static final Pattern ONION_BAG_PRODUCT = Pattern.compile(
			"^(?:친환경\\h*)?복주머니\\h*양파$");
	private static final Pattern CONTENT_SUFFIX = Pattern.compile(
			"(?<![0-9.,])(" + COUNT + ")\\h*(?:구|(?:개\\h*)?입)$");

	private static final Pattern VOLUME_MULTIPACK = Pattern.compile(
			"[0-9]\\h*(?:kg|m[l1]|g|l|킬로그램|밀리리터|그램|리터|㎏|㎖|ℓ)"
					+ "(?<suffix>\\h*(?:(?!\\*\\h*$)[x×*][\\h\\S]*|묶음(?:\\h*\\([\\h0-9?]*\\))?))$",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern MULTIPACK_COUNT = Pattern.compile(
			"^(?:[x×*]\\h*(" + COUNT + ")\\h*(?:개입|입|개|캔|병|팩|EA|P)?|묶음\\h*\\(\\h*(" + COUNT + ")\\h*\\))$",
			Pattern.CASE_INSENSITIVE);

	private ReceiptPackaging() {
	}

	public static String baseName(String name) {
		var multipack = VOLUME_MULTIPACK.matcher(name);
		if (multipack.find()) {
			return name.substring(0, multipack.start("suffix"));
		}
		// 괄호 포장을 먼저 떼야 끝의 `30구(판)`도 내부 개수로 읽힌다.
		String withoutParenthesizedLabel = PARENTHESIZED_PACKAGE_SUFFIX.matcher(name).replaceFirst("");
		String withoutCount = CONTENT_SUFFIX.matcher(withoutParenthesizedLabel).replaceFirst("").stripTrailing();
		return PACKAGE_SUFFIX.matcher(withoutCount).replaceFirst("").stripTrailing();
	}

	public static boolean isWholeProduceCount(String name, String unit) {
		return "통".equals(unit) && WHOLE_PRODUCE.contains(name);
	}

	public static boolean hasPackageSuffix(String name) {
		String baseName = baseName(name);
		return ONION_BAG_PRODUCT.matcher(name).matches() || !baseName.equals(name)
				&& !(name.endsWith("통") && isWholeProduceCount(baseName, "통"));
	}

	static boolean hasVolumeMultipack(String name) {
		return VOLUME_MULTIPACK.matcher(name).find();
	}

	public static BigDecimal unitsPerPackage(String name) {
		var multipack = VOLUME_MULTIPACK.matcher(name);
		if (multipack.find()) {
			var count = MULTIPACK_COUNT.matcher(multipack.group("suffix").strip());
			return count.matches() ? positiveCount(count.group(1) != null ? count.group(1) : count.group(2)) : null;
		}
		// `대란30구(판)`처럼 괄호 포장 뒤의 경우에도 앞자리를 읽기 위해 괄호를 먼저 뗀다.
		String withoutParenthesized = PARENTHESIZED_PACKAGE_SUFFIX.matcher(name).replaceFirst("");
		var matcher = CONTENT_SUFFIX.matcher(withoutParenthesized);
		if (!matcher.find()) {
			return null;
		}
		return positiveCount(matcher.group(1));
	}

	private static BigDecimal positiveCount(String digits) {
		var count = new BigDecimal(digits);
		return count.signum() > 0 ? count : null;
	}
}
