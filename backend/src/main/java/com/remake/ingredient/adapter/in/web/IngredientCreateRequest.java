package com.remake.ingredient.adapter.in.web;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitPolicy;
import com.remake.ingredient.domain.StorageLocation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 재료 직접 추가 요청. 값 검사는 여기(Bean Validation)와 도메인 두 곳에서 하고, 여기서 막으면 fieldErrors가 붙는다.
 * 단위는 받지 않는다. 서버가 재료명과 카테고리로 정하고, 요청에 unit이 들어와도 읽지 않는다.
 * 대신 화면이 수량과 함께 보여 준 단위(confirmedUnit)를 받아, 서버가 정한 단위와 다르면 저장하지 않고 거절한다(#607).
 * confirmedUnit은 필수다(#608). 단위를 확인하기 전 화면이 보낸 수량이 바뀐 사전 단위로 저장되지 않게 한다.
 * 단, 사전에 없어 기본값 EA로 정해지는 재료(API 14 unitSource=DEFAULT)는 거절하지 않고 confirmedUnit으로 저장한다(#642).
 */
public record IngredientCreateRequest(
		@NotBlank @Size(max = 50)
		@Pattern(regexp = IngredientNameRules.NO_NUL_REGEX, message = IngredientNameRules.NO_NUL_MESSAGE) String name,
		@NotNull IngredientCategoryCode categoryCode,
		@NotNull StorageLocation storage,
		@NotNull LocalDate expirationDate,
		@NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 7, fraction = 3) BigDecimal amount,
		@PositiveOrZero Long price,
		@Schema(description = "화면이 수량과 함께 보여 준 단위(API 14로 받은 값). 필수입니다. 없으면 INVALID_INPUT과 fieldErrors.confirmedUnit으로 거절합니다. 서버가 정한 단위와 다르면 같은 필드로 거절합니다. 단, 사전에 없어 기본값 EA로 정해지는 재료(API 14 unitSource=DEFAULT)는 거절하지 않고 이 단위로 저장합니다.")
		@NotNull(message = IngredientUnitPolicy.UNIT_CONFIRMATION_REQUIRED_MESSAGE) IngredientUnit confirmedUnit) {

	public RegisterIngredientCommand toCommand(Long userId) {
		return new RegisterIngredientCommand(userId, name, categoryCode, storage, expirationDate, null, amount,
				null, price, null, confirmedUnit);
	}
}
