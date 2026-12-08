package com.remake.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.recipe.application.port.in.GetRecipeListItemsUseCase;
import com.remake.recipe.application.port.in.RecipeListItem;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.CustomOptions;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

// API 33~37 저장 목록·저장·저장 취소·즐겨찾기와 상세(30)의 saved·favorite·shareable. 기본 시각 2026-03-04 10:00(서울)
class SavedRecipeApiTest extends IntegrationTestSupport {

	private static final String SAVED_URL = "/api/v1/user/saved-recipes";
	private static final String RECIPE_URL = "/api/v1/user/recipes/";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	@Autowired
	private SaveRecipePort saveRecipePort;
	@Autowired
	private GetRecipeListItemsUseCase getRecipeListItemsUseCase;

	private Long userId;

	@BeforeEach
	void setUp() {
		userId = createUser();
	}

	private MockHttpServletRequestBuilder as(Long id, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, id);
	}

	/** 재료는 이름만 다르고 양은 1개. "물"은 ML, 나머지는 EA */
	private Long recipe(Long owner, String title, String... ingredientNames) {
		return recipeWithSource(owner, RecipeSource.QUICK, title, ingredientNames);
	}

	private Long recipeWithSource(Long owner, RecipeSource source, String title, String... ingredientNames) {
		List<RecipeIngredient> ingredients = Arrays.stream(ingredientNames)
				.map(name -> new RecipeIngredient(null, name, BigDecimal.ONE, "물".equals(name) ? RecipeUnit.ML
						: RecipeUnit.EA))
				.toList();
		CustomOptions options = source == RecipeSource.CUSTOM
				? new CustomOptions(2, List.of(), null, null, null, null, null, List.of())
				: null;
		Long id = transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(owner, source,
				title, 1, 10, null, options, ingredients, List.of("만든다.")))).id();
		jdbcTemplate.update("UPDATE recipes SET created_at = ? WHERE id = ?", LocalDateTime.now(clock), id);
		return id;
	}

	private void setRecipeCreatedAt(Long recipeId, LocalDateTime createdAt) {
		jdbcTemplate.update("UPDATE recipes SET created_at = ? WHERE id = ?", createdAt, recipeId);
	}

	private ResultActions save(Long recipeId) throws Exception {
		return mockMvc.perform(as(userId, put(SAVED_URL + "/" + recipeId)));
	}

	private ResultActions list(String query) throws Exception {
		return mockMvc.perform(as(userId, get(SAVED_URL + query)));
	}

	/** 공유 영역의 공유 레시피 저장(API 53)처럼 남의 레시피를 내 저장 목록에 넣는다 */
	private void saveSharedDirectly(Long recipeId) {
		jdbcTemplate.update("INSERT INTO saved_recipes (user_id, recipe_id, is_favorite, saved_at) VALUES (?, ?, false, ?)",
				userId, recipeId, LocalDateTime.now(clock));
	}

	private int savedRows() {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM saved_recipes WHERE user_id = ?", Integer.class,
				userId);
	}

	@Test
	void 저장은_다시_보내도_같은_결과이고_처음_저장에만_이벤트를_남긴다() throws Exception {
		Long recipeId = recipe(userId, "계란말이", "계란");
		// 계란이 냉장고에 있어 부족 재료가 없다(장바구니 담기는 아래 다른 테스트에서 본다)
		createIngredient(userId, "DAIRY_EGG", "계란", TODAY.plusDays(3));

		save(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.saved").value(true))
				.andExpect(jsonPath("$.cartAddedCount").value(0));
		save(recipeId).andExpect(status().isOk())
				.andExpect(jsonPath("$.saved").value(true));

		assertThat(savedRows()).isEqualTo(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForList(
				"SELECT properties::text FROM events WHERE event_name = 'recipe_saved' AND user_id = ?", String.class,
				userId)).singleElement().asString()
				.contains("\"recipe_id\": " + recipeId, "\"save_source\": \"own\"", "\"cart_added_count\": 0");
	}

	@Test
	void 남의_레시피나_없는_레시피는_저장할_수_없다() throws Exception {
		Long others = recipe(createUser(), "남의 레시피", "계란");

		save(others).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
		save(999999L).andExpect(status().isNotFound());
		assertThat(savedRows()).isZero();
	}

	@Test
	void 즐겨찾기와_저장_취소는_저장_상태에_따라_동작하고_상세에_반영된다() throws Exception {
		Long recipeId = recipe(userId, "계란말이", "계란");
		Long others = recipe(createUser(), "남의 레시피", "계란");

		// 저장하지 않은 내 레시피는 즐겨찾기 끄기·저장 취소가 SAVED_RECIPE_NOT_FOUND
		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + recipeId + "/favorite")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SAVED_RECIPE_NOT_FOUND"));
		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + recipeId)))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("SAVED_RECIPE_NOT_FOUND"));
		// 남의 미저장 레시피와 없는 레시피는 즐겨찾기 켜기도 RECIPE_NOT_FOUND
		mockMvc.perform(as(userId, put(SAVED_URL + "/" + others + "/favorite")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));
		mockMvc.perform(as(userId, put(SAVED_URL + "/999999/favorite")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("RECIPE_NOT_FOUND"));

		save(recipeId);
		mockMvc.perform(as(userId, put(SAVED_URL + "/" + recipeId + "/favorite")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.favorite").value(true));
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId)))
				.andExpect(jsonPath("$.saved").value(true))
				.andExpect(jsonPath("$.favorite").value(true));

		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + recipeId + "/favorite")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.favorite").value(false));
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId)))
				.andExpect(jsonPath("$.saved").value(true))
				.andExpect(jsonPath("$.favorite").value(false));

		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + recipeId)))
				.andExpect(status().isOk());
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.saved").value(false));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM recipes WHERE id = ?", Integer.class, recipeId))
				.as("저장 취소는 레시피 원본을 지우지 않는다").isEqualTo(1);
	}

	@Test
	void 저장하지_않은_내_레시피를_즐겨찾기하면_자동_저장되고_장바구니와_이벤트가_반영된다() throws Exception {
		Long recipeId = recipeWith(userId,
				new RecipeIngredient(null, "양파", BigDecimal.ONE, RecipeUnit.EA, IngredientCategoryCode.VEGETABLE));

		mockMvc.perform(as(userId, put(SAVED_URL + "/" + recipeId + "/favorite")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.favorite").value(true));

		assertThat(savedRows()).isEqualTo(1);
		assertThat(cartRows()).containsExactly("양파:1:EA:VEGETABLE");
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.saved").value(true))
				.andExpect(jsonPath("$.favorite").value(true));
		list("").andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].recipeId").value(recipeId))
				.andExpect(jsonPath("$.content[0].saved").value(true))
				.andExpect(jsonPath("$.content[0].favorite").value(true))
				.andExpect(jsonPath("$.content[0].expiresAt").doesNotExist());

		// 이미 저장된 상태에서 다시 즐겨찾기 켜도 중복 저장·장바구니·이벤트 없음
		mockMvc.perform(as(userId, put(SAVED_URL + "/" + recipeId + "/favorite")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.favorite").value(true));
		assertThat(savedRows()).isEqualTo(1);
		assertThat(cartRows()).hasSize(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForList(
				"SELECT properties::text FROM events WHERE event_name = 'recipe_saved' AND user_id = ?", String.class,
				userId)).singleElement().asString()
				.contains("\"recipe_id\": " + recipeId, "\"save_source\": \"own\"", "\"cart_added_count\": 1");
	}

	@Test
	void 저장_목록은_재료_요약과_정렬과_즐겨찾기_필터와_페이지를_준다() throws Exception {
		Long first = recipe(userId, "떡만두 미역국", "미역", "냉동 만두", "계란", "떡");
		Long second = recipe(userId, "계란말이", "계란");
		Long third = recipe(userId, "양파볶음", "양파", "간장");
		Long expiredUnsaved = recipe(userId, "3일 지난 미저장 레시피", "계란");
		setRecipeCreatedAt(expiredUnsaved, LocalDateTime.now(clock).minusDays(4));
		save(first);
		clock.advance(Duration.ofMinutes(1));
		save(second);
		clock.advance(Duration.ofMinutes(1));
		save(third);
		mockMvc.perform(as(userId, put(SAVED_URL + "/" + first + "/favorite")));

		list("").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(3))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content.length()").value(3))
				.andExpect(jsonPath("$.content[0].recipeId").value(third))
				.andExpect(jsonPath("$.content[0].ingredientSummary").value("양파 · 간장"))
				.andExpect(jsonPath("$.content[0].extraIngredientCount").value(0))
				.andExpect(jsonPath("$.content[0].saved").value(true))
				.andExpect(jsonPath("$.content[0].expiresAt").doesNotExist())
				.andExpect(jsonPath("$.content[2].title").value("떡만두 미역국"))
				.andExpect(jsonPath("$.content[2].ingredientSummary").value("미역 · 냉동 만두 · 계란"))
				.andExpect(jsonPath("$.content[2].extraIngredientCount").value(1))
				.andExpect(jsonPath("$.content[2].favorite").value(true))
				.andExpect(jsonPath("$.content[2].saved").value(true))
				.andExpect(jsonPath("$.hasNext").value(false));

		list("?sort=SAVED_ASC&size=2")
				.andExpect(jsonPath("$.content[0].recipeId").value(first))
				.andExpect(jsonPath("$.content[1].recipeId").value(second))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.hasNext").value(true));

		list("?filter=FAVORITE")
				.andExpect(jsonPath("$.totalCount").value(3))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].recipeId").value(first));
	}

	@Test
	void 저장하지_않은_레시피는_3일간_전체와_미저장_목록에_섞여_보이고_식단표와_3일_지난_레시피는_제외된다() throws Exception {
		LocalDateTime base = LocalDateTime.now(clock);
		Long savedOld = recipe(userId, "오래된 저장", "양파");
		save(savedOld);
		mockMvc.perform(as(userId, put(SAVED_URL + "/" + savedOld + "/favorite")));

		clock.advance(Duration.ofMinutes(1));
		Long unsavedQuick = recipeWithSource(userId, RecipeSource.QUICK, "빠른 미저장", "두부", "김치");

		clock.advance(Duration.ofMinutes(1));
		Long unsavedCustom = recipeWithSource(userId, RecipeSource.CUSTOM, "커스텀 미저장", "돼지고기");
		// 식단표 미저장 레시피는 #682 확정대로 목록에서 제외
		recipeWithSource(userId, RecipeSource.MEAL_PLAN, "식단표 미저장", "계란");
		// 남의 미저장 레시피는 제외
		recipeWithSource(createUser(), RecipeSource.QUICK, "남의 미저장", "계란");

		clock.advance(Duration.ofMinutes(1));
		Long savedNew = recipe(userId, "최신 저장", "감자");
		save(savedNew);

		clock.advance(Duration.ofMinutes(1));
		// 저장한 식단표 레시피는 보통 저장 줄로 포함
		Long savedMealPlan = recipeWithSource(userId, RecipeSource.MEAL_PLAN, "저장한 식단표", "당근");
		save(savedMealPlan);

		LocalDateTime now = LocalDateTime.now(clock);
		// 정확히 72시간 전은 포함, 72시간 1초 전은 만료로 제외
		Long boundaryUnsaved = recipeWithSource(userId, RecipeSource.QUICK, "경계 미저장", "마늘");
		setRecipeCreatedAt(boundaryUnsaved, now.minusDays(3));
		Long expiredUnsaved = recipeWithSource(userId, RecipeSource.QUICK, "만료 미저장", "버섯");
		setRecipeCreatedAt(expiredUnsaved, now.minusDays(3).minusSeconds(1));

		// 전체 최신순: savedMealPlan > savedNew > unsavedCustom > unsavedQuick > savedOld > boundaryUnsaved (총 6건)
		list("").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(6))
				.andExpect(jsonPath("$.totalElements").value(6))
				.andExpect(jsonPath("$.content[0].recipeId").value(savedMealPlan))
				.andExpect(jsonPath("$.content[0].saved").value(true))
				.andExpect(jsonPath("$.content[0].expiresAt").doesNotExist())
				.andExpect(jsonPath("$.content[1].recipeId").value(savedNew))
				.andExpect(jsonPath("$.content[1].saved").value(true))
				.andExpect(jsonPath("$.content[2].recipeId").value(unsavedCustom))
				.andExpect(jsonPath("$.content[2].saved").value(false))
				.andExpect(jsonPath("$.content[2].favorite").value(false))
				.andExpect(jsonPath("$.content[2].expiresAt").isNotEmpty())
				.andExpect(jsonPath("$.content[3].recipeId").value(unsavedQuick))
				.andExpect(jsonPath("$.content[3].saved").value(false))
				.andExpect(jsonPath("$.content[4].recipeId").value(savedOld))
				.andExpect(jsonPath("$.content[4].saved").value(true))
				.andExpect(jsonPath("$.content[5].recipeId").value(boundaryUnsaved))
				.andExpect(jsonPath("$.content[5].saved").value(false));

		// 전체 오래된 순 페이징(3개씩)
		list("?sort=SAVED_ASC&size=3&page=0").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(6))
				.andExpect(jsonPath("$.hasNext").value(true))
				.andExpect(jsonPath("$.content[0].recipeId").value(boundaryUnsaved))
				.andExpect(jsonPath("$.content[1].recipeId").value(savedOld))
				.andExpect(jsonPath("$.content[2].recipeId").value(unsavedQuick));
		list("?sort=SAVED_ASC&size=3&page=1").andExpect(status().isOk())
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.content[0].recipeId").value(unsavedCustom))
				.andExpect(jsonPath("$.content[1].recipeId").value(savedNew))
				.andExpect(jsonPath("$.content[2].recipeId").value(savedMealPlan));

		// 미저장 필터: unsavedCustom, unsavedQuick, boundaryUnsaved 3건만 (totalCount는 전체 6건)
		list("?filter=UNSAVED").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(6))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content[0].recipeId").value(unsavedCustom))
				.andExpect(jsonPath("$.content[1].recipeId").value(unsavedQuick))
				.andExpect(jsonPath("$.content[2].recipeId").value(boundaryUnsaved));
		list("?filter=UNSAVED&sort=SAVED_ASC").andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].recipeId").value(boundaryUnsaved))
				.andExpect(jsonPath("$.content[2].recipeId").value(unsavedCustom));

		// 즐겨찾기 필터: 저장한 즐겨찾기만 (미저장 레시피 미포함, totalCount는 전체 6건)
		list("?filter=FAVORITE").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(6))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].recipeId").value(savedOld));

		// 미저장 레시피를 저장하면 UNSAVED에서 빠지고 ALL에서 saved=true, expiresAt=null로 바뀜
		// 1분이 지나 boundaryUnsaved는 72시간 1분 전이 되어 목록에서 빠짐: 저장 4건 + 미저장 1건(unsavedCustom)
		clock.advance(Duration.ofMinutes(1));
		save(unsavedQuick).andExpect(status().isOk());
		list("?filter=UNSAVED").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(5))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].recipeId").value(unsavedCustom));
		list("").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(5))
				.andExpect(jsonPath("$.content[0].recipeId").value(unsavedQuick))
				.andExpect(jsonPath("$.content[0].saved").value(true))
				.andExpect(jsonPath("$.content[0].expiresAt").doesNotExist());
		assertThat(base).isNotNull();
	}

	@Test
	void 바로_가능은_물을_뺀_모든_재료가_소비기한_안의_내_냉장고에_있는_레시피만이다() throws Exception {
		createIngredient(userId, "DAIRY_EGG", "계란", TODAY.plusDays(3));
		createIngredient(userId, "VEGETABLE", "양파", TODAY.minusDays(1));
		createIngredient(createUser(), "SEASONING", "소금", TODAY.plusDays(30));
		Long eggSoup = recipe(userId, "계란국", "계란", "물");
		Long saltyEgg = recipe(userId, "소금 계란", "계란", "소금");
		Long onion = recipe(userId, "양파볶음", "양파");
		for (Long id : List.of(eggSoup, saltyEgg, onion)) {
			save(id);
		}

		list("?filter=AVAILABLE").andExpect(status().isOk())
				.andExpect(jsonPath("$.totalCount").value(3))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].recipeId").value(eggSoup));
	}

	/** 재료 줄을 그대로 넣는다(카테고리·냉장고 재료 id 포함) */
	private Long recipeWith(Long owner, RecipeIngredient... ingredients) {
		return transactionTemplate.execute(status -> saveRecipePort.save(Recipe.create(owner, RecipeSource.QUICK,
				"보충 레시피", 1, 10, null, null, List.of(ingredients), List.of("만든다.")))).id();
	}

	private List<String> cartRows() {
		return jdbcTemplate.queryForList("""
				SELECT c.name || ':' || trim_scale(c.amount) || ':' || c.unit || ':' || k.code
				FROM cart_items c JOIN ingredient_categories k ON k.id = c.category_id
				WHERE c.user_id = ?""", String.class, userId);
	}

	@Test
	void 저장하면_냉장고에_없는_보충_재료만_장바구니에_담고_다시_저장해도_겹치지_않는다() throws Exception {
		Long mushroom = createIngredient(userId, "VEGETABLE", "버섯", TODAY.plusDays(3));
		Long recipeId = recipeWith(userId,
				new RecipeIngredient(mushroom, "버섯", BigDecimal.ONE, RecipeUnit.EA, IngredientCategoryCode.VEGETABLE),
				new RecipeIngredient(null, "무지개채소", new BigDecimal("200"), RecipeUnit.G, IngredientCategoryCode.VEGETABLE),
				new RecipeIngredient(null, "양파", BigDecimal.ONE, RecipeUnit.EA, null),
				new RecipeIngredient(null, "모르는재료", BigDecimal.ONE, RecipeUnit.EA, null),
				new RecipeIngredient(null, "물", new BigDecimal("200"), RecipeUnit.ML, IngredientCategoryCode.ETC),
				new RecipeIngredient(null, "후추", null, RecipeUnit.TO_TASTE, IngredientCategoryCode.SEASONING));

		// 냉장고 재료로 만든 줄(버섯)·물·약간은 빼고, 카테고리를 모르고 사전에도 없는 줄(모르는재료)은 건너뛴다
		save(recipeId).andExpect(status().isOk()).andExpect(jsonPath("$.cartAddedCount").value(2));
		assertThat(cartRows()).containsExactlyInAnyOrder("무지개채소:200:G:VEGETABLE", "양파:1:EA:VEGETABLE");
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT properties::text FROM events WHERE event_name = 'recipe_saved' AND user_id = ?", String.class,
				userId)).contains("\"cart_added_count\": 2");

		// 저장 취소는 장바구니도 삭제하고 재저장은 현재 부족 재료를 새로 담는다(#558)
		save(recipeId).andExpect(jsonPath("$.cartAddedCount").value(0));
		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + recipeId))).andExpect(status().isOk());
		save(recipeId).andExpect(jsonPath("$.cartAddedCount").value(2));
		assertThat(cartRows()).hasSize(2);
	}

	@Test
	void 저장한_공유_레시피는_상세를_보고_저장을_취소할_수_있다() throws Exception {
		Long shared = recipe(createUser(), "남의 계란말이", "계란");
		mockMvc.perform(as(userId, get(RECIPE_URL + shared))).andExpect(status().isNotFound());

		saveSharedDirectly(shared);
		mockMvc.perform(as(userId, get(RECIPE_URL + shared)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.title").value("남의 계란말이"))
				.andExpect(jsonPath("$.saved").value(true))
				// 남에게서 저장한 레시피는 공유할 수 없다
				.andExpect(jsonPath("$.shareable").value(false));
		list("").andExpect(jsonPath("$.content[0].recipeId").value(shared));

		mockMvc.perform(as(userId, delete(SAVED_URL + "/" + shared))).andExpect(status().isOk());
		mockMvc.perform(as(userId, get(RECIPE_URL + shared))).andExpect(status().isNotFound());
	}

	@Test
	void 상세의_공유_가능은_이번_주에_공유했으면_false이고_다음_주_월요일에_다시_true다() throws Exception {
		Long recipeId = recipe(userId, "계란말이", "계란");
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId))).andExpect(jsonPath("$.shareable").value(true));

		// 수요일(3/4)에 공유
		LocalDateTime now = LocalDateTime.now(clock);
		jdbcTemplate.update("INSERT INTO shared_recipes (recipe_id, title, image_key, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
				recipeId, "공유 제목", "shared-recipes/test.jpg", now, now);
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId))).andExpect(jsonPath("$.shareable").value(false));

		// 일요일(3/8) 23:59까지는 같은 주
		clock.advance(Duration.ofDays(4).plusHours(13).plusMinutes(59));
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId))).andExpect(jsonPath("$.shareable").value(false));

		// 월요일(3/9) 0시부터 새 주
		clock.advance(Duration.ofMinutes(1));
		mockMvc.perform(as(userId, get(RECIPE_URL + recipeId))).andExpect(jsonPath("$.shareable").value(true));
	}

	@Test
	void 잘못된_필터나_페이지_크기는_INVALID_INPUT이다() throws Exception {
		list("?filter=NOPE").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		list("?size=0").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		list("?size=101").andExpect(status().isBadRequest());
		list("?page=-1").andExpect(status().isBadRequest());
	}

	@Test
	void 목록_한_줄_읽기는_내가_만들었거나_저장한_레시피만_돌려준다() throws Exception {
		Long mine = recipe(userId, "내 레시피", "계란", "양파", "대파", "마늘", "물");
		Long savedShared = recipe(createUser(), "저장한 남의 레시피", "두부");
		Long notVisible = recipe(createUser(), "남의 레시피", "두부");
		saveSharedDirectly(savedShared);
		jdbcTemplate.update("UPDATE saved_recipes SET is_favorite = true WHERE recipe_id = ?", savedShared);

		Map<Long, RecipeListItem> items = getRecipeListItemsUseCase.getListItems(userId,
				List.of(mine, savedShared, notVisible, 999999L));

		assertThat(items).containsOnlyKeys(mine, savedShared);
		assertThat(items.get(mine)).isEqualTo(new RecipeListItem(mine, "내 레시피", "계란 · 양파 · 대파", 2, false));
		assertThat(items.get(savedShared).favorite()).isTrue();
	}
}
