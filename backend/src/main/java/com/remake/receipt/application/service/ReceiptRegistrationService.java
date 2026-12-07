package com.remake.receipt.application.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.remake.cart.application.port.in.AutomaticCartDeductionCommand;
import com.remake.cart.application.port.in.DeductCartItemsUseCase;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.error.InvalidFieldException;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.application.port.in.RegisterIngredientUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase.UnitLookup;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase;
import com.remake.receipt.application.port.out.ReceiptFirstApplicationPort;
import com.remake.receipt.application.port.out.ReceiptImageStoragePort;
import com.remake.receipt.application.port.out.SaveReceiptPort;
import com.remake.receipt.domain.ReceiptRetention;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
class ReceiptRegistrationService implements RegisterReceiptUseCase {

	private final SaveReceiptPort saveReceiptPort;
	private final ReceiptImageStoragePort imageStorage;
	private final GetIngredientCategoriesUseCase categories;
	private final RegisterIngredientUseCase ingredients;
	private final ResolveIngredientUnitUseCase ingredientUnits;
	private final DeductCartItemsUseCase deductCartItems;
	private final ReceiptFirstApplicationPort firstApplications;
	private final EventTracker eventTracker;
	private final Clock clock;

	@Override
	@Transactional
	public Result register(Long userId, InputStream image, Command command) {
		// 구매일이 정확히 6개월 전인 영수증은 등록할 수 있다. 저장일 대체 규칙은 없다.
		if (ReceiptRetention.isTooOld(command.purchasedOn(), LocalDate.now(clock))) {
			throw new BusinessException(ErrorCode.RECEIPT_TOO_OLD);
		}
		validateOcrStats(command.ocrStats(), command.items().size());
		var resolvedUnits = ingredientUnits.resolveUnits(command.items().stream()
				.map(item -> new UnitLookup(item.name(), item.categoryCode())).toList());
		var items = new ArrayList<Item>(command.items().size());
		for (int index = 0; index < command.items().size(); index++) {
			ItemRequest request = command.items().get(index);
			items.add(ReceiptQuantity.resolve(request, resolvedUnits.get(index), index));
		}
		if (saveReceiptPort.lockOwnerAndCheckDuplicate(userId, command)) {
			throw new BusinessException(ErrorCode.RECEIPT_DUPLICATE);
		}
		// 번호가 있는 구매만 최초 반영을 기억한다. 번호가 없으면 삭제 후 재등록도 일반 등록이다(#266).
		boolean skipStockAndCart = command.receiptNumber() != null
				&& firstApplications.exists(userId, command.storeName(), command.purchasedOn(),
						command.receiptNumber());
		String imageKey = saveImage(image);
		Long receiptId = saveReceiptPort.saveReceipt(userId, command.purchasedOn(), command.purchasedTime(),
				command.receiptNumber(), command.storeName(), command.storeCode(), imageKey);
		var registrations = new ArrayList<RegisterIngredientCommand>();
		for (Item item : items) {
			Long categoryId = categories.getIngredientCategoryByCode(item.categoryCode()).id();
			Long itemId = saveReceiptPort.saveItem(receiptId, categoryId, item);
			// 냉장고 재료는 저장된 품목 ID를 참조하므로 품목을 먼저 저장한다.
			registrations.add(new RegisterIngredientCommand(userId, item.name(), item.categoryCode(), item.storage(),
					item.expirationDate(), command.purchasedOn(), item.amount(),
					item.unit(), item.price(), itemId));
		}
		int registeredCount = 0;
		int cartRemovedCount = 0;
		if (!skipStockAndCart) {
			ingredients.registerIngredients(registrations);
			registeredCount = registrations.size();
			var deductions = items.stream()
					.map(item -> new AutomaticCartDeductionCommand(item.name(), item.amount(), item.unit()))
					.toList();
			cartRemovedCount = deductCartItems.deductAutomatically(userId, deductions);
			if (command.receiptNumber() != null) {
				firstApplications.markIfAbsent(userId, command.storeName(), command.purchasedOn(),
						command.receiptNumber(), command.purchasedTime());
			}
		}
		trackSavedReceipt(userId, receiptId, command, registeredCount, cartRemovedCount);
		return new Result(receiptId, registeredCount, cartRemovedCount);
	}

	private void trackSavedReceipt(Long userId, Long receiptId, Command command, int registeredCount, int cartRemovedCount) {
		BigInteger foodTotal = command.items().stream()
				.map(ItemRequest::price)
				.filter(Objects::nonNull)
				.map(BigInteger::valueOf)
				.reduce(BigInteger.ZERO, BigInteger::add);
		Map<String, Object> properties = new HashMap<>(Map.of("receipt_id", receiptId,
				"registered_count", registeredCount, "food_total_amount", foodTotal, "cart_removed_count", cartRemovedCount));
		OcrStats stats = command.ocrStats();
		if (stats != null) {
			properties.put("ocr_item_count", stats.ocrItemCount());
			properties.put("edited_item_count", stats.editedItemCount());
			properties.put("deleted_item_count", stats.deletedItemCount());
			properties.put("added_item_count", stats.addedItemCount());
			properties.put("duration_sec", stats.durationSec());
		}
		eventTracker.track(EventName.RECEIPT_SAVED, Screen.RECEIPT_RESULT, properties, EventTrackCommand.ofUser(userId));
	}

	private void validateOcrStats(OcrStats stats, int finalItemCount) {
		if (stats == null) {
			return;
		}
		if (stats.ocrItemCount() < 0 || stats.editedItemCount() < 0 || stats.deletedItemCount() < 0
				|| stats.addedItemCount() < 0 || stats.durationSec() < 0) {
			throw new InvalidFieldException("ocrStats", "OCR 통계는 0 이상의 정수여야 합니다.");
		}
		if ((long) stats.editedItemCount() + stats.deletedItemCount() > stats.ocrItemCount()) {
			throw new InvalidFieldException("ocrStats", "수정하거나 삭제한 원본 품목 수를 확인해 주세요.");
		}
		if ((long) stats.ocrItemCount() - stats.deletedItemCount() + stats.addedItemCount() != finalItemCount) {
			throw new InvalidFieldException("ocrStats", "등록할 품목 수와 OCR 통계가 일치하지 않습니다.");
		}
	}

	private String saveImage(InputStream image) {
		String imageKey;
		try {
			imageKey = imageStorage.save(image);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Cannot store receipt image", e);
		}
		// DB 롤백은 파일을 되돌리지 않으므로 커밋에 실패하면 사진을 따로 정리한다.
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK) {
					try {
						imageStorage.delete(imageKey);
					}
					catch (IOException e) {
						log.warn("롤백된 영수증 사진 정리 실패 key={}", imageKey, e);
					}
				}
			}
		});
		return imageKey;
	}
}
