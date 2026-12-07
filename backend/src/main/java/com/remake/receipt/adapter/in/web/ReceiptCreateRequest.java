package com.remake.receipt.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.util.StringUtils;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.VolumeScope;
import com.remake.receipt.domain.ReceiptStoreCode;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 최종 등록 multipart 요청에서 사진과 함께 받는 payload JSON이다. */
public record ReceiptCreateRequest(
	// OCR이 놓친 값은 확인 화면에서 직접 입력한 뒤 최종 등록한다.
	@NotNull @PastOrPresent LocalDate purchasedOn,
	@NotBlank String storeName,
	ReceiptStoreCode storeCode,
	LocalTime purchasedTime,
	String receiptNumber,
	@NotEmpty List<@NotNull @Valid Item> items,
	@Valid @Schema(nullable = true) OcrStats ocrStats
) {

	RegisterReceiptUseCase.Command toCommand() {
		String number = StringUtils.hasText(receiptNumber) ? receiptNumber.strip() : null;
		return new RegisterReceiptUseCase.Command(purchasedOn, storeName, storeCode, purchasedTime, number, items.stream()
				.map(Item::toItemRequest)
				.toList(), ocrStats == null ? null : ocrStats.toCommand());
	}

	@Schema(name = "ReceiptCreateOcrStats")
	public record OcrStats(
		@NotNull @PositiveOrZero @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer ocrItemCount,
		@NotNull @PositiveOrZero @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer editedItemCount,
		@NotNull @PositiveOrZero @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer deletedItemCount,
		@NotNull @PositiveOrZero @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer addedItemCount,
		@NotNull @PositiveOrZero @JsonDeserialize(using = StrictIntegerDeserializer.class) Integer durationSec
	) {
		RegisterReceiptUseCase.OcrStats toCommand() {
			return new RegisterReceiptUseCase.OcrStats(ocrItemCount, editedItemCount, deletedItemCount, addedItemCount,
					durationSec);
		}
	}

	// Jackson의 실수·문자열 자동 변환을 이 통계 필드에만 제한한다.
	static class StrictIntegerDeserializer extends ValueDeserializer<Integer> {
		@Override
		public Integer deserialize(JsonParser parser, DeserializationContext context) {
			if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
				return context.reportInputMismatch(Integer.class, "OCR 통계는 정수로 입력해 주세요.");
			}
			return parser.getIntValue();
		}
	}

	@JsonIgnoreProperties("cartDeductions")
	@Schema(name = "ReceiptCreateItem")
	public record Item(
		@NotBlank @Size(max = 50) String name,
		@NotNull IngredientCategoryCode categoryCode,
		@Positive @Digits(integer = 7, fraction = 3) BigDecimal amount,
		@PositiveOrZero Long price,
		@NotNull StorageLocation storage,
		LocalDate expirationDate,
		@Positive @Digits(integer = 7, fraction = 3) BigDecimal purchaseQuantity,
		@Valid Volume volume,
		IngredientUnit packageUnit,
		@Positive @Digits(integer = 7, fraction = 0) BigDecimal unitsPerPackage,
		@Schema(description = "수량과 함께 확인한 단위. 사전에서 정한 단위는 일치해야 하고, 기본값 EA인 품목만 다른 단위를 선택할 수 있습니다.")
		IngredientUnit confirmedUnit
	) {
		RegisterReceiptUseCase.ItemRequest toItemRequest() {
			return new RegisterReceiptUseCase.ItemRequest(name, categoryCode, amount, price, storage, expirationDate,
					purchaseQuantity,
					volume == null ? null : new RegisterReceiptUseCase.Volume(volume.amount(), volume.unit(), volume.scope()),
					packageUnit, unitsPerPackage, confirmedUnit);
		}
	}

	@Schema(name = "ReceiptCreateVolume")
	public record Volume(
		@NotNull @Positive @Digits(integer = 7, fraction = 3) BigDecimal amount,
		@NotNull IngredientUnit unit,
		@NotNull VolumeScope scope
	) {
	}
}
