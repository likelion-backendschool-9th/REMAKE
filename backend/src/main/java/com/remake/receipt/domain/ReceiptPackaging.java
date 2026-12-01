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
	private static final Pattern CONTENT_SUFFIX = Pattern.compile(
			"(?<![0-9.,])(" + COUNT + ")\\h*(?:구|(?:개\\h*)?입)$");

	private ReceiptPackaging() {
	}

	public static String baseName(String name) {
		String withoutCount = CONTENT_SUFFIX.matcher(name).replaceFirst("").stripTrailing();
		return PACKAGE_SUFFIX.matcher(withoutCount).replaceFirst("").stripTrailing();
	}

	public static boolean isWholeProduceCount(String name, String unit) {
		return "통".equals(unit) && WHOLE_PRODUCE.contains(name);
	}

	public static boolean hasPackageSuffix(String name) {
		String baseName = baseName(name);
		return !baseName.equals(name)
				&& !(name.endsWith("통") && isWholeProduceCount(baseName, "통"));
	}

	public static BigDecimal unitsPerPackage(String name) {
		var matcher = CONTENT_SUFFIX.matcher(name);
		if (!matcher.find()) {
			return null;
		}
		var count = new BigDecimal(matcher.group(1));
		return count.signum() > 0 ? count : null;
	}
}
