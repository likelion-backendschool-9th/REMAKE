package com.remake.ingredient.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.ingredient.application.port.in.ConsumeIngredientGroupUseCase;
import com.remake.ingredient.application.port.in.DeleteIngredientUseCase;
import com.remake.ingredient.application.port.in.GetFridgeUseCase;
import com.remake.ingredient.application.port.in.GetIngredientUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientUseCase;
import com.remake.ingredient.application.port.in.UpdateIngredientUseCase;
import com.remake.ingredient.domain.ExpiryStatus;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.StorageLocation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** 냉장고 재료 등록·상세·수정·삭제. 사용자는 항상 로그인한 사용자 본인이고, 다른 사용자의 재료는 404이다. */
@Tag(name = "재료")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@RestController
@RequestMapping("/api/v1/user/ingredients")
@RequiredArgsConstructor
public class IngredientController {

	private final RegisterIngredientUseCase registerIngredientUseCase;
	private final GetIngredientUseCase getIngredientUseCase;
	private final UpdateIngredientUseCase updateIngredientUseCase;
	private final DeleteIngredientUseCase deleteIngredientUseCase;
	private final GetFridgeUseCase getFridgeUseCase;
	private final ConsumeIngredientGroupUseCase consumeIngredientGroupUseCase;

	@Operation(summary = "냉장고 목록", description = "소비기한이 빠른 순입니다. status·storage·categoryCode는 모두 선택이고 없으면 전체입니다. 페이징은 없습니다. 이름·카테고리·보관 위치·단위·소비기한 날짜가 같은 재료는 한 줄로 묶어 amount는 합, id는 가장 먼저 등록된 재료, ingredientIds는 원본 id(등록 순)입니다(#614).")
	@GetMapping
	public FridgeIngredientListResponse list(@LoginUserId Long userId,
			@RequestParam(required = false) ExpiryStatus status,
			@RequestParam(required = false) StorageLocation storage,
			@RequestParam(required = false) IngredientCategoryCode categoryCode) {
		return new FridgeIngredientListResponse(getFridgeUseCase.getFridgeIngredientGroups(userId, status, storage,
				categoryCode).stream()
				.map(FridgeIngredientResponse::from)
				.toList());
	}

	@Operation(summary = "냉장고 요약", description = "재료 전체의 total·danger·soon·ok. 목록과 같이 묶음 하나를 한 개로 셉니다(#614).")
	@GetMapping("/summary")
	public FridgeSummaryResponse summary(@LoginUserId Long userId) {
		return FridgeSummaryResponse.from(getFridgeUseCase.getFridgeSummary(userId));
	}

	@Operation(summary = "재료 직접 추가", description = "단위는 받지 않습니다. 서버가 재료명과 카테고리로 정해 응답의 unit에 줍니다.")
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public IngredientResponse register(@LoginUserId Long userId, @Valid @RequestBody IngredientCreateRequest request) {
		Long id = registerIngredientUseCase.registerIngredient(request.toCommand(userId));
		return IngredientResponse.from(getIngredientUseCase.getIngredient(userId, id));
	}

	@Operation(summary = "재료 상세", description = "같은 재료·같은 소비기한으로 묶인 원본이 있으면 묶음 전체를 한 건으로 줍니다(id는 가장 먼저 등록된 원본, amount는 합, ingredientIds는 원본 id, price는 원본마다 달라 null, #614).")
	@GetMapping("/{id}")
	public IngredientResponse get(@LoginUserId Long userId, @PathVariable Long id) {
		return IngredientResponse.from(getIngredientUseCase.getIngredientGroup(userId, id));
	}

	@Operation(summary = "재료 수정", description = "이름·카테고리·보관 위치·소비기한·가격. 가격은 null을 보내면 지웁니다. 묶인 재료(#614)는 묶음 전체를 고칩니다: 이름·카테고리·보관 위치·소비기한은 모든 원본에 적용하고, amount는 묶음 합계로 받아 줄이면 나중에 등록된 원본부터 줄이고(0이 되면 지움) 늘리면 기록 없는 가장 나중 원본에 더합니다. 묶인 재료의 가격은 고칠 수 없습니다(fieldErrors.price).")
	@PatchMapping("/{id}")
	public IngredientResponse update(@LoginUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody IngredientUpdateRequest request) {
		return IngredientResponse.from(updateIngredientUseCase.updateIngredient(request.toCommand(userId, id)));
	}

	@Operation(summary = "재료 사용·폐기", description = "USED(사용했어요)·DISCARDED(버렸어요)와 뺄 양. 남은 양이 0이 되면 재료가 지워지고(deleted=true) 기록은 이름·단위와 함께 남습니다. 버린 재료는 가격에 비례한 금액(costAmount)을 기록에 남깁니다. 목록에서 묶인 재료면 같은 묶음의 원본을 먼저 등록된 것부터 빼고, remainingAmount는 묶음에 남은 양의 합입니다(#614).")
	@PostMapping("/{id}/consume")
	public IngredientConsumeResponse consume(@LoginUserId Long userId, @PathVariable Long id,
			@Valid @RequestBody IngredientConsumeRequest request) {
		return IngredientConsumeResponse.from(
				consumeIngredientGroupUseCase.consumeIngredientGroup(request.toCommand(userId, id)));
	}

	@Operation(summary = "재료 삭제", description = "묶인 재료(#614)는 묶음의 원본을 모두 지웁니다.")
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@LoginUserId Long userId, @PathVariable Long id) {
		deleteIngredientUseCase.deleteIngredient(userId, id);
	}
}
