package com.remake.notification.application.port.in;

import java.util.List;

import com.remake.ingredient.domain.ExpiringIngredient;

/**
 * 재료 등록·소비기한 변경 직후 임박 알림(#621). 매일 09:00 배치를 기다리지 않고 오늘 알림을 바로 만든다.
 * <ul>
 *   <li>부른 쪽 트랜잭션이 커밋된 뒤에 만든다. 재료 저장이 롤백되면 만들지 않는다(트랜잭션 밖에서 부르면 바로 만든다).</li>
 *   <li>재료마다 따로 저장한다. 알림을 끈 회원, 오늘 그 재료의 임박 알림이 이미 있는 재료(배치와 같은 하루 1건 고유 인덱스)는 건너뛴다.</li>
 *   <li>알림을 만들지 못해도 예외를 던지지 않는다. 재료 등록·수정 응답은 그대로 성공이다.</li>
 * </ul>
 * 대상이 임박(D-3~D-DAY)인지는 재료 쪽이 {@code ExpiryPolicy}로 판정해서 넘긴다. 지난 재료(EXPIRED)는 넘기지 않는다.
 */
public interface CreateExpirySoonNotificationUseCase {

	/**
	 * @param ingredients 방금 저장한 임박 재료
	 * @param seed        테스트 계정 냉장고 시드면 true. 알림은 만들고 notification_sent 이벤트를 is_seed=true로 남긴다
	 */
	void notifyExpirySoonAfterCommit(List<ExpiringIngredient> ingredients, boolean seed);
}
