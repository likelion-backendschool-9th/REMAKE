package com.remake.auth.adapter.out.persistence;

import com.remake.global.common.BaseCreatedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 테스트 버그 신고(#460). 넣기만 하고 고치지 않는다. */
@Entity
@Table(name = "test_bug_reports")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class TestBugReportJpaEntity extends BaseCreatedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false, updatable = false)
	private Long userId;

	@Column(name = "round", nullable = false, updatable = false)
	private short round;

	@Column(name = "severity", nullable = false, updatable = false, length = 10)
	private String severity;

	@Column(name = "page_path", nullable = false, updatable = false, length = 300)
	private String pagePath;

	@Column(name = "content", nullable = false, updatable = false, length = 500)
	private String content;

	TestBugReportJpaEntity(Long userId, short round, String severity, String pagePath, String content) {
		this.userId = userId;
		this.round = round;
		this.severity = severity;
		this.pagePath = pagePath;
		this.content = content;
	}
}
