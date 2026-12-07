package com.remake.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.remake.cart.application.port.in.AddCartItemsUseCase;
import com.remake.cart.application.port.in.AutomaticCartDeductionCommand;
import com.remake.cart.application.port.in.CartAdditionCommand;
import com.remake.cart.application.port.in.DeductCartItemsUseCase;
import com.remake.cart.application.port.in.GetCartItemsUseCase;
import com.remake.cart.application.port.in.MoveCartItemsToFridgeUseCase;
import com.remake.cart.domain.CartSource;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

class CartDensityConversionTest extends IntegrationTestSupport {
	@Autowired private AddCartItemsUseCase add;
	@Autowired private GetCartItemsUseCase query;
	@Autowired private DeductCartItemsUseCase deduct;
	@Autowired private MoveCartItemsToFridgeUseCase move;

	private CartAdditionCommand command(Long recipe, String name, String amount, RecipeUnit unit) {
		return new CartAdditionCommand(recipe, null, name, new BigDecimal(amount), unit, IngredientCategoryCode.SEASONING);
	}

	private Long stored(Long user, Long recipe, String name, String amount, String unit) {
		var now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO cart_items(user_id, recipe_id, category_id, name, amount, unit, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
				""", Long.class, user, recipe, categoryId("SEASONING"), name, new BigDecimal(amount), unit, now, now);
	}

	private BigDecimal amount(Long id) {
		return jdbcTemplate.queryForObject("SELECT amount FROM cart_items WHERE id=?", BigDecimal.class, id);
	}

	@Test
	void 모든_공통담기출처에서_고춧가루와_다진마늘을_g으로_참기름은_ml로_담는다() throws Exception {
		Long user = createUser();
		for (CartSource source : CartSource.values()) {
			Long recipe = createRecipe(user);
			assertThat(add.add(user, source, List.of(command(recipe, "고춧가루", "1", RecipeUnit.TBSP),
					command(recipe, " 다진마늘 ", "1", RecipeUnit.TSP), command(recipe, "참기름", "1", RecipeUnit.TBSP)))).isEqualTo(3);
			var rows = query.getItems(user).stream().filter(i -> recipe.equals(i.recipeId())).toList();
			var pepper = rows.stream().filter(i -> i.name().equals("고춧가루")).findFirst().orElseThrow();
			var garlic = rows.stream().filter(i -> i.name().equals("다진마늘")).findFirst().orElseThrow();
			var oil = rows.stream().filter(i -> i.name().equals("참기름")).findFirst().orElseThrow();
			assertThat(pepper.amount()).isEqualByComparingTo("7.5");
			assertThat(garlic.amount()).isEqualByComparingTo("4");
			assertThat(pepper.unit()).isEqualTo(RecipeUnit.G);
			assertThat(garlic.unit()).isEqualTo(RecipeUnit.G);
			assertThat(pepper.approximate()).isTrue();
			assertThat(garlic.approximate()).isTrue();
			assertThat(oil.amount()).isEqualByComparingTo("15");
			assertThat(oil.unit()).isEqualTo(RecipeUnit.ML);
			assertThat(oil.approximate()).isFalse();
		}
		mockMvc.perform(get("/api/v1/user/cart-items").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user)).andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].approximate").value(true));
	}

	@Test
	void 환산후_같은키를_합치고_정확한양과_근사량이_섞여도_근사여부를_보존한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		assertThat(add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "고춧가루", "5", RecipeUnit.G),
				command(recipe, "고춧가루", "1", RecipeUnit.TBSP), command(recipe, "고춧가루", "1", RecipeUnit.TSP),
				command(recipe, "고춧가루", "2", RecipeUnit.TBSP)))).isEqualTo(1);
		var item = query.getItems(user).getFirst();
		assertThat(item.amount()).isEqualByComparingTo("15");
		assertThat(item.approximate()).isTrue();
		assertThat(add.add(user, CartSource.SHARED_RECIPE,
				List.of(command(recipe, "고춧가루", "4", RecipeUnit.TBSP)))).isZero();
		assertThat(amount(item.id())).isEqualByComparingTo("15");
	}

	@Test
	void 환산표없는재료와_띄어쓴이름과_기존_ml_pack은_그대로_유지한다() {
		Long user = createUser();
		Long ml = stored(user, createRecipe(user), "고춧가루", "15", "ML");
		Long pack = stored(user, createRecipe(user), "고춧가루", "2", "PACK");
		Long recipe = createRecipe(user);
		add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "설탕", "1", RecipeUnit.TBSP),
				command(recipe, "다진 마늘", "1", RecipeUnit.TSP), command(recipe, "사전없는양념", "1", RecipeUnit.TBSP)));
		var rows = query.getItems(user);
		assertThat(rows).allMatch(i -> !i.approximate());
		assertThat(amount(ml)).isEqualByComparingTo("15");
		assertThat(amount(pack)).isEqualByComparingTo("2");
		assertThat(move.move(user, List.of(ml, pack))).isEqualTo(2);
		assertThat(jdbcTemplate.queryForList("SELECT unit FROM ingredients ORDER BY id", String.class))
				.containsExactly("ML", "PACK");
	}

	@Test
	void 기존계량행_충돌의_조회와_잠금병합에서도_근사여부를_논리합으로_보존한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long survivor = stored(user, recipe, "고춧가루", "1", "TBSP");
		Long duplicate = stored(user, recipe, "고춧가루", "5", "ML");
		jdbcTemplate.update("UPDATE cart_items SET approximate=true WHERE id=?", duplicate);
		var projected = query.getItems(user).getFirst();
		assertThat(projected.id()).isEqualTo(survivor);
		assertThat(projected.amount()).isEqualByComparingTo("20");
		assertThat(projected.unit()).isEqualTo(RecipeUnit.ML);
		assertThat(projected.approximate()).isTrue();
		// GET은 쓰지 않는다. 차감의 잠금 병합에서만 생존 행을 갱신한다.
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isEqualTo(2);
		deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("고춧가루", BigDecimal.ONE, IngredientUnit.ML)));
		var saved = query.getItems(user).getFirst();
		assertThat(saved.id()).isEqualTo(survivor);
		assertThat(saved.amount()).isEqualByComparingTo("19");
		assertThat(saved.unit()).isEqualTo(RecipeUnit.ML);
		assertThat(saved.approximate()).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isEqualTo(1);
	}

	@Test
	void 같은_수량을_확정해도_근사표시를_해제하고_재시도나_부분차감에서_되살리지_않는다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "다진마늘", "1", RecipeUnit.TSP)));
		Long id = query.getItems(user).getFirst().id();
		mockMvc.perform(patch("/api/v1/user/cart-items/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user)
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":4}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.approximate").value(false))
				.andExpect(jsonPath("$.amount").value(4));
		assertThat(add.add(user, CartSource.OWN_RECIPE,
				List.of(command(recipe, "다진마늘", "1", RecipeUnit.TSP)))).isZero();
		deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("다진마늘", new BigDecimal("1"), IngredientUnit.G)));
		assertThat(amount(id)).isEqualByComparingTo("3");
		assertThat(query.getItems(user).getFirst().approximate()).isFalse();
	}

	@Test
	void 부분차감은_근사여부를_보존하고_사용자가_수량을_확정하면_해제한다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "고춧가루", "1", RecipeUnit.TBSP)));
		Long id = query.getItems(user).getFirst().id();
		deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("고춧가루", new BigDecimal("0.5"), IngredientUnit.G)));
		assertThat(amount(id)).isEqualByComparingTo("7");
		assertThat(query.getItems(user).getFirst().approximate()).isTrue();
		mockMvc.perform(patch("/api/v1/user/cart-items/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user)
				.contentType(MediaType.APPLICATION_JSON).content("{\"amount\":6}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.approximate").value(false))
				.andExpect(jsonPath("$.amount").value(6));
		assertThat(query.getItems(user).getFirst().amount()).isEqualByComparingTo("6");
		assertThat(query.getItems(user).getFirst().approximate()).isFalse();
		assertThat(add.add(user, CartSource.OWN_RECIPE,
				List.of(command(recipe, "고춧가루", "1", RecipeUnit.TBSP)))).isZero();
		assertThat(amount(id)).isEqualByComparingTo("6");
	}

	@Test
	void 실제영수증은_저장된_g필요량을_차감하고_구매전량을_냉장고에_넣는다() throws Exception {
		Long user = createUser();
		add.add(user, CartSource.OWN_RECIPE, List.of(command(createRecipe(user), "고춧가루", "1", RecipeUnit.TBSP)));
		String payload = """
				{"purchasedOn":"2026-03-04","storeName":"마트","items":[
				{"name":"고춧가루","categoryCode":"SEASONING","amount":500,"storage":"PANTRY"}]}
				""";
		mockMvc.perform(multipart("/api/v1/user/receipts").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user)
				.file(new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3}))
				.file(new MockMultipartFile("payload", "", "application/json", payload.getBytes(StandardCharsets.UTF_8))))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(query.getItems(user)).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class))
				.isEqualTo("500:G");
	}

	@Test
	void 이동은_저장된_실제잔량을_합쳐_등록하고_실패시_전부롤백한다() {
		Long user = createUser();
		add.add(user, CartSource.OWN_RECIPE, List.of(command(createRecipe(user), "고춧가루", "1", RecipeUnit.TBSP)));
		add.add(user, CartSource.SHARED_RECIPE, List.of(command(createRecipe(user), "고춧가루", "2", RecipeUnit.TSP)));
		var items = query.getItems(user);
		var ids = items.stream().map(GetCartItemsUseCase.Item::id).toList();
		deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("고춧가루", new BigDecimal("0.5"), IngredientUnit.G)));
		jdbcTemplate.execute("ALTER TABLE ingredients ADD CONSTRAINT test_density_move CHECK (name <> '고춧가루')");
		try {
			assertThatThrownBy(() -> move.move(user, ids)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
			assertThat(query.getItems(user)).hasSize(2);
			assertThat(amount(ids.getFirst())).isEqualByComparingTo("7");
			assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isZero();
		} finally {
			jdbcTemplate.execute("ALTER TABLE ingredients DROP CONSTRAINT test_density_move");
		}
		assertThat(move.move(user, ids)).isEqualTo(1);
		assertThat(query.getItems(user)).isEmpty();
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM ingredients", BigDecimal.class)).isEqualByComparingTo("12");
	}

	@Test
	void 환산합산이_상한을넘으면_전체담기를_롤백한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		assertThatThrownBy(() -> add.add(user, CartSource.MEAL_PLAN, List.of(command(recipe, "고춧가루", "1000000", RecipeUnit.TBSP),
				command(recipe, "고춧가루", "1000000", RecipeUnit.TBSP)))).isInstanceOf(com.remake.global.error.BusinessException.class);
		assertThat(query.getItems(user)).isEmpty();
	}

	@Test
	void 동시담기도_환산한키로_한번만_저장하고_타인조회에서는_보이지않는다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		CountDownLatch start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<Integer> action = () -> {
				start.await();
				return add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "다진마늘", "1", RecipeUnit.TSP)));
			};
			var first = executor.submit(action); var second = executor.submit(action); start.countDown();
			assertThat(first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS)).isEqualTo(1);
		}
		assertThat(query.getItems(user).getFirst().amount()).isEqualByComparingTo("4");
		assertThat(query.getItems(createUser())).isEmpty();
	}
}
