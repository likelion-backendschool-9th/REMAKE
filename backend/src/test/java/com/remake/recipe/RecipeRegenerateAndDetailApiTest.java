package com.remake.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.recipe.application.port.out.GeneratedRecipe;
import com.remake.recipe.application.port.out.RecipeAiRequest;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.CustomOptions;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.recipe.domain.Taste;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.AllergenCode;

// API 29 다시 받기, API 30 상세. Gemini 어댑터는 가짜. 기본 시각 2026-03-04 10:00(서울)
class RecipeRegenerateAndDetailApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/recipes/";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Autowired
	private SaveRecipePort saveRecipePort;

	private Long userId;

	@BeforeEach
	void setUp() {
		userId = createUser();
	}

	private MockHttpServletRequestBuilder as(Long id, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, id);
	}

	private Long fridge(String category, String name) {
		return createIngredient(userId, category, name, TODAY.plusDays(5));
	}

	private Recipe saveRecipe(Long owner, RecipeSource source, CustomOptions options) {
		return transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(owner, source, "계란말이", 2, 10,
				"약불", options, List.of(new RecipeIngredient(null, "계란", new BigDecimal("3"), RecipeUnit.EA),
						new RecipeIngredient(null, "소금", null, RecipeUnit.TO_TASTE)),
				List.of("푼다.", "만다."))));
	}

	private static GeneratedRecipe aiRecipe(Long... fridgeIds) {
		List<GeneratedRecipe.Ingredient> ingredients = new java.util.ArrayList<>();
		for (Long id : fridgeIds) {
			ingredients.add(new GeneratedRecipe.Ingredient(id, "재료" + id, BigDecimal.ONE, "EA"));
		}
		return new GeneratedRecipe("새 레시피", 20, null, ingredients, List.of("만든다."));
	}

	private RecipeAiRequest sentRequest() {
		ArgumentCaptor<RecipeAiRequest> captor = ArgumentCaptor.forClass(RecipeAiRequest.class);
		verify(geminiRecipeAdapter).generate(captor.capture());
		return captor.getValue();
	}

	@Test
	void 상세는_내_레시피를_재료_순서와_단계_번호로_돌려준다() throws Exception {
		Recipe recipe = saveRecipe(userId, RecipeSource.QUICK, null);

		mockMvc.perform(as(userId, get(URL + recipe.id())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(recipe.id()))
				.andExpect(jsonPath("$.title").value("계란말이"))
				.andExpect(jsonPath("$.servings").value(2))
				.andExpect(jsonPath("$.cookMinutes").value(10))
				.andExpect(jsonPath("$.tips").value("약불"))
				.andExpect(jsonPath("$.ingredients[0].name").value("계란"))
				.andExpect(jsonPath("$.ingredients[0].amount").value(3))
				.andExpect(jsonPath("$.ingredients[0].unit").value("EA"))
				.andExpect(jsonPath("$.ingredients[1].unit").value("TO_TASTE"))
				.andExpect(jsonPath("$.steps[0].stepNo").value(1))
				.andExpect(jsonPath("$.steps[1].content").value("만다."))
				.andExpect(jsonPath("$.saved").value(false))
				.andExpect(jsonPath("$.favorite").value(false))
				.andExpect(jsonPath("$.shareable").value(true));
	}

	@Test
	void 상세의_재료_have는_냉장고_보유_여부를_공유_상세와_같은_규칙으로_돌려준다() throws Exception {
		fridge("DAIRY_EGG", "계란");
		createIngredient(userId, "SEASONING", "소금", TODAY.minusDays(1));
		Recipe recipe = transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(userId,
				RecipeSource.QUICK, "계란국", 2, 15, null, null,
				List.of(new RecipeIngredient(null, "계란", new BigDecimal("2"), RecipeUnit.EA),
						new RecipeIngredient(null, "대파", new BigDecimal("1"), RecipeUnit.EA),
						new RecipeIngredient(null, "물", new BigDecimal("500"), RecipeUnit.ML),
						new RecipeIngredient(null, "소금", null, RecipeUnit.TO_TASTE)),
				List.of("끓인다."))));

		mockMvc.perform(as(userId, get(URL + recipe.id())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ingredients[0].have").value(true))
				.andExpect(jsonPath("$.ingredients[1].have").value(false))
				.andExpect(jsonPath("$.ingredients[2].have").value(true))
				.andExpect(jsonPath("$.ingredients[3].have").value(false));
	}

	@Test
	void 상세의_재료_have는_남의_냉장고를_보지_않는다() throws Exception {
		Recipe recipe = saveRecipe(userId, RecipeSource.QUICK, null);
		createIngredient(createUser(), "DAIRY_EGG", "계란", TODAY.plusDays(5));

		mockMvc.perform(as(userId, get(URL + recipe.id())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.ingredients[0].have").value(false));
	}

	@Test
	void 다시_받기_응답의_재료_have도_지금_냉장고_기준이다() throws Exception {
		// 냉장고에 없는 재료(파)를 쓰려면 재료 보충이 켜져 있어야 한다(꺼져 있으면 재료 1개로는 NO_INGREDIENTS)
		jdbcTemplate.update("UPDATE users SET recipe_supplement_enabled = true WHERE id = ?", userId);
		Long egg = fridge("DAIRY_EGG", "재료 계란");
		Recipe original = saveRecipe(userId, RecipeSource.QUICK, null);
		when(geminiRecipeAdapter.generate(any())).thenReturn(new GeneratedRecipe("새 레시피", 20, null,
				List.of(new GeneratedRecipe.Ingredient(egg, "재료 계란", BigDecimal.ONE, "EA"),
						new GeneratedRecipe.Ingredient(null, "파", BigDecimal.ONE, "EA", "VEGETABLE")),
				List.of("만든다.")));

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredients[0].have").value(true))
				.andExpect(jsonPath("$.ingredients[1].have").value(false));
	}

	@Test
	void 다시_받기_뒤_보유_여부_조회가_실패해도_성공으로_응답하고_have만_비운다() throws Exception {
		Long egg = fridge("DAIRY_EGG", "계란");
		Long onion = fridge("VEGETABLE", "양파");
		Recipe original = saveRecipe(userId, RecipeSource.QUICK, null);
		when(geminiRecipeAdapter.generate(any())).thenReturn(aiRecipe(egg, onion));
		doThrow(new IllegalStateException("조회 실패")).when(recipeIngredientHave).getHaveFlags(any(), any());

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("새 레시피"))
				.andExpect(jsonPath("$.ingredients[0].have").value(nullValue()))
				.andExpect(jsonPath("$.ingredients[1].have").value(nullValue()));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM recipes WHERE user_id = ?", Integer.class,
				userId)).as("응답한 새 레시피는 저장돼 있다").isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", Integer.class,
				userId)).as("횟수는 한 번만 쓴다").isEqualTo(1);
	}

	@Test
	void 상세는_없거나_남의_레시피면_404다() throws Exception {
		Recipe others = saveRecipe(createUser(), RecipeSource.QUICK, null);

		mockMvc.perform(as(userId, get(URL + others.id())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
		mockMvc.perform(as(userId, get(URL + 999999)))
				.andExpect(status().isNotFound());
	}

	@Test
	void 재료_보충이_꺼져_있을_때_다시_받기_결과가_냉장고_재료를_2개_미만_쓰면_저장과_차감_없이_NO_INGREDIENTS다() throws Exception {
		// 12/1 화면 테스트: 돼지고기·감자 + 알레르기 PORK로 만든 커스텀을 다시 받기하면 감자 하나로만 만들어 횟수가 깎였다
		Long pork = fridge("MEAT", "돼지고기");
		Long potato = fridge("VEGETABLE", "감자");
		CustomOptions options = new CustomOptions(3, List.of(pork, potato), null, null, null, null, null,
				List.of(AllergenCode.PORK));
		Recipe original = saveRecipe(userId, RecipeSource.CUSTOM, options);
		when(geminiRecipeAdapter.generate(any())).thenReturn(aiRecipe(potato));

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("NO_INGREDIENTS"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM recipes WHERE user_id = ?", Integer.class,
				userId)).as("원래 레시피만 남는다").isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", Integer.class,
				userId)).isZero();
	}

	@Test
	void 커스텀_다시_받기는_저장해_둔_선택값으로_만들고_없어진_재료는_뺀다() throws Exception {
		Long egg = fridge("DAIRY_EGG", "계란");
		Long onion = fridge("VEGETABLE", "양파");
		Long gone = fridge("MEAT", "다 먹은 고기");
		CustomOptions options = new CustomOptions(3, List.of(egg, onion, gone), Taste.SPICY, null, null, null, null,
				List.of(AllergenCode.SHRIMP));
		Recipe original = saveRecipe(userId, RecipeSource.CUSTOM, options);
		jdbcTemplate.update("DELETE FROM ingredients WHERE id = ?", gone);
		when(geminiRecipeAdapter.generate(any())).thenReturn(aiRecipe(egg, onion));

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.title").value("새 레시피"))
				.andExpect(jsonPath("$.servings").value(3));

		RecipeAiRequest sent = sentRequest();
		assertThat(sent.source()).isEqualTo(RecipeSource.CUSTOM);
		assertThat(sent.servings()).isEqualTo(3);
		assertThat(sent.customOptions().taste()).isEqualTo(Taste.SPICY);
		assertThat(sent.excludedAllergenCodes()).containsExactly(AllergenCode.SHRIMP);
		assertThat(sent.fridgeIngredients()).extracting(RecipeAiRequest.FridgeItem::ingredientId)
				.containsExactly(egg, onion);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM recipes WHERE user_id = ?", Integer.class,
				userId)).as("원래 레시피는 남고 새 레시피가 생긴다").isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", Integer.class,
				userId)).isEqualTo(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties->>'is_regenerated' FROM events WHERE event_name = 'recipe_generated' AND user_id = ?",
				String.class, userId)).isEqualTo("true");
	}

	@Test
	void 빠른_다시_받기는_지금의_냉장고로_만든다() throws Exception {
		Recipe original = saveRecipe(userId, RecipeSource.QUICK, null);
		Long egg = fridge("DAIRY_EGG", "계란");
		Long onion = fridge("VEGETABLE", "양파");
		when(geminiRecipeAdapter.generate(any())).thenReturn(aiRecipe(egg, onion));

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isCreated());

		RecipeAiRequest sent = sentRequest();
		assertThat(sent.source()).isEqualTo(RecipeSource.QUICK);
		assertThat(sent.customOptions()).isNull();
		assertThat(sent.fridgeIngredients()).extracting(RecipeAiRequest.FridgeItem::ingredientId)
				.containsExactly(egg, onion);
	}

	@Test
	void 다시_받기도_하루_횟수를_다_썼으면_AI를_부르지_않고_429와_details를_준다() throws Exception {
		fridge("DAIRY_EGG", "계란");
		fridge("VEGETABLE", "양파");
		Recipe original = saveRecipe(userId, RecipeSource.QUICK, null);
		for (int i = 0; i < 2; i++) {
			jdbcTemplate.update("INSERT INTO usage_logs (user_id, type, created_at) VALUES (?, 'RECIPE', ?)", userId,
					LocalDateTime.of(2026, 3, 4, 9, i));
		}

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("GENERATION_LIMIT_EXCEEDED"))
				.andExpect(jsonPath("$.details.remaining").value(0))
				.andExpect(jsonPath("$.details.resetsAt").exists());

		verify(geminiRecipeAdapter, never()).generate(any());
	}

	@Test
	void 다시_받기에서_AI가_실패하면_502이고_새_레시피를_저장하지_않고_차감하지_않는다() throws Exception {
		fridge("DAIRY_EGG", "계란");
		fridge("VEGETABLE", "양파");
		Recipe original = saveRecipe(userId, RecipeSource.QUICK, null);
		when(geminiRecipeAdapter.generate(any())).thenThrow(new BusinessException(ErrorCode.AI_UPSTREAM_ERROR));

		mockMvc.perform(as(userId, post(URL + original.id() + "/regenerate")))
				.andExpect(status().isBadGateway())
				.andExpect(jsonPath("$.code").value("AI_UPSTREAM_ERROR"));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM recipes WHERE user_id = ?", Integer.class,
				userId)).as("원래 레시피만 남는다").isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM usage_logs WHERE user_id = ?", Integer.class,
				userId)).isZero();
	}

	@Test
	void 다시_받기는_남의_레시피면_404이고_식단표_레시피는_400이다() throws Exception {
		Recipe others = saveRecipe(createUser(), RecipeSource.QUICK, null);
		Recipe mealPlan = saveRecipe(userId, RecipeSource.MEAL_PLAN, null);

		mockMvc.perform(as(userId, post(URL + others.id() + "/regenerate")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
		mockMvc.perform(as(userId, post(URL + mealPlan.id() + "/regenerate")))
				.andExpect(status().isBadRequest());
		verify(geminiRecipeAdapter, never()).generate(any());
	}
}
