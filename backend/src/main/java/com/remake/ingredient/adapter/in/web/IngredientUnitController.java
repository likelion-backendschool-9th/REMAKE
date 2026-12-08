package com.remake.ingredient.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategoryCode;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

/** 재료명에 맞는 단위를 서버가 정해 알려 주는 API 14. 단위를 저장하지 않고 조회만 한다. */
@Tag(name = "재료 단위")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/user/ingredient-units")
@RequiredArgsConstructor
public class IngredientUnitController {

	private final ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;
	private final GetIngredientCatalogUseCase getIngredientCatalogUseCase;

	// 이름과 카테고리로 저장(15·16·21)과 같은 규칙을 써서, 미리 본 단위와 저장되는 단위가 같게 한다.
	// 카테고리는 선택이다. 없으면 사전 이름과 정확히 같을 때만 사전 단위이고 아니면 EA이다.
	@Operation(summary = "재료명에 맞는 단위", description = "재료명(필수)과 카테고리(선택)로 단위를 알려 줍니다. 재료 저장과 같은 규칙입니다. "
			+ "카테고리를 넣으면 저장될 단위와 같고, 없으면 사전 이름과 정확히 같을 때만 사전 단위, 아니면 EA입니다. "
			+ "이름이나 카테고리가 바뀌면 다시 부릅니다. unitSource는 사전에서 찾은 단위면 CATALOG, 사전에 없어 기본값 EA로 정했으면 DEFAULT입니다. "
			+ "imageUrl은 사전 이름과 정확히 같을 때 그 재료 이미지(등록하면 저장될 이미지)이고, 아니면 null이라 화면이 카테고리 이미지를 씁니다.")
	@GetMapping
	public IngredientUnitResponse getUnit(
			@RequestParam(required = false) @Pattern(regexp = IngredientNameRules.NO_NUL_REGEX, message = IngredientNameRules.NO_NUL_MESSAGE) String name,
			@RequestParam(required = false) IngredientCategoryCode categoryCode) {
		var resolved = resolveIngredientUnitUseCase.resolve(name, categoryCode);
		// 등록(#542)과 같이 앞뒤 공백만 뺀 이름이 사전과 정확히 같을 때만 개별 이미지를 알려 준다.
		String imageUrl = getIngredientCatalogUseCase.findCatalogItemByName(name)
				.map(IngredientCatalogItem::imageUrl)
				.filter(url -> !url.isBlank())
				.orElse(null);
		return IngredientUnitResponse.from(resolved, imageUrl);
	}
}
