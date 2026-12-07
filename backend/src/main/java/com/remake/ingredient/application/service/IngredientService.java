package com.remake.ingredient.application.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.error.InvalidFieldException;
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
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.ingredient.domain.ExpiryPolicy;
import com.remake.ingredient.domain.FridgeIngredient;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientDetail;
import com.remake.ingredient.domain.IngredientGroupKey;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.notification.application.port.in.CreateExpirySoonNotificationUseCase;
import com.remake.receipt.application.port.in.UpdateManualIngredientExpenseUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 재료 상세 조회·수정·삭제. 다른 사용자의 재료는 "없음"과 같게 INGREDIENT_NOT_FOUND(404)로 답한다.
 * 도메인 규칙을 어긴 IllegalArgumentException은 INVALID_INPUT으로 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class IngredientService implements GetIngredientUseCase, UpdateIngredientUseCase, DeleteIngredientUseCase {

	static final String AMOUNT_FIELD = "amount";
	static final String PRICE_FIELD = "price";
	/** 묶인 재료(#614)의 가격을 고칠 때. 원본마다 가격이 달라 한꺼번에 고치지 않는다 */
	static final String GROUP_PRICE_MESSAGE = "같은 재료를 여러 번 넣어 가격이 넣은 것마다 달라요. 묶인 재료는 가격을 고칠 수 없습니다.";
	/** 기록이 있는 재료의 남은 양을 지금보다 크게 고칠 때(#609). 새로 산 것이면 새로 추가하게 안내한다 */
	static final String REMAINING_EXCEEDED_MESSAGE = "사용하거나 폐기한 기록이 있는 재료는 남은 양을 지금보다 줄이는 것만 할 수 있습니다. 새로 산 재료는 새로 추가해 주세요.";

	private final LoadIngredientPort loadIngredientPort;
	private final LoadIngredientCategoryPort loadIngredientCategoryPort;
	private final LoadIngredientCatalogPort loadIngredientCatalogPort;
	private final SaveIngredientPort saveIngredientPort;
	private final DeleteIngredientPort deleteIngredientPort;
	private final LoadIngredientLogPort loadIngredientLogPort;
	private final ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;
	private final UpdateManualIngredientExpenseUseCase manualExpenses;
	private final CreateExpirySoonNotificationUseCase expirySoonNotifications;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public IngredientDetail getIngredient(Long userId, Long ingredientId) {
		return toDetail(loadIngredientPort.loadByIdAndUserId(ingredientId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND)));
	}

	@Override
	@Transactional(readOnly = true)
	public IngredientDetail getIngredientGroup(Long userId, Long ingredientId) {
		Ingredient target = loadIngredientPort.loadByIdAndUserId(ingredientId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND));
		List<Ingredient> group = loadIngredientPort.loadGroup(IngredientGroupKey.of(target));
		return group.size() > 1 ? toGroupDetail(group) : toDetail(target);
	}

	@Override
	@Transactional
	public IngredientDetail updateIngredient(UpdateIngredientCommand command) {
		List<Ingredient> group = lockGroupOf(command.userId(), command.ingredientId());
		if (group.size() > 1) {
			return updateGroup(command, group);
		}
		return toDetail(applyUpdate(loadOwned(command.userId(), command.ingredientId()), command));
	}

	/**
	 * 묶음 전체 수정(#614). 이름·카테고리·보관 위치·소비기한은 원본마다 applyUpdate로 같이 적용한다(같은 이름·카테고리·단위라 단위도 똑같이 다시 정해진다).
	 * 양은 묶음 합계를 받아 원본에 나눠 적용한다. 수정은 잘못 넣은 양을 바로잡는 것이라(#128), 줄이면 나중에 등록된 원본부터 줄이고
	 * 0이 된 원본은 지운다(사용 기록은 남기지 않는다). 그래서 영수증으로 먼저 넣은 것을 직접 또 넣은 경우 나중 것이 먼저 빠지고 영수증 연결·가격이 남는다.
	 * 사용·폐기(API 18)가 먼저 등록된 원본부터 빼는 것과 반대다. 늘리면 기록 없는 가장 나중 원본에 더한다(기록 있는 원본은 늘릴 수 없다, #609).
	 */
	private IngredientDetail updateGroup(UpdateIngredientCommand command, List<Ingredient> group) {
		if (command.price() != null) {
			throw new InvalidFieldException(PRICE_FIELD, GROUP_PRICE_MESSAGE);
		}
		Map<Long, BigDecimal> rowAmounts = command.amount() == null ? Map.of() : allocateAmount(group, command.amount());
		List<Ingredient> kept = new ArrayList<>();
		for (Ingredient row : group) {
			BigDecimal rowAmount = rowAmounts.get(row.id());
			if (rowAmount != null && rowAmount.signum() == 0) {
				deleteIngredientPort.deleteById(row.id());
				continue;
			}
			kept.add(applyUpdate(row, new UpdateIngredientCommand(command.userId(), row.id(), command.name(),
					command.categoryCode(), command.expirationDate(), command.storage(), null,
					rowAmount != null && rowAmount.compareTo(row.amount()) != 0 ? rowAmount : null,
					command.confirmedUnit())));
		}
		return kept.size() > 1 ? toGroupDetail(kept) : toDetail(kept.get(0));
	}

	/** 묶음 합계 total을 원본별 새 양으로 나눈다. 바뀌지 않는 원본은 넣지 않는다. 0이면 그 원본을 지운다 */
	private Map<Long, BigDecimal> allocateAmount(List<Ingredient> group, BigDecimal total) {
		BigDecimal current = group.stream().map(Ingredient::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		int compare = total.compareTo(current);
		Map<Long, BigDecimal> result = new HashMap<>();
		if (compare > 0) {
			Ingredient target = null;
			for (Ingredient row : group) {
				if (!loadIngredientLogPort.existsByIngredientId(row.id())) {
					target = row;
				}
			}
			if (target == null) {
				throw new InvalidFieldException(AMOUNT_FIELD, REMAINING_EXCEEDED_MESSAGE);
			}
			result.put(target.id(), target.amount().add(total.subtract(current)));
		} else if (compare < 0) {
			BigDecimal left = current.subtract(total);
			for (Ingredient row : group.reversed()) {
				if (left.signum() == 0) {
					break;
				}
				BigDecimal take = left.min(row.amount());
				result.put(row.id(), row.amount().subtract(take));
				left = left.subtract(take);
			}
		}
		return result;
	}

	/** 원본 하나에 수정을 적용하고 저장한다. 지출 기록 갱신과 임박 알림도 여기서 한다 */
	private Ingredient applyUpdate(Ingredient ingredient, UpdateIngredientCommand command) {
		// 기록이 없으면 수량 수정은 입력 실수 정정이라 남은 양과 처음 등록량을 함께 바꾼다(#128).
		// 쓰거나 버린 기록이 있으면 남은 양만 줄인다(#609). 처음 등록량·지난 기록·폐기 금액은 그대로이고,
		// 늘리면 누적 사용·폐기량이 처음 등록량을 넘을 수 있어 지금 남은 양보다 크게는 고칠 수 없다.
		boolean remainingOnly = command.amount() != null && loadIngredientLogPort.existsByIngredientId(ingredient.id());
		if (remainingOnly && command.amount().compareTo(ingredient.amount()) > 0) {
			throw new InvalidFieldException(AMOUNT_FIELD, REMAINING_EXCEEDED_MESSAGE);
		}
		String nameBefore = ingredient.name();
		Long categoryBefore = ingredient.categoryId();
		StorageLocation storageBefore = ingredient.storage();
		BigDecimal initialAmountBefore = ingredient.initialAmount();
		IngredientUnit unitBefore = ingredient.unit();
		Long priceBefore = ingredient.price();
		LocalDate expirationBefore = ingredient.expirationDate();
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
			// 화면이 보여 준 단위와 저장될 단위가 다르면(화면을 연 뒤 사전이 바뀜 등) 아무것도 저장하지 않고 다시 확인받는다(#607)
			IngredientUnitConfirmation.check(command.confirmedUnit(), ingredient.unit());
			if (command.amount() != null) {
				if (remainingOnly) {
					ingredient.reduceRemaining(command.amount());
				} else {
					ingredient.changeAmount(command.amount());
				}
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
				storageBefore, initialAmountBefore, unitBefore, priceBefore);
		if (expenseChange.hasChanges()) {
			manualExpenses.update(expenseChange);
		}
		// 소비기한을 바꿔 임박(D-3~D-DAY)이 되면 커밋 뒤 오늘 임박 알림을 바로 만든다(#621). 이름 등 다른 수정만으로는 만들지 않는다
		if (!saved.expirationDate().equals(expirationBefore)
				&& ExpiryPolicy.isExpiringSoon(saved.expirationDate(), LocalDate.now(clock))) {
			expirySoonNotifications.notifyExpirySoonAfterCommit(List.of(new ExpiringIngredient(
					saved.userId(), saved.id(), saved.name(), saved.expirationDate())), false);
		}
		return saved;
	}

	// 수정 전후를 비교해 바뀐 필드만 담는다(안 바뀐 필드는 null). 단위는 이름·카테고리 변경으로 다시 정해질 수 있어 결과 값으로 비교한다.
	// 수량은 수정 뒤 처음 양(initialAmount)에 해당한다. 기록이 있는 재료의 남은 양 보정(#609)은 처음 양이 그대로라 지출에 반영하지 않는다.
	private UpdateManualIngredientExpenseUseCase.Command expenseChange(Ingredient saved, String nameBefore,
			Long categoryBefore, StorageLocation storageBefore, BigDecimal initialAmountBefore, IngredientUnit unitBefore,
			Long priceBefore) {
		return new UpdateManualIngredientExpenseUseCase.Command(saved.id(),
				nameBefore.equals(saved.name()) ? null : saved.name(),
				categoryBefore.equals(saved.categoryId()) ? null : saved.categoryId(),
				storageBefore == saved.storage() ? null : saved.storage(),
				initialAmountBefore.compareTo(saved.initialAmount()) == 0 ? null : saved.initialAmount(),
				unitBefore == saved.unit() ? null : saved.unit(),
				!Objects.equals(priceBefore, saved.price()), saved.price());
	}

	@Override
	@Transactional
	public void deleteIngredient(Long userId, Long ingredientId) {
		// 사용·폐기 기록이 있어도 지울 수 있다. 기록은 이름·단위와 함께 남고 재료 연결만 DB가 비운다(ON DELETE SET NULL).
		// 묶인 원본(#614)은 목록에서 한 줄이라 함께 지운다.
		List<Ingredient> group = lockGroupOf(userId, ingredientId);
		if (group.size() > 1) {
			group.forEach(row -> deleteIngredientPort.deleteById(row.id()));
			return;
		}
		deleteIngredientPort.deleteById(loadOwned(userId, ingredientId).id());
	}

	/**
	 * 재료가 속한 묶음(#614)을 id 순으로 잠그고 읽는다. 묶음 기준을 알려고 먼저 잠그지 않고 읽으므로, 그 사이 재료가 고쳐져 묶음에서 빠졌으면
	 * 그 재료 하나만 다루도록 빈 목록을 돌려준다(호출한 쪽이 loadOwned로 다시 잠그고 읽는다). 없거나 다른 사용자의 재료면 INGREDIENT_NOT_FOUND.
	 */
	private List<Ingredient> lockGroupOf(Long userId, Long ingredientId) {
		Ingredient target = loadIngredientPort.loadByIdAndUserId(ingredientId, userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_NOT_FOUND));
		List<Ingredient> group = loadIngredientPort.loadGroupForUpdate(IngredientGroupKey.of(target));
		return group.stream().anyMatch(i -> i.id().equals(ingredientId)) ? group : List.of();
	}

	// 묶음(#614) 상세: 가장 먼저 등록된 원본의 값에 양의 합과 원본 id를 붙인다. 원본은 이름·카테고리·단위가 같아 unitFollowsName도 같다.
	private IngredientDetail toGroupDetail(List<Ingredient> group) {
		IngredientDetail first = toDetail(group.get(0));
		boolean canIncrease = group.stream().anyMatch(row -> !loadIngredientLogPort.existsByIngredientId(row.id()));
		return new IngredientDetail(first.fridgeIngredient(), first.unitFollowsName(), canIncrease,
				group.stream().map(Ingredient::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
				group.stream().map(Ingredient::id).toList());
	}

	// 카테고리 이미지와 오늘 기준 D-day·상태를 붙이고, 단위를 다시 정하는 재료인지와 수량을 고칠 수 있는지(사용·폐기 기록 없음) 더한다. D-day·상태 계산은 FridgeIngredient.of 한 곳이라 목록(API 12)과 같다.
	private IngredientDetail toDetail(Ingredient ingredient) {
		IngredientCategory category = loadIngredientCategoryPort.loadById(ingredient.categoryId())
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND));
		return new IngredientDetail(FridgeIngredient.of(ingredient, category, LocalDate.now(clock)),
				unitFollowsName(ingredient, category.code()),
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
