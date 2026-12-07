package com.remake.recipe.adapter.in.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.remake.global.config.OpenApiConfig;
import com.remake.global.web.LoginUserId;
import com.remake.recipe.application.port.in.CookRecipeUseCase;
import com.remake.recipe.application.port.in.GenerateRecipeUseCase;
import com.remake.recipe.application.port.in.GetRecentRecipesUseCase;
import com.remake.recipe.application.port.in.GetRecipeIngredientHaveUseCase;
import com.remake.recipe.application.port.in.GetRecipeUseCase;
import com.remake.recipe.application.port.in.GetRecipeUseCase.RecipeDetail;
import com.remake.recipe.application.port.in.RegenerateRecipeUseCase;
import com.remake.recipe.application.port.in.SynthesizeRecipeStepSpeechUseCase;
import com.remake.recipe.domain.Recipe;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** AI 레시피. 사용자는 항상 로그인한 사용자 본인이다. */
@Tag(name = "레시피")
@SecurityRequirement(name = OpenApiConfig.COOKIE_AUTH)
@Slf4j
@RestController
@RequestMapping("/api/v1/user/recipes")
@RequiredArgsConstructor
public class RecipeController {

	private final GenerateRecipeUseCase generateRecipeUseCase;
	private final RegenerateRecipeUseCase regenerateRecipeUseCase;
	private final GetRecipeUseCase getRecipeUseCase;
	private final GetRecentRecipesUseCase getRecentRecipesUseCase;
	private final GetRecipeIngredientHaveUseCase getRecipeIngredientHaveUseCase;
	private final CookRecipeUseCase cookRecipeUseCase;
	private final SynthesizeRecipeStepSpeechUseCase synthesizeRecipeStepSpeechUseCase;

	@Operation(summary = "레시피 생성", description = """
			빠른 생성은 냉장고 재료와 가구원 수, 커스텀은 고른 옵션으로 만듭니다. 한 번에 응답하고(최대 60초) 성공할 때만 하루 횟수를 차감합니다.
			재료 보충이 꺼져 있으면 내 재료로만 만들고, 양념을 뺀 재료가 2개 미만이면 NO_INGREDIENTS(422)입니다.
			AI 오류·시간 초과·형식 오류는 한 번 다시 시도한 뒤 실패합니다.""")
	@PostMapping("/generate")
	@ResponseStatus(HttpStatus.CREATED)
	public RecipeDetailResponse generate(@LoginUserId Long userId, @Valid @RequestBody GenerateRecipeRequest request) {
		Recipe recipe = generateRecipeUseCase.generate(userId, request.toCommand());
		return RecipeDetailResponse.from(recipe, haveFlagsAfterGeneration(userId, recipe));
	}

	@Operation(summary = "레시피 다시 받기", description = """
			같은 조건으로 새 레시피를 만듭니다. 언제든 누를 수 있고 하루 횟수를 1회 씁니다(성공할 때만). 원래 레시피는 그대로 남습니다.
			커스텀에서 고른 재료 중 그 사이 없어진 재료는 빼고 만듭니다.""")
	@PostMapping("/{id}/regenerate")
	@ResponseStatus(HttpStatus.CREATED)
	public RecipeDetailResponse regenerate(@LoginUserId Long userId, @PathVariable Long id) {
		Recipe recipe = regenerateRecipeUseCase.regenerate(userId, id);
		return RecipeDetailResponse.from(recipe, haveFlagsAfterGeneration(userId, recipe));
	}

	@Operation(summary = "최근 생성한 미저장 레시피 목록", description = """
			저장 버튼을 누르지 않고 나온 내 빠른·커스텀 생성 레시피 중 최근 3일(72시간) 이내 항목을 최신순으로 돌려줍니다.
			이미 저장한 레시피와 식단표(MEAL_PLAN) 레시피는 빠집니다.""")
	@GetMapping("/recent")
	public RecentRecipesResponse recent(@LoginUserId Long userId) {
		return RecentRecipesResponse.from(getRecentRecipesUseCase.getRecentRecipes(userId));
	}

