package com.remake.ingredient.adapter.out.persistence;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * ingredient_volume_weights 테이블(재료별 g/ml, #610). 기준 데이터라 BaseCreatedEntity·BaseTimeEntity를 상속하지 않는다.
 * 테이블과 값은 Flyway(V48__create_ingredient_volume_weights.sql)가 넣고, JPA는 validate로 모양만 검사한다.
 */
@Entity
@Table(name = "ingredient_volume_weights")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class IngredientVolumeWeightJpaEntity {

	@Id
	private Long catalogId;

	@Column(nullable = false, precision = 5, scale = 3)
	private BigDecimal gramsPerMl;

	@Column(nullable = false, length = 500)
	private String source;
}
