package com.remake.auth.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * 1·2차 테스트 만족도 질문 12개(#441). 코드는 DB(test_satisfaction_scores.question_code)에 그대로 저장한다.
 * 질문 문구와 척도(1~5) 설명은 화면이 가진다. 서버는 코드와 점수 범위만 검사한다.
 */
public enum SatisfactionQuestion {
	RECEIPT_READ("receipt_read"),
	RECEIPT_AMOUNT("receipt_amount"),
	RECEIPT_FIX("receipt_fix"),
	RECEIPT_FRIDGE("receipt_fridge"),
	RECIPE_START("recipe_start"),
	RECIPE_FRIDGE("recipe_fridge"),
	RECIPE_STEPS("recipe_steps"),
	RECIPE_WAIT("recipe_wait"),
	MEAL_SETUP("meal_setup"),
	MEAL_NOTICE("meal_notice"),
	MEAL_FIT("meal_fit"),
	MEAL_OPEN("meal_open");

	public static final int MIN_SCORE = 1;
	public static final int MAX_SCORE = 5;

	private final String code;

	SatisfactionQuestion(String code) {
		this.code = code;
	}

	public String code() {
		return code;
	}

	public static Optional<SatisfactionQuestion> findByCode(String code) {
		return Arrays.stream(values()).filter(question -> question.code.equals(code)).findFirst();
	}
}
