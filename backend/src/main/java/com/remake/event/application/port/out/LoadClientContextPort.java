package com.remake.event.application.port.out;

/**
 * 지금 처리 중인 HTTP 요청의 클라이언트 공통 헤더(X-Client-Platform·X-App-Version).
 * 서버 이벤트(SERVER)가 같은 요청의 플랫폼·앱 버전을 남기는 데 쓴다(#196, COM-15).
 */
public interface LoadClientContextPort {

	/** 요청 밖(스케줄·비동기 작업)이면 두 값 모두 null */
	ClientContext current();

	/** 헤더 원문. 저장 전에 EventCommonFields로 정리한다 */
	record ClientContext(String platform, String appVersion) {

		public static final ClientContext NONE = new ClientContext(null, null);
	}
}
