package com.remake.ingredient.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface IngredientCatalogJpaRepository extends JpaRepository<IngredientCatalogJpaEntity, Long> {

	@Query("select item.name from IngredientCatalogJpaEntity item order by item.name")
	List<String> findCatalogNames();

	Optional<IngredientCatalogJpaEntity> findByName(String name);

	List<IngredientCatalogJpaEntity> findByNameIn(Collection<String> names);

	List<IngredientCatalogJpaEntity> findByCategoryId(Long categoryId);
}
