package com.remake.auth.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 1·2차 테스트 과제(후기를 받는 단위, #441). 코드는 DB(test_satisfaction_reviews.task_key)에 그대로 저장한다.
 * 질문 코드(SatisfactionQuestion)의 앞부분(recipe_*, receipt_*, meal_*)과 같다.
 */
public enum SatisfactionTask {
	RECIPE("recipe"),
	RECEIPT("receipt"),
	MEAL("meal");

	/** 과제별 후기 글자 수 한도(2026-12-01 결정). 비워도 된다 */
	public static final int MAX_REVIEW_LENGTH = 500;

	private final String key;

	SatisfactionTask(String key) {
		this.key = key;
	}

	public String key() {
		return key;
	}

	public static Optional<SatisfactionTask> findByKey(String key) {
		return Arrays.stream(values()).filter(task -> task.key.equals(key)).findFirst();
	}
}
