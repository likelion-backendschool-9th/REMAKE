package com.remake.monitoring.domain;

/** 운영 지표 탭. wire 값은 API 경로의 kebab-case와 같다. */
public enum MetricsTab {
	REGISTRATION("registration"),
	CONSUMPTION("consumption"),
	AI("ai"),
	MEAL_PLAN_CART("meal-plan-cart"),
	SHARED("shared"),
	RETENTION("retention"),
	COST("cost"),
	ERROR("error");

	private final String wireName;

	MetricsTab(String wireName) {
		this.wireName = wireName;
	}

	public String wireName() {
		return wireName;
	}

	public static MetricsTab fromWire(String raw) {
		if (raw == null || raw.isBlank()) {
			throw new IllegalArgumentException("tab");
		}
		for (MetricsTab tab : values()) {
			if (tab.wireName.equals(raw)) {
				return tab;
			}
		}
		throw new IllegalArgumentException(raw);
	}
}