	@Operation(summary = "레시피 상세", description = "내가 만들었거나 저장한 레시피(저장한 공유 레시피 포함)만 볼 수 있습니다. 그 밖은 RECIPE_NOT_FOUND(404)입니다.")
	@GetMapping("/{id}")
	public RecipeDetailResponse detail(@LoginUserId Long userId, @PathVariable Long id) {
		RecipeDetail detail = getRecipeUseCase.getRecipe(userId, id);
		return RecipeDetailResponse.from(detail, getRecipeIngredientHaveUseCase.getHaveFlags(userId, detail.recipe()));
	}

	@Operation(summary = "조리 단계 음성", description = """
			조리 단계 하나를 MP3로 읽어 줍니다. stepNo는 1부터 시작하고 범위를 벗어나면 INVALID_INPUT(400)입니다.
			내가 만들었거나 저장한 레시피만 가능하고 그 밖은 RECIPE_NOT_FOUND(404)입니다.
			음성 서버 오류는 AI_UPSTREAM_ERROR(502), 시간 초과는 AI_TIMEOUT(504)이며 화면은 브라우저 음성으로 대신 읽습니다.""")
	@GetMapping(value = "/{id}/steps/{stepNo}/speech", produces = "audio/mpeg")
	public ResponseEntity<byte[]> stepSpeech(@LoginUserId Long userId, @PathVariable Long id,
			@PathVariable int stepNo) {
		byte[] audio = synthesizeRecipeStepSpeechUseCase.synthesize(userId, id, stepNo);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType("audio/mpeg"))
				.header("Cache-Control", "private, max-age=3600")
				.body(audio);
	}

	@Operation(summary = "요리 후 차감 미리보기", description = """
			레시피 재료 중 내 냉장고에 있는 재료와 차감 예정량(냉장고 단위)을 돌려줍니다. 같은 이름의 소비기한이 남은 재료 중 단위를 환산할 수 있는 행을 우선 고르고, 여럿이면 소비기한이 가장 빠른 것을 고릅니다(환산 가능한 행이 없으면 소비기한이 가장 빠른 행).
			같은 종류(무게·부피)끼리는 정확히 환산(큰술 15·작은술 5·컵 200ml, approximate=false)하고, 재료 계량 환산표에 g/ml 값이 있는 재료의 부피↔무게는 근사 환산(approximate=true)합니다. 바꿀 수 없으면 amount는 null입니다(사용자가 직접 정함).
			물·꼬집·약간은 빠집니다. 식단 칸에서 열었는지(mealPlanSlotId)와 관계없이 같은 결과입니다.""")
	@GetMapping("/{id}/cook-preview")
	public CookPreviewResponse cookPreview(@LoginUserId Long userId, @PathVariable Long id) {
		return CookPreviewResponse.from(cookRecipeUseCase.preview(userId, id));
	}

	@Operation(summary = "요리 완료", description = """
			체크한 재료만 사용으로 차감합니다. 하나라도 실패하면 아무것도 바뀌지 않습니다. 빈 목록이면 차감 없이 요리 완료만 남깁니다.
			내 재료가 아니거나 양이 0 이하이거나 같은 재료가 두 번 오면 COOK_ITEM_INVALID, 남은 양보다 많으면 INSUFFICIENT_QUANTITY입니다.
			오늘 식단 칸에서 열었으면(mealPlanSlotId) 그 칸을 요리 완료로 표시합니다.""")
	@PostMapping("/{id}/cook")
	public CookResponse cook(@LoginUserId Long userId, @PathVariable Long id, @Valid @RequestBody CookRequest request) {
		return new CookResponse(cookRecipeUseCase.cook(userId, id, request.toItems(), request.mealPlanSlotId()));
	}

	/**
	 * 생성·다시 받기(API 28·29) 응답의 재료 보유 여부. 이 시점에는 레시피 저장과 횟수 차감이 이미 커밋됐다.
	 * 조회 실패를 그대로 던지면 레시피와 차감은 남았는데 사용자는 실패를 보고 다시 시도해 횟수를 또 쓴다.
	 * 그래서 실패해도 생성 응답은 성공으로 돌려주고 have만 null(모름)로 둔다. 화면은 빨간 테두리 없이 보인다.
	 */
	private List<Boolean> haveFlagsAfterGeneration(Long userId, Recipe recipe) {
		try {
			return getRecipeIngredientHaveUseCase.getHaveFlags(userId, recipe);
		} catch (RuntimeException e) {
			log.warn("레시피 재료 보유 여부 조회 실패, have 없이 응답 userId={} recipeId={}", userId, recipe.id(), e);
			return null;
		}
	}
}
