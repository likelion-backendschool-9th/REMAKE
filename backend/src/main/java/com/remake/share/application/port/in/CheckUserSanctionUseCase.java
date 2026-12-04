package com.remake.share.application.port.in;

/**
 * 지금 유효한 제재가 있는지 묻는다. 제재는 {@code user_sanctions}에 종료 시각과 함께 저장하고(배치 없음),
 * 요청 시점에 종료 시각이 지나지 않았거나 종료 시각이 없는(영구) 행이 있으면 유효하다.
 * 계정 정지는 짧은 TTL 캐시(#549)를 쓰므로, 새로 걸린 뒤에는 {@link #evictAccountBanCache(Long)}로 지운다.
 */
public interface CheckUserSanctionUseCase {

	/** 공유 정지(1·2차) 중인지. */
	boolean isShareSuspended(Long userId);

	/** 계정 정지(3·4차) 중인지. */
	boolean isAccountSuspended(Long userId);

	/** 운영자가 계정 정지를 새로 건 뒤 캐시를 바로 지운다(#549). */
	void evictAccountBanCache(Long userId);
}
