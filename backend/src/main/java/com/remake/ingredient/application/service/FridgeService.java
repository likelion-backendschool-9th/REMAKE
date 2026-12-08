package com.remake.ingredient.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCategoryPort;
import com.remake.ingredient.application.port.out.LoadIngredientPort;
import com.remake.ingredient.domain.ExpiryStatus;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.FridgeIngredientGroup;
import com.remake.ingredient.domain.FridgeSummary;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientGroupKey;
import com.remake.ingredient.domain.StorageLocation;

import lombok.RequiredArgsConstructor;

/**
 * 냉장고 화면 조회. 오늘 날짜는 주입된 Clock으로만 구하고, 상태는 ExpiryPolicy 한 곳에서 판정해
 * 요약 수치와 목록 상태가 어긋나지 않게 한다.
 */
@Service
@RequiredArgsConstructor
public class FridgeService implements GetFridgeUseCase {

	private final LoadIngredientPort loadIngredientPort;
	private final LoadIngredientCategoryPort loadIngredientCategoryPort;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public List<FridgeIngredient> getFridgeIngredients(Long userId, ExpiryStatus status, StorageLocation storage,
			IngredientCategoryCode categoryCode) {
		List<IngredientCategory> categories = loadIngredientCategoryPort.loadAll();
		Long categoryId = null;
		if (categoryCode != null) {
			categoryId = categories.stream().filter(c -> c.code() == categoryCode).map(IngredientCategory::id)
					.findFirst()
					.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND));
		}
		Map<Long, IngredientCategory> categoriesById = categories.stream()
				.collect(Collectors.toMap(IngredientCategory::id, Function.identity(), (a, b) -> a));

		LocalDate today = LocalDate.now(clock);
		return loadIngredientPort.loadByUserId(userId, storage, categoryId).stream()
				.map(ingredient -> FridgeIngredient.of(ingredient, categoriesById.get(ingredient.categoryId()), today))
				// 상태는 오늘 날짜로 계산하는 값이라 DB가 아니라 여기서 거른다. 목록은 페이징이 없어 한 번에 거르면 된다.
				.filter(item -> status == null || item.status() == status)
				.toList();
	}

	@Override
	@Transactional(readOnly = true)
	public List<FridgeIngredientGroup> getFridgeIngredientGroups(Long userId, ExpiryStatus status,
			StorageLocation storage, IngredientCategoryCode categoryCode) {
		// 묶음 안의 원본은 소비기한이 같아 상태도 같으므로, 상태로 거른 뒤 묶어도 묶음이 쪼개지지 않는다.
		return FridgeIngredientGroup.groupAll(getFridgeIngredients(userId, status, storage, categoryCode));
	}

	@Override
	@Transactional(readOnly = true)
	public FridgeSummary getFridgeSummary(Long userId) {
		// 목록과 같은 묶음 기준으로 세야 "임박 N개"와 목록 줄 수가 맞는다(#614).
		List<LocalDate> expirationDates = loadIngredientPort.loadByUserId(userId, null, null).stream()
				.map(IngredientGroupKey::of)
				.distinct()
				.map(IngredientGroupKey::expirationDate)
				.toList();
		return FridgeSummary.of(expirationDates, LocalDate.now(clock));
	}
}
