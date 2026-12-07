package com.remake.ingredient.application.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.DeleteIngredientUseCase;
import com.remake.ingredient.application.port.in.GetIngredientUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.UpdateIngredientCommand;
import com.remake.ingredient.application.port.in.UpdateIngredientUseCase;
import com.remake.ingredient.application.port.out.DeleteIngredientPort;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.application.port.out.LoadIngredientCategoryPort;
import com.remake.ingredient.application.port.out.LoadIngredientLogPort;
import com.remake.ingredient.application.port.out.LoadIngredientPort;
import com.remake.ingredient.application.port.out.SaveIngredientPort;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientDetail;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.in.UpdateManualIngredientExpenseUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 재료 상세 조회·수정·삭제. 다른 사용자의 재료는 "없음"과 같게 INGREDIENT_NOT_FOUND(404)로 답한다.
 * 도메인 규칙을 어긴 IllegalArgumentException은 INVALID_INPUT으로 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class IngredientService implements GetIngredientUseCase, UpdateIngredientUseCase, DeleteIngredientUseCase {

	private final LoadIngredientPort loadIngredientPort;
	private final LoadIngredientCategoryPort loadIngredientCategoryPort;
	private final LoadIngredientCatalogPort loadIngredientCatalogPort;
	private final SaveIngredientPort saveIngredientPort;
	private final DeleteIngredientPort deleteIngredientPort;
	private final LoadIngredientLogPort loadIngredientLogPort;
	private final ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;
	private final UpdateManualIngredientExpenseUseCase manualExpenses;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public IngredientDetail getIngredient(Long userId, Long ingredientId) {
		return toDetail(loadIngredientPort.loadByIdAndUserId(ingredientId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND)));
	}

	@Override
	@Transactional
	public IngredientDetail updateIngredient(UpdateIngredientCommand command) {
		Ingredient ingredient = loadOwned(command.userId(), command.ingredientId());
		// 수량 수정은 입력 실수를 바로잡는 용도라, 쓰거나 버린 기록이 있으면 처음 양이 달라지므로 거부한다.
		if (command.amount() != null && loadIngredientLogPort.existsByIngredientId(ingredient.id())) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "사용하거나 폐기한 기록이 있는 재료는 수량을 고칠 수 없습니다.");
		}
		String nameBefore = ingredient.name();
		Long categoryBefore = ingredient.categoryId();
		StorageLocation storageBefore = ingredient.storage();
		BigDecimal amountBefore = ingredient.amount();
		IngredientUnit unitBefore = ingredient.unit();
		Long priceBefore = ingredient.price();
		try {
			// 단위를 다시 정할지는 수정하기 전 이름·카테고리의 사전 단위와 지금 단위가 같은지로 가른다(아래 참고).
			boolean followedDictionary = unitFollowsName(ingredient);
			boolean nameOrCategoryChanged = false;
			if (command.name() != null) {
				ingredient.changeName(command.name());
				nameOrCategoryChanged = !nameBefore.equals(ingredient.name());
				if (nameOrCategoryChanged) {
					ingredient.changeImageUrl(loadIngredientCatalogPort.loadByName(ingredient.name())
							.map(IngredientCatalogItem::imageUrl).orElse(null));
				}
			}
			if (command.categoryCode() != null) {
				Long before = ingredient.categoryId();
				ingredient.changeCategory(loadIngredientCategoryPort.loadByCode(command.categoryCode())
						.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND)).id());
				nameOrCategoryChanged |= !before.equals(ingredient.categoryId());
			}
			if (nameOrCategoryChanged && followedDictionary) {
				// 이름이나 카테고리가 바뀌면 단위만 다시 정한다. 수량 숫자는 그대로다(대파 1단 → 양파 1개).
				// 장바구니·영수증 예외로 사전과 다른 단위를 가진 재료(followedDictionary가 false)는 단위와 수량을 그대로 둔다(#233).
				// 기록이 있어도 같고, 기록은 당시 이름·단위를 따로 갖고 있어 지난 기록은 바뀌지 않는다.
				ingredient.changeUnit(
						resolveIngredientUnitUseCase.resolveUnit(ingredient.name(), categoryCodeOf(ingredient)));
			}
			// 수정한 뒤의 이름·카테고리가 사전에 없어 단위가 기본값이면, 화면이 보낸 단위(confirmedUnit)로 바꾼다(#642).
			// 이렇게 고친 단위는 기본값 EA와 달라 unitFollowsName이 false가 되고, 이후 이름을 바꿔도 단위가 그대로다.
			// 서버가 단위를 다시 정할 때(대파 1단 → 양파 1개)와 달리 사용자가 단위를 바로잡는 요청이라, 숫자만 남아
			// 1개가 1ml이 되지 않게 수량도 함께 받는다. 사용·폐기 기록이 있으면 지난 기록과 단위가 어긋나므로 수량과 상관없이 단위를 못 고친다
			// (수량 수정 거절 #128에 기대지 않는다. 기록이 있어도 남은 양을 줄이는 수정(#609)은 수량을 받기 때문이다).
			if (command.confirmedUnit() != null && command.confirmedUnit() != ingredient.unit()) {
				ResolvedIngredientUnit resolved = resolveIngredientUnitUseCase.resolve(ingredient.name(),
						categoryCodeOf(ingredient));
				if (resolved.isDefault()) {
					if (loadIngredientLogPort.existsByIngredientId(ingredient.id())) {
						throw new BusinessException(ErrorCode.INVALID_INPUT, "사용하거나 폐기한 기록이 있는 재료는 단위를 고칠 수 없습니다.");
					}
					if (command.amount() == null) {
						throw new BusinessException(ErrorCode.INVALID_INPUT, "단위를 고칠 때는 수량도 함께 입력해 주세요.");
					}
					ingredient.changeUnit(command.confirmedUnit());
				}
			}
			// 화면이 보여 준 단위와 저장될 단위가 다르면(화면을 연 뒤 사전이 바뀜 등) 아무것도 저장하지 않고 다시 확인받는다(#607)
			IngredientUnitConfirmation.check(command.confirmedUnit(), ingredient.unit());
			if (command.amount() != null) {
				ingredient.changeAmount(command.amount());
			}
			if (command.expirationDate() != null) {
				ingredient.changeExpirationDate(command.expirationDate());
			}
			if (command.storage() != null) {
				ingredient.changeStorage(command.storage());
			}
			if (command.price() != null) {
				ingredient.changePrice(command.price().value());
			}
		} catch (IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
		}
		Ingredient saved = saveIngredientPort.save(ingredient);
		// 실제로 바뀐 필드만 담아 한 번 알린다. 바뀐 게 없으면 부르지 않는다. 지출 행이 없는 재료(영수증)는 UseCase가 무시한다(#278, #358).
		UpdateManualIngredientExpenseUseCase.Command expenseChange = expenseChange(saved, nameBefore, categoryBefore,
				storageBefore, amountBefore, unitBefore, priceBefore);
		if (expenseChange.hasChanges()) {
			manualExpenses.update(expenseChange);
		}
		return toDetail(saved);
	}

	// 수정 전후를 비교해 바뀐 필드만 담는다(안 바뀐 필드는 null). 단위는 이름·카테고리 변경으로 다시 정해질 수 있어 결과 값으로 비교한다.
	// 수량은 수정 뒤 처음 양(initialAmount)에 해당한다. 기록이 있는 재료는 수량 수정이 막혀 있어 남은 양과 처음 양이 같다(#128).
	private UpdateManualIngredientExpenseUseCase.Command expenseChange(Ingredient saved, String nameBefore,
			Long categoryBefore, StorageLocation storageBefore, BigDecimal amountBefore, IngredientUnit unitBefore,
			Long priceBefore) {
		return new UpdateManualIngredientExpenseUseCase.Command(saved.id(),
				nameBefore.equals(saved.name()) ? null : saved.name(),
				categoryBefore.equals(saved.categoryId()) ? null : saved.categoryId(),
				storageBefore == saved.storage() ? null : saved.storage(),
				amountBefore.compareTo(saved.amount()) == 0 ? null : saved.initialAmount(),
				unitBefore == saved.unit() ? null : saved.unit(),
				!Objects.equals(priceBefore, saved.price()), saved.price());
	}

	@Override
	@Transactional
	public void deleteIngredient(Long userId, Long ingredientId) {
		Ingredient ingredient = loadOwned(userId, ingredientId);
		// 사용·폐기 기록이 있어도 지울 수 있다. 기록은 이름·단위와 함께 남고 재료 연결만 DB가 비운다(ON DELETE SET NULL).
		deleteIngredientPort.deleteById(ingredient.id());
	}

	// 카테고리 이미지와 오늘 기준 D-day·상태를 붙이고, 단위를 다시 정하는 재료인지, 지금 이름·카테고리의 단위 출처(#642),
	// 수량을 고칠 수 있는지(사용·폐기 기록 없음)를 더한다. D-day·상태 계산은 FridgeIngredient.of 한 곳이라 목록(API 12)과 같다.
	private IngredientDetail toDetail(Ingredient ingredient) {
		IngredientCategory category = loadIngredientCategoryPort.loadById(ingredient.categoryId())
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND));
		ResolvedIngredientUnit resolved = resolveIngredientUnitUseCase.resolve(ingredient.name(), category.code());
		return new IngredientDetail(FridgeIngredient.of(ingredient, category, LocalDate.now(clock)),
				ingredient.unit() == resolved.unit(), resolved.source(),
				!loadIngredientLogPort.existsByIngredientId(ingredient.id()));
	}

	// 지금 단위가 지금 이름·카테고리의 사전 단위와 같으면 true. 사전이 바뀌어 달라졌다면 false가 되어 단위를 유지한다.
	private boolean unitFollowsName(Ingredient ingredient) {
		return unitFollowsName(ingredient, categoryCodeOf(ingredient));
	}

	private boolean unitFollowsName(Ingredient ingredient, IngredientCategoryCode categoryCode) {
		return ingredient.unit() == resolveIngredientUnitUseCase.resolveUnit(ingredient.name(), categoryCode);
	}

	private IngredientCategoryCode categoryCodeOf(Ingredient ingredient) {
		return loadIngredientCategoryPort.loadById(ingredient.categoryId())
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND)).code();
	}

	// 수정·삭제용이라 행을 잠그고 읽는다(같은 재료의 동시 사용·폐기와 차례로 처리).
	private Ingredient loadOwned(Long userId, Long ingredientId) {
		return loadIngredientPort.loadByIdAndUserIdForUpdate(ingredientId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND));
	}
}
