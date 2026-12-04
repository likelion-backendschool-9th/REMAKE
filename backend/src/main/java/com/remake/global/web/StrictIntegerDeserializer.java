package com.remake.global.web;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * JSON 정수만 받는 Integer 변환기. Jackson은 기본으로 2.5를 2로 잘라 넣고 "3"도 3으로 바꿔서,
 * @Min·@Max 검증을 통과한 채 잘린 값이 저장된다. 이 변환기를 붙인 필드는 소수·문자열이면 읽기 실패로
 * 400 INVALID_INPUT이 된다(#192 AUTH-21·33). JSON null은 이 변환기를 거치지 않고 null이 된다.
 * 사용: {@code @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer householdSize}
 */
public class StrictIntegerDeserializer extends ValueDeserializer<Integer> {

	@Override
	public Integer deserialize(JsonParser parser, DeserializationContext context) {
		if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
			return context.reportInputMismatch(Integer.class, "정수로 입력해 주세요.");
		}
		return parser.getIntValue();
	}
}
