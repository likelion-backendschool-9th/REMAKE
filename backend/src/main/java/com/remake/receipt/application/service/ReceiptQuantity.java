package com.remake.receipt.application.service;

import java.math.BigDecimal;

import com.remake.global.error.InvalidFieldException;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitPolicy;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.Item;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.ItemRequest;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.Volume;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.VolumeScope;
import com.remake.receipt.domain.ReceiptPackaging;

final class ReceiptQuantity {

	private ReceiptQuantity() {
	}

	static Item resolve(ItemRequest request, ResolvedIngredientUnit resolved, int itemIndex) {
		IngredientUnit unit = resolved.unitToSave(request.confirmedUnit());
		BigDecimal amount = request.amount();
		BigDecimal purchaseQuantity = request.purchaseQuantity();
		Volume volume = request.volume();

		int volumeGroup = volume == null ? 0 : measurementGroup(volume.unit());
		if (volume != null && volumeGroup == 0) {
			throw new InvalidFieldException("items[" + itemIndex + "].volume.unit", "용량에는 무게 또는 부피 단위를 사용해 주세요.");
		}
		String field = "items[" + itemIndex + "].";
		if (request.packageUnit() != null && request.packageUnit() != IngredientUnit.PACK) {
			throw new InvalidFieldException(field + "packageUnit", "포장 단위를 확인해 주세요.");
		}
		boolean packaged = request.packageUnit() != null || request.unitsPerPackage() != null
				|| ReceiptPackaging.hasPackageSuffix(request.name().strip());
		if (amount != null && packaged && request.confirmedUnit() == null) {
			throw new InvalidFieldException(field + "confirmedUnit", "입력한 전체 수량의 단위를 확인해 주세요.");
		}
		if (request.confirmedUnit() != null && request.confirmedUnit() != unit) {
			throw new InvalidFieldException(field + "confirmedUnit", IngredientUnitPolicy.UNIT_CHANGED_MESSAGE);
		}
		// 기본값 개를 다른 단위로 고른 경우 구매 개수 자체는 새 단위의 수량 근거가 아니다.
		if (amount == null && (unit == resolved.unit() || measurementGroup(unit) != 0)) {
			amount = calculate(unit, purchaseQuantity, volume, packaged, request.unitsPerPackage());
		}
		if (amount == null) {
			throw new InvalidFieldException(field + "amount", "구매한 전체 수량을 확인해 주세요.");
		}
		if (!isValid(amount)) {
			throw new InvalidFieldException(field + "amount", "등록할 품목 수량을 확인해 주세요.");
		}
		return new Item(request.name().strip(), request.categoryCode(), amount, unit, request.price(), request.storage(),
				request.expirationDate());
	}

	static BigDecimal calculate(IngredientUnit unit, BigDecimal purchaseQuantity, Volume volume,
			boolean packaged, BigDecimal unitsPerPackage) {
		int group = measurementGroup(unit);
		if (group == 0) {
			if (unit == IngredientUnit.PACK || !packaged) {
				return purchaseQuantity;
			}
			return unit == IngredientUnit.EA && unitsPerPackage != null && purchaseQuantity != null
					? unitsPerPackage.multiply(purchaseQuantity) : null;
		}
		if (volume == null || group != measurementGroup(volume.unit())
				|| (volume.scope() == VolumeScope.PER_PACK && purchaseQuantity == null)) {
			return null;
		}
		BigDecimal amount = volume.amount().scaleByPowerOfTen(unitScale(volume.unit()) - unitScale(unit));
		return volume.scope() == VolumeScope.PER_PACK ? amount.multiply(purchaseQuantity) : amount;
	}

	static boolean isValid(BigDecimal amount) {
		return amount != null && amount.signum() > 0 && amount.stripTrailingZeros().scale() <= 3
				&& amount.compareTo(new BigDecimal("10000000")) < 0;
	}

	private static int measurementGroup(IngredientUnit unit) {
		return switch (unit) {
			case G, KG -> 1;
			case ML, L -> 2;
			default -> 0;
		};
	}

	private static int unitScale(IngredientUnit unit) {
		return unit == IngredientUnit.KG || unit == IngredientUnit.L ? 3 : 0;
	}
}
