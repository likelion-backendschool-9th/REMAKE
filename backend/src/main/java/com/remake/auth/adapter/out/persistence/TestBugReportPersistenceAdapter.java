package com.remake.auth.adapter.out.persistence;

import org.springframework.stereotype.Component;

import com.remake.auth.application.port.out.TestBugReportPort;
import com.remake.auth.domain.TestBugSeverity;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class TestBugReportPersistenceAdapter implements TestBugReportPort {

	private final TestBugReportJpaRepository repository;

	@Override
	public Saved save(Long userId, int round, TestBugSeverity severity, String pagePath, String content) {
		TestBugReportJpaEntity saved = repository.save(
				new TestBugReportJpaEntity(userId, (short) round, severity.code(), pagePath, content));
		return new Saved(saved.getId(), saved.getCreatedAt());
	}
}
