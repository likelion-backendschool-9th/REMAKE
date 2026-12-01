package com.remake.auth.adapter.out.persistence;

import com.remake.global.common.BaseTimeEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 만족도 과제별 후기(#441). 쓰기는 SatisfactionReviewJpaRepository의 upsert 쿼리로 하고, 이 엔티티는 읽기와 스키마 검증에 쓴다. */
@Entity
@Table(name = "test_satisfaction_reviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class SatisfactionReviewJpaEntity extends BaseTimeEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "user_id", nullable = false)
	private Long userId;

	@Column(name = "round", nullable = false)
	private short round;

	@Column(name = "task_key", nullable = false, length = 10)
	private String taskKey;

	@Column(name = "content", nullable = false, length = 500)
	private String content;
}
