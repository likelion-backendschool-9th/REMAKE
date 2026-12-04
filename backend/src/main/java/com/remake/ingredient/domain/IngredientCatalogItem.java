package com.remake.ingredient.domain;

/**
 * 재료 사전 한 항목(기준 데이터). 서버가 재료명으로 단위·카테고리·보관 일수를 정할 때 쓴다.
 * unit은 냉장고 단위 9개 중 하나이고, shelfLifeDays가 null이면 카테고리 기본 보관 일수를 쓴다.
 * imageUrl은 사전 이름 정확히 일치할 때 쓰는 개별 식재료 이미지 경로이며, null이면 카테고리 이미지를 쓴다.
 */
public record IngredientCatalogItem(
		Long id,
		Long categoryId,
		String name,
		IngredientUnit unit,
		Integer shelfLifeDays,
		boolean commonExclusion,
		String imageUrl) {

	/** 이미지 없는 항목(카테고리 이미지를 쓴다) */
	public IngredientCatalogItem(Long id, Long categoryId, String name, IngredientUnit unit, Integer shelfLifeDays,
			boolean commonExclusion) {
		this(id, categoryId, name, unit, shelfLifeDays, commonExclusion, null);
	}

	/** 이 항목의 보관 일수. 항목 값이 없으면 카테고리 기본값 */
	public int effectiveShelfLifeDays(IngredientCategory category) {
		return shelfLifeDays != null ? shelfLifeDays : category.defaultShelfLifeDays();
	}
}
