package com.remake.event.application.service;

import org.springframework.data.domain.Page;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.in.SearchEventsUseCase;
import com.remake.event.application.port.out.SearchEventsPort;

import lombok.RequiredArgsConstructor;

/**
 * events 원본 검색. 운영 모니터링은 이 UseCase만 호출한다.
 * 조회 포트가 같은 메서드를 상속하므로, 다른 기능이 주입하는 빈은 이 서비스다.
 */
@Service
@Primary
@RequiredArgsConstructor
@Transactional(readOnly = true)
class EventSearchService implements SearchEventsUseCase {

	private final SearchEventsPort events;

	@Override
	public Page<Row> search(String name, Long userId, String source, boolean excludeSeed, int page, int size) {
		return events.search(name, userId, source, excludeSeed, page, size);
	}
}
