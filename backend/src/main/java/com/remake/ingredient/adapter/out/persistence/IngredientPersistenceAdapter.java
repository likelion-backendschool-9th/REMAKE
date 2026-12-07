package com.remake.ingredient.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.out.DeleteIngredientPort;
import com.remake.ingredient.application.port.out.LoadIngredientPort;
import com.remake.ingredient.application.port.out.SaveIngredientPort;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientGroupKey;
import com.remake.ingredient.domain.StorageLocation;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

/** 재료 읽기·저장·삭제 Port 구현. 엔티티를 도메인 객체로 바꿔 주고받고, 엔티티는 이 패키지 밖으로 나가지 않는다. */
@Component
@RequiredArgsConstructor
class IngredientPersistenceAdapter implements LoadIngredientPort, SaveIngredientPort, DeleteIngredientPort {

	private final IngredientJpaRepository repository;
	private final EntityManager entityManager;

	@Override
	public Optional<Ingredient> loadByIdAndUserId(Long ingredientId, Long userId) {
		return repository.findByIdAndUserId(ingredientId, userId).map(IngredientJpaEntity::toDomain);
	}

	/**
	 * 행을 잠근 뒤 DB의 지금 값으로 다시 읽는다. 같은 트랜잭션에서 이 재료를 먼저 읽어 두었으면(예: 요리 완료가 냉장고 목록·미리보기를
	 * 먼저 읽음) JPA는 잠금만 걸고 그때 읽은 엔티티를 그대로 돌려준다. 그 사이 다른 요청이 차감하고 커밋했으면 옛 값에서 빼게 되어
	 * 한 번의 차감이 사라진다(#192 AI-53·COM-52). refresh로 잠금을 잡은 뒤의 값을 쓴다.
	 */
	@Override
	public Optional<Ingredient> loadByIdAndUserIdForUpdate(Long ingredientId, Long userId) {
		return repository.findByIdAndUserIdForUpdate(ingredientId, userId)
				.map(entity -> {
					entityManager.refresh(entity);
					return entity.toDomain();
				});
	}

	@Override
	public List<Ingredient> loadByUserId(Long userId, StorageLocation storage, Long categoryId) {
		return repository.search(userId, storage, categoryId).stream()
				.map(IngredientJpaEntity::toDomain)
				.toList();
	}

	/** loadByIdAndUserIdForUpdate와 같은 이유로, 잠근 뒤 DB의 지금 값으로 다시 읽는다. */
	@Override
	public List<Ingredient> loadGroupForUpdate(IngredientGroupKey key) {
		return repository.findGroupForUpdate(key.userId(), key.name(), key.categoryId(), key.storage(), key.unit(),
				key.expirationDate()).stream()
				.map(entity -> {
					entityManager.refresh(entity);
					return entity.toDomain();
				})
				.toList();
	}

	@Override
	public List<Ingredient> loadGroup(IngredientGroupKey key) {
		return repository.findGroup(key.userId(), key.name(), key.categoryId(), key.storage(), key.unit(),
				key.expirationDate()).stream()
				.map(IngredientJpaEntity::toDomain)
				.toList();
	}

	@Override
	public Ingredient save(Ingredient ingredient) {
		if (ingredient.id() == null) {
			return repository.save(IngredientJpaEntity.from(ingredient)).toDomain();
		}
		// 이미 있는 재료는 불러와서 값을 옮긴다. 트랜잭션이 끝날 때 변경 감지로 저장된다.
		IngredientJpaEntity entity = repository.findById(ingredient.id())
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND));
		entity.apply(ingredient);
		return entity.toDomain();
	}

	@Override
	public void deleteById(Long ingredientId) {
		repository.deleteById(ingredientId);
	}
}
