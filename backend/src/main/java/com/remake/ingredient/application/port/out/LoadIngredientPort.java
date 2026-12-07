package com.remake.ingredient.application.port.out;

import java.util.List;
import java.util.Optional;

import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientGroupKey;
import com.remake.ingredient.domain.StorageLocation;

/** 재료 읽기. 사용자 본인의 재료만 돌려주고, 없거나 다른 사용자의 재료면 비어 있다. */
public interface LoadIngredientPort {

	Optional<Ingredient> loadByIdAndUserId(Long ingredientId, Long userId);

	/**
	 * loadByIdAndUserId와 같지만 재료 행을 잠그고 읽는다. 사용·폐기·수정·삭제처럼 읽은 값을 바탕으로 바꾸는 쓰기 트랜잭션 안에서만 부른다
	 * (읽기 전용 트랜잭션에서는 DB가 거부한다). 같은 재료의 동시 요청이 차례로 처리되고, 늦은 요청은 앞 요청이 끝난 뒤의 값을 읽는다.
	 */
	Optional<Ingredient> loadByIdAndUserIdForUpdate(Long ingredientId, Long userId);

	/** 사용자의 재료. 조건은 null이면 걸지 않고, 소비기한·id 오름차순이다. */
	List<Ingredient> loadByUserId(Long userId, StorageLocation storage, Long categoryId);

	/**
	 * 묶음 기준(#614)이 같은 사용자 재료를 모두 잠그고 id 오름차순(등록 순)으로 읽는다. 쓰기 트랜잭션 안에서만 부른다.
	 * 늘 같은 순서로 잠가서, 같은 묶음을 동시에 쓰는 요청끼리 서로 기다리다 멈추지 않는다.
	 */
	List<Ingredient> loadGroupForUpdate(IngredientGroupKey key);

	/** loadGroupForUpdate와 같은 묶음을 잠그지 않고 읽는다(상세 조회용) */
	List<Ingredient> loadGroup(IngredientGroupKey key);
}
