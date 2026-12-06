package com.remake.monitoring.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 지표 비율·차이·달성 여부. 분모가 0이면 비율은 null이다. */
public final class MetricValue {

	public static final BigDecimal TWO = new BigDecimal("2");
	public static final BigDecimal DROP_HIGH = new BigDecimal("0.7");

	private static final int SCALE = 4;

	private MetricValue() {
	}

	public static BigDecimal rate(long numerator, long denominator) {
		if (denominator == 0) {
			return null;
		}
		return rate(BigDecimal.valueOf(numerator), BigDecimal.valueOf(denominator));
	}

	public static BigDecimal rate(BigDecimal numerator, BigDecimal denominator) {
		if (numerator == null || denominator == null || denominator.signum() == 0) {
			return null;
		}
		return scale(numerator.divide(denominator, SCALE + 4, RoundingMode.HALF_UP));
	}

	public static BigDecimal scale(BigDecimal value) {
		if (value == null) {
			return null;
		}
		BigDecimal scaled = value.setScale(SCALE, RoundingMode.HALF_UP);
		if (scaled.signum() == 0) {
			return BigDecimal.ZERO;
		}
		return scaled.stripTrailingZeros();
	}

	public static BigDecimal money(BigDecimal amount) {
		if (amount == null) {
			return BigDecimal.ZERO;
		}
		return amount.setScale(0, RoundingMode.HALF_UP);
	}

	public static BigDecimal diff(BigDecimal current, BigDecimal previous) {
		if (current == null || previous == null) {
			return null;
		}
		return scale(current.subtract(previous));
	}

	/** target이 없으면 null. lowerIsBetter면 value가 target 이하일 때 달성이다. */
	public static Boolean achieved(BigDecimal value, BigDecimal target, boolean lowerIsBetter) {
		if (value == null || target == null) {
			return null;
		}
		int compared = value.compareTo(target);
		return lowerIsBetter ? compared <= 0 : compared >= 0;
	}

	public static BigDecimal average(BigDecimal sum, int count) {
		if (count <= 0 || sum == null) {
			return null;
		}
		return sum.divide(BigDecimal.valueOf(count), SCALE + 4, RoundingMode.HALF_UP);
	}
}
