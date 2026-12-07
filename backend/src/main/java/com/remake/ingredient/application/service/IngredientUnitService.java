package com.remake.ingredient.application.service;

import java.util.EnumMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.application.port.out.LoadIngredientCategoryPort;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitPolicy;
import com.remake.ingredient.domain.ResolvedIngredientUnit;

import lombok.RequiredArgsConstructor;

/** 재료명으로 단위를 정한다. 사전을 읽는 일만 하고, 후보 중에 고르는 규칙은 IngredientUnitPolicy에 있다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IngredientUnitService implements ResolveIngredientUnitUseCase {

	private final LoadIngredientCatalogPort loadIngredientCatalogPort;
	private final LoadIngredientCategoryPort loadIngredientCategoryPort;

	@Override
	public IngredientUnit resolveUnit(String name, IngredientCategoryCode categoryCode) {
		return resolve(name, categoryCode).unit();
	}

	@Override
	public ResolvedIngredientUnit resolve(String name, IngredientCategoryCode categoryCode) {
		String stripped = requireName(name);
		var exact = loadIngredientCatalogPort.loadByName(stripped);
		if (exact.isPresent()) {
			return ResolvedIngredientUnit.fromCatalog(exact.get().unit());
		}
		return categoryCode == null ? ResolvedIngredientUnit.defaultUnit()
				: resolveContainedUnit(stripped, loadCategoryItems(categoryCode));
	}

	@Override
	public List<ResolvedIngredientUnit> resolveUnits(List<UnitLookup> lookups) {
		var names = lookups.stream().map(lookup -> requireName(lookup.name())).distinct().toList();
		var exact = loadIngredientCatalogPort.loadByNames(names).stream()
				.collect(Collectors.toMap(IngredientCatalogItem::name, Function.identity()));
		var byCategory = new EnumMap<IngredientCategoryCode, List<IngredientCatalogItem>>(IngredientCategoryCode.class);
		return lookups.stream().map(lookup -> {
			String name = lookup.name().strip();
			var entry = exact.get(name);
			if (entry != null) {
				return ResolvedIngredientUnit.fromCatalog(entry.unit());
			}
			return lookup.categoryCode() == null ? ResolvedIngredientUnit.defaultUnit() : resolveContainedUnit(name,
					byCategory.computeIfAbsent(lookup.categoryCode(), this::loadCategoryItems));
		}).toList();
	}

	private static String requireName(String name) {
		if (name == null || name.isBlank()) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "재료명은 필수입니다.");
		}
		return name.strip();
	}

	private List<IngredientCatalogItem> loadCategoryItems(IngredientCategoryCode categoryCode) {
		IngredientCategory category = loadIngredientCategoryPort.loadByCode(categoryCode)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND));
		return loadIngredientCatalogPort.loadByCategoryId(category.id());
	}

	// 이름에 들어 있는 같은 카테고리의 사전 이름이 있으면 그 단위(CATALOG), 없으면 기본값(DEFAULT)
	private static ResolvedIngredientUnit resolveContainedUnit(String name, List<IngredientCatalogItem> candidates) {
		return IngredientUnitPolicy.findContainedItem(name, candidates)
				.map(IngredientCatalogItem::unit)
				.map(ResolvedIngredientUnit::fromCatalog)
				.orElseGet(ResolvedIngredientUnit::defaultUnit);
	}
}
