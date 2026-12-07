package com.remake.ingredient.application.port.in;

import java.util.List;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.ResolvedIngredientUnit;

/**
 * 재료명으로 단위를 정한다. 재료 직접 추가·수정과 영수증 등록이 이 UseCase를 쓴다.
 * 장바구니 이동은 #89에서 장바구니 담당 유리(@ureeStar)가 2026-11-24 결정한 수량 보존 예외를 적용한다.
 * 기존 단위를 유지하고 계량 단위만 ml로 환산하며, 결정 근거와 냉장고 영향 확인 요청은 #145에 기록한다.
 * 사용자는 단위를 고르지 않고 서버가 정한다.
 */
public interface ResolveIngredientUnitUseCase {

	/**
	 * 순서는 (1) 사전 이름과 정확히 같으면 그 단위, (2) 재료명 안에 들어 있는 같은 카테고리의 사전 이름 중 가장 긴 것의 단위,
	 * (3) 그래도 없으면 EA이다. categoryCode가 null이면 2번을 건너뛴다. 이름이 비어 있으면 INVALID_INPUT이다.
	 */
	IngredientUnit resolveUnit(String name, IngredientCategoryCode categoryCode);

	/**
	 * resolveUnit과 같은 규칙으로 단위를 정하고, 그 단위를 사전에서 찾았는지(CATALOG) 찾지 못해 기본값으로 정했는지(DEFAULT)도
	 * 함께 돌려준다(#642). 사전에 없어 기본값으로 정한 재료만 사용자가 단위를 고를 수 있다(#588 결정). 단위를 고르는 것은 처음 넣을 때뿐이라
	 * 단위 조회(API 14)와 재료 추가(API 15)가 쓰고, 영수증 스캔·등록이 쓸 기준이다(#642 후속). 재료 수정(API 16)은 쓰지 않는다.
	 */
	ResolvedIngredientUnit resolve(String name, IngredientCategoryCode categoryCode);

	/** 여러 재료의 단위와 출처를 같은 정책으로 결정하고 입력 순서대로 반환한다. */
	List<ResolvedIngredientUnit> resolveUnits(List<UnitLookup> lookups);

	record UnitLookup(String name, IngredientCategoryCode categoryCode) { }
}
