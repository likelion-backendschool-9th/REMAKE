package com.remake.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.cart.application.port.in.AddCartItemsUseCase;
import com.remake.cart.application.port.in.DeductCartItemsUseCase;
import com.remake.cart.application.port.in.MoveCartItemsToFridgeUseCase;
import com.remake.cart.application.port.in.AutomaticCartDeductionCommand;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.cart.application.port.in.CartAdditionCommand;
import com.remake.cart.domain.CartSource;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.recipe.application.port.in.SaveRecipeUseCase;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.support.IntegrationTestSupport;

class CartCleanupIntegrationTest extends IntegrationTestSupport {
	@Autowired private SaveRecipeUseCase saves;
	@Autowired private DeductCartItemsUseCase deduct;
	@Autowired private MoveCartItemsToFridgeUseCase move;
	@Autowired private AddCartItemsUseCase add;

	private Long row(Long user, Long recipe, String amount, String unit) {
		LocalDateTime now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO cart_items(user_id, recipe_id, category_id, name, amount, unit, created_at, updated_at)
				VALUES (?, ?, ?, '참기름', ?, ?, ?, ?) RETURNING id
				""", Long.class, user, recipe, categoryId("SEASONING"), new BigDecimal(amount), unit, now, now);
	}

	private CartAdditionCommand command(Long recipe, String amount, RecipeUnit unit) {
		return new CartAdditionCommand(recipe, null, "참기름", new BigDecimal(amount), unit, IngredientCategoryCode.SEASONING);
	}

	@Test
	void 저장취소는_본인원본만_수정이력과_무관하게_삭제하고_삭제수를_응답한다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user); Long other = createUser();
		saves.save(user, recipe);
		Long removed = row(user, recipe, "10", "ML");
		LocalDateTime now = LocalDateTime.now(clock);
		Long plan = jdbcTemplate.queryForObject("INSERT INTO meal_plans(user_id,start_date,meal_types,servings,status,created_at,updated_at) VALUES (?,?,'DINNER',1,'COMPLETED',?,?) RETURNING id", Long.class, user, now.toLocalDate(), now, now);
		Long slot = jdbcTemplate.queryForObject("INSERT INTO meal_plan_slots(meal_plan_id,slot_date,meal_type,recipe_id,created_at,updated_at) VALUES (?,?,'DINNER',?,?,?) RETURNING id", Long.class, plan, now.toLocalDate(), recipe, now, now);
		jdbcTemplate.update("UPDATE cart_items SET meal_plan_slot_id=? WHERE id=?", slot, removed);
		jdbcTemplate.update("UPDATE cart_items SET updated_at=? WHERE id=?", LocalDateTime.now(clock).plusMinutes(1), removed);
		Long sameName = row(user, createRecipe(user), "20", "ML");
		Long foreign = row(other, recipe, "30", "ML");
		mockMvc.perform(delete("/api/v1/user/saved-recipes/" + recipe).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user))
				.andExpect(status().isOk()).andExpect(jsonPath("$.saved").value(false))
				.andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(jdbcTemplate.queryForList("SELECT id FROM cart_items ORDER BY id", Long.class)).containsExactly(sameName, foreign);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM recipes WHERE id=?", Long.class, recipe)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM meal_plan_slots WHERE id=?", Long.class, slot)).isEqualTo(1);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM events WHERE event_name='cart_items_deleted'", Long.class)).isZero();
	}

	@Test
	void 저장취소_실패는_저장과_장바구니를_함께_롤백한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		saves.save(user, recipe); Long id = row(user, recipe, "10", "ML");
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> {
			assertThat(saves.unsave(user, recipe)).isEqualTo(1);
			throw new IllegalStateException("호출자 실패");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM saved_recipes WHERE user_id=? AND recipe_id=?", Long.class, user, recipe)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM cart_items WHERE id=?", BigDecimal.class, id)).isEqualByComparingTo("10");
	}

	@Test
	void 기존계량행은_조회에서_환산하고_재담기에도_잔량과_ID를_보존한다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long id = row(user, recipe, "1", "TBSP");
		mockMvc.perform(get("/api/v1/user/cart-items").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id))
				.andExpect(jsonPath("$.items[0].amount").value(15)).andExpect(jsonPath("$.items[0].unit").value("ML"));
		assertThat(add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "9", RecipeUnit.TBSP)))).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM cart_items WHERE id=?", BigDecimal.class, id)).isEqualByComparingTo("1");
	}

	@Test
	void 새로담을때_환산되는_서로다른단위만_합치고_중복재시도는_수량을_덮어쓰지않는다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		assertThat(add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "1", RecipeUnit.TBSP),
				command(recipe, "1", RecipeUnit.TSP), command(recipe, "2", RecipeUnit.ML)))).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM cart_items", String.class)).isEqualTo("22:ML");
		assertThat(add.add(user, CartSource.OWN_RECIPE, List.of(command(recipe, "5", RecipeUnit.CUP)))).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM cart_items", BigDecimal.class)).isEqualByComparingTo("22");
	}

	@Test
	void 기존단위_정규화는_충돌을_합치고_최초출처와_수정이력을_보존한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long first = row(user, recipe, "1", "TBSP");
		Long second = row(user, recipe, "5", "ML");
		jdbcTemplate.update("UPDATE cart_items SET updated_at=? WHERE id=?", LocalDateTime.now(clock).plusMinutes(1), second);
		assertThat(deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("다른재료", BigDecimal.ONE, IngredientUnit.EA)))).isZero();
		assertThat(jdbcTemplate.queryForList("SELECT id FROM cart_items", Long.class)).containsExactly(first);
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM cart_items", String.class)).isEqualTo("20:ML");
		assertThat(jdbcTemplate.queryForObject("SELECT updated_at > created_at FROM cart_items", Boolean.class)).isTrue();
	}

	@Test
	void 기준단위_생존ID로_선택이동하면_중복된기존단위의_합계가_한번만_이동된다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long first = row(user, recipe, "1", "TBSP"); row(user, recipe, "5", "ML");
		mockMvc.perform(get("/api/v1/user/cart-items").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, user))
				.andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(first)).andExpect(jsonPath("$.items[0].amount").value(20));
		assertThat(move.move(user, List.of(first))).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class)).isEqualTo("20:ML");
	}

	@Test
	void 정규화와_부분차감은_외부실패시_원래ID와_계량단위까지_롤백한다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long first = row(user, recipe, "1", "TBSP"); Long second = row(user, recipe, "5", "ML");
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> {
			deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("참기름", new BigDecimal("5"), IngredientUnit.ML)));
			throw new IllegalStateException("등록 실패");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(jdbcTemplate.queryForList("SELECT id FROM cart_items ORDER BY id", Long.class)).containsExactly(first, second);
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM cart_items WHERE id=?", String.class, first)).isEqualTo("1:TBSP");
	}

	@Test
	void 환산범위초과는_이전에잠근_다른재료까지_변경하지않는다() {
		Long user = createUser(); Long recipe = createRecipe(user);
		Long first = row(user, recipe, "1", "TBSP"); Long huge = row(user, createRecipe(user), "9999999", "CUP");
		assertThatThrownBy(() -> deduct.deductAutomatically(user, List.of(new AutomaticCartDeductionCommand("참기름", BigDecimal.ONE, IngredientUnit.ML))))
				.isInstanceOf(com.remake.global.error.BusinessException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM cart_items WHERE id=?", String.class, first)).isEqualTo("TBSP");
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM cart_items WHERE id=?", String.class, huge)).isEqualTo("CUP");
	}

	@Test
	void 저장과_취소의_동시실행은_최종저장상태와_장바구니를_일치시킨다() throws Exception {
		Long user = createUser(); Long recipe = createRecipe(user);
		jdbcTemplate.update("INSERT INTO recipe_ingredients(recipe_id,name,amount,unit,category_code,sort_order,created_at) VALUES (?, '참기름', 1, 'TBSP', 'SEASONING', 0, ?)", recipe, LocalDateTime.now(clock));
		saves.save(user, recipe);
		CountDownLatch start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(2)) {
			var saving = pool.submit(() -> { start.await(); return saves.save(user, recipe); });
			var deleting = pool.submit(() -> { start.await(); return saves.unsave(user, recipe); });
			start.countDown();
			saving.get(10, TimeUnit.SECONDS); deleting.get(10, TimeUnit.SECONDS);
		}
		Long saved = jdbcTemplate.queryForObject("SELECT count(*) FROM saved_recipes WHERE user_id=? AND recipe_id=?", Long.class, user, recipe);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items WHERE user_id=? AND recipe_id=?", Long.class, user, recipe)).isEqualTo(saved);
	}
}
