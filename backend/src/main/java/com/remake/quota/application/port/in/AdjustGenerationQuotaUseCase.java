package com.remake.quota.application.port.in;

public interface AdjustGenerationQuotaUseCase {

	/**
	 * 운영자가 회원의 보상 생성 횟수를 늘리거나 줄인다. 사유는 필수다.
	 * 감소는 보상 잔여를 넘을 수 없고, 가까운 만료 순으로 깎는다. 반환값은 조정 뒤 보상 잔여 횟수다.
	 */
	int adjust(Long adminId, Long userId, int delta, String reason);
}
