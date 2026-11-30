package com.remake.receipt.application.port.out;

import java.time.Duration;
import java.util.List;
import java.util.Map;

public interface ReadReceiptTextPort {

	String read(byte[] image, Duration timeout);

	/** 사전 미매칭 상품 목록의 인덱스별 기준 재료명 후보. 판단할 수 없는 상품은 생략한다. */
	default Map<Integer, ClassifiedFood> classifyUnmatched(List<String> productNames, Duration timeout) {
		return Map.of();
	}

	record ClassifiedFood(String name, String baseName) {
	}
}
