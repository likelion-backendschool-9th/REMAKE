package com.remake.subscription.application.port.out;

/**
 * 같은 회원의 구독 시작(API 59)을 한 번에 하나만 처리하는 잠금(#423).
 * 트랜잭션 안에서만 부르고, 잠금은 그 트랜잭션이 끝나면(커밋·롤백) 풀린다.
 */
public interface SubscriptionStartLockPort {

	/** 잠금을 얻으면 true. 같은 회원의 다른 시작 요청이 처리 중이면 기다리지 않고 false. */
	boolean tryLockStart(Long userId);
}
