package com.remake.event.adapter.out.web;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.remake.event.adapter.in.web.EventController;
import com.remake.event.application.port.out.LoadClientContextPort;

/**
 * 지금 스레드의 HTTP 요청에서 클라이언트 공통 헤더를 읽는다. 프론트는 모든 API 요청에 이 헤더를 붙인다(lib/api/fetch.ts).
 * 요청 스레드가 아니면(스케줄·@Async 작업) 요청이 없어 NONE을 돌려준다.
 */
@Component
class RequestHeaderClientContextAdapter implements LoadClientContextPort {

	@Override
	public ClientContext current() {
		if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
			return ClientContext.NONE;
		}
		var request = attributes.getRequest();
		return new ClientContext(
				request.getHeader(EventController.HEADER_PLATFORM),
				request.getHeader(EventController.HEADER_APP_VERSION));
	}
}
