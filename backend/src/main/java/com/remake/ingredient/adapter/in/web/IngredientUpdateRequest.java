package com.remake.ingredient.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.remake.global.error.InvalidFieldException;
import com.remake.ingredient.application.port.in.UpdateIngredientCommand;
import com.remake.ingredient.application.port.in.UpdateIngredientCommand.PriceChange;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitPolicy;
import com.remake.ingredient.domain.StorageLocation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 재료 수정 요청. 보내지 않은 키는 바꾸지 않는다.
 * price는 키를 보내지 않으면 그대로, "price": null이면 가격을 지운다. Jackson은 이 둘을 모두 null로 읽으므로
 * setter가 불렸는지(priceSpecified)를 따로 기억한다.
 */
public class IngredientUpdateRequest {

	@Size(max = 50)
	@Pattern(regexp = ".*\\S.*", message = "비워 둘 수 없습니다.")
	@Pattern(regexp = IngredientNameRules.NO_NUL_REGEX, message = IngredientNameRules.NO_NUL_MESSAGE)
	private String name;
	private IngredientCategoryCode categoryCode;
	private StorageLocation storage;
	private LocalDate expirationDate;
	@DecimalMin(value = "0", inclusive = false, message = "수량은 0보다 커야 합니다. 다 쓰거나 버렸다면 사용·폐기로 기록해 주세요.")
	@Digits(integer = 7, fraction = 3)
	@Schema(description = "사용·폐기한 적이 없는 재료는 남은 양과 처음 등록량을 함께 고칩니다(입력 실수 정정). 기록이 있는 재료는 남은 양만 지금보다 줄일 수 있고, 지금보다 크면 INVALID_INPUT과 fieldErrors.amount로 거절합니다(#609). 0은 fieldErrors.amount입니다. 단위는 받지 않고, 이름이나 카테고리를 바꾸면 서버가 단위를 다시 정합니다.")
	private BigDecimal amount;
	@PositiveOrZero
	@Schema(nullable = true, description = "키를 보내지 않으면 그대로, null이면 가격을 지웁니다.")
	private Long price;
	private boolean priceSpecified;
	@Schema(nullable = true, description = "화면이 수량과 함께 보여 준 단위. 이름이나 카테고리를 바꿀 때는 필수이고, 없으면 INVALID_INPUT과 fieldErrors.confirmedUnit으로 거절합니다. 이름·카테고리를 바꿔 서버가 다시 정한 단위와 다르면 같은 필드로 거절하고 아무것도 바꾸지 않습니다. 사전에 없는 재료(unitSource=DEFAULT)도 수정에서는 단위를 고를 수 없습니다(#642, 고르는 것은 재료 추가·영수증 등록 때만). 그 밖의 수정에서는 보내지 않으면 확인하지 않습니다.")
	private IngredientUnit confirmedUnit;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public IngredientCategoryCode getCategoryCode() {
		return categoryCode;
	}

	public void setCategoryCode(IngredientCategoryCode categoryCode) {
		this.categoryCode = categoryCode;
	}

	public StorageLocation getStorage() {
		return storage;
	}

	public void setStorage(StorageLocation storage) {
		this.storage = storage;
	}

	public LocalDate getExpirationDate() {
		return expirationDate;
	}

	public void setExpirationDate(LocalDate expirationDate) {
		this.expirationDate = expirationDate;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public void setAmount(BigDecimal amount) {
		this.amount = amount;
	}

	public Long getPrice() {
		return price;
	}

	@JsonSetter("price")
	public void setPrice(Long price) {
		this.price = price;
		this.priceSpecified = true;
	}

	public IngredientUnit getConfirmedUnit() {
		return confirmedUnit;
	}

	public void setConfirmedUnit(IngredientUnit confirmedUnit) {
		this.confirmedUnit = confirmedUnit;
	}

	public UpdateIngredientCommand toCommand(Long userId, Long ingredientId) {
		// 이름·카테고리를 바꾸면 단위가 다시 정해질 수 있어, 화면이 보여 준 단위를 꼭 받는다(#608).
		// 단위를 확인하기 전 화면(#617 이전 앱)의 요청은 저장하지 않는다
		if ((name != null || categoryCode != null) && confirmedUnit == null) {
			throw new InvalidFieldException("confirmedUnit", IngredientUnitPolicy.UNIT_CONFIRMATION_REQUIRED_MESSAGE);
		}
		return new UpdateIngredientCommand(userId, ingredientId, name, categoryCode, expirationDate, storage,
				priceSpecified ? new PriceChange(price) : null, amount, confirmedUnit);
	}
}
