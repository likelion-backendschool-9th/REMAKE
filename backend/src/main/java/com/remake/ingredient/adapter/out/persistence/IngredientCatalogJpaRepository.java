package com.remake.ingredient.adapter.out.persistence;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface IngredientCatalogJpaRepository extends JpaRepository<IngredientCatalogJpaEntity, Long> {

	/** 사전 전체를 이름 순서(DB 정렬 규칙)로. 캐시({@link IngredientCatalogCache})를 채울 때만 쓴다. */
	@Query("select item from IngredientCatalogJpaEntity item order by item.name")
	List<IngredientCatalogJpaEntity> findAllOrderByName();
}
