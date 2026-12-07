package com.remake.recipe;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.recipe.application.port.in.SaveRecipeUseCase;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.CustomOptions;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

// GET /api/v1/user/recipes/recent 최근 3일 미저장 생성 레시피 조회 통합 테스트. 기본 시각 2026-03-04 10:00(서울)
class RecentRecipeApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/recipes/recent";
	private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 0);

	@Autowired
	private SaveRecipePort saveRecipePort;

	@Autowired
	private SaveRecipeUseCase saveRecipeUseCase;

	private Long userId;

	@BeforeEach
	void setUp() {
		userId = createUser();
	}

	private MockHttpServletRequestBuilder as(Long id, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, id);
	}

	private Recipe insertRecipe(Long owner, RecipeSource source, String title, LocalDateTime createdAt) {
		CustomOptions options = source == RecipeSource.CUSTOM
				? new CustomOptions(2, List.of(), null, null, null, null, null, List.of())
				: null;
		Recipe saved = transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(owner, source, title, 2,
				15, null, options,
				List.of(new RecipeIngredient(null, "돼지고기", new BigDecimal("200"), RecipeUnit.G),
						new RecipeIngredient(null, "김치", new BigDecimal("150"), RecipeUnit.G),
						new RecipeIngredient(null, "두부", BigDecimal.ONE, RecipeUnit.EA),
						new RecipeIngredient(null, "대파", BigDecimal.ONE, RecipeUnit.BUNCH)),
				List.of("재료를 손질한다.", "볶는다."))));
		jdbcTemplate.update("UPDATE recipes SET created_at = ? WHERE id = ?", Timestamp.valueOf(createdAt), saved.id());
		return saved;
	}

	@Test
	void 최근_3일내_미저장_빠른_커스텀_레시피만_최신순으로_돌려준다() throws Exception {
		Recipe customRecent = insertRecipe(userId, RecipeSource.CUSTOM, "커스텀 김치볶음", NOW.minusHours(2));
		Recipe quickBoundary = insertRecipe(userId, RecipeSource.QUICK, "경계값 레시피", NOW.minusDays(3));
		insertRecipe(userId, RecipeSource.QUICK, "3일 지난 레시피", NOW.minusDays(3).minusMinutes(1));
		insertRecipe(userId, RecipeSource.MEAL_PLAN, "식단표 레시피", NOW.minusHours(1));

		Recipe alreadySaved = insertRecipe(userId, RecipeSource.QUICK, "이미 저장한 레시피", NOW.minusMinutes(30));
		saveRecipeUseCase.save(userId, alreadySaved.id());

		Long otherUserId = createUser();
		insertRecipe(otherUserId, RecipeSource.QUICK, "다른 사용자 레시피", NOW.minusMinutes(10));

		mockMvc.perform(as(userId, get(URL)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.retentionDays").value(3))
				.andExpect(jsonPath("$.items", hasSize(2)))
				.andExpect(jsonPath("$.items[0].recipeId").value(customRecent.id()))
				.andExpect(jsonPath("$.items[0].title").value("커스텀 김치볶음"))
				.andExpect(jsonPath("$.items[0].ingredientSummary").value("돼지고기 · 김치 · 두부"))
				.andExpect(jsonPath("$.items[0].extraIngredientCount").value(1))
				.andExpect(jsonPath("$.items[1].recipeId").value(quickBoundary.id()))
				.andExpect(jsonPath("$.items[1].title").value("경계값 레시피"));
	}

	@Test
	void 최근_미저장_레시피가_없으면_빈_배열을_돌려준다() throws Exception {
		mockMvc.perform(as(userId, get(URL)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.retentionDays").value(3))
				.andExpect(jsonPath("$.items", hasSize(0)));
	}
}
