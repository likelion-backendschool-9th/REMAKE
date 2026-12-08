package com.remake.ingredient.application.port.in;

/**
 * 냉장고 화면의 "사용했어요/버렸어요"(API 18)와 요리 후 재료 차감(API 32, #77)이 쓴다(#614). 목록 한 줄은 같은 묶음 기준의
 * 원본 여러 개일 수 있어서, 받은 재료 id와 같은 묶음의 원본을 모두 잠그고 먼저 등록된 행부터 뺀다. 원본이 하나면 consumeIngredient와 같다.
 * 호출한 쪽의 트랜잭션에 합류하므로 요리 후 차감과 함께 성공하거나 함께 롤백된다.
 */
public interface ConsumeIngredientGroupUseCase {

	/**
	 * 다 쓴 원본 행은 지우고, 사용·폐기 기록과 버린 금액은 원본 행별로 남긴다. 하나라도 실패하면 모두 되돌린다.
	 * 결과의 remainingAmount는 묶음에 남은 양의 합, deleted는 묶음의 원본이 모두 지워졌는지, costAmount는 원본별 금액의 합(모두 가격이 없으면 null)이다.
	 * 오류는 consumeIngredient와 같고, INSUFFICIENT_QUANTITY의 details.remaining은 묶음 남은 양의 합이다.
	 * ingredient_used·ingredient_discarded 이벤트는 요청 한 번에 한 번 보낸다.
	 */
	ConsumeIngredientResult consumeIngredientGroup(ConsumeIngredientCommand command);
}
