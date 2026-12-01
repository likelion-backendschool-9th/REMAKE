package com.remake.receipt.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ReceiptIngredientAliasesTest {

	@ParameterizedTest
	@CsvSource({
			"농심 오징어짬뽕124g*, 라면",
			"농심 오징어짬뽕, 라면",
			"△카스후레쉬캔355ml*6, 맥주",
			"카스 프레시 병 500mL, 맥주",
			"카스후레쉬캔355m1*6, 맥주",
			"MB2호주냉장등심, 소고기",
			"MB3+ 호주산 냉동 채끝등심, 소고기"
	})
	void 제조사_제품명이나_축종_근거가_확실할_때_연결한다(String product, String expected) {
		assertThat(ReceiptIngredientAliases.resolve(product)).isEqualTo(expected);
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"오징어짬뽕", "농심 오징어짬뽕컵", "농심 오징어짬뽕 용기", "카스 0.0",
			"카스 후레쉬 컵", "호주냉장등심", "MB2호주돼지등심"
	})
	void 제품군이나_축종을_추측하지_않는다(String product) {
		assertThat(ReceiptIngredientAliases.resolve(product)).isNull();
	}
}
