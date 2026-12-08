package com.remake.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.IllegalTransactionStateException;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.ingredient.application.port.in.RegisterCartIngredientsUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.in.DeleteReceiptsForUserUseCase;
import com.remake.receipt.application.port.in.UpdateManualIngredientExpenseUseCase;
import com.remake.receipt.application.port.in.UpdateManualIngredientExpenseUseCase.Command;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import tools.jackson.databind.json.JsonMapper;

class ExpenseHistoryApiTest extends IntegrationTestSupport {

	private static final String EXPENSES = "/api/v1/user/expenses";
	private static final String INGREDIENTS = "/api/v1/user/ingredients";
	private static final String RECEIPTS = "/api/v1/user/receipts";

	@Autowired
	private JwtTokenPort tokens;

	@Autowired
	private JsonMapper json;

	@Autowired
	private DeleteReceiptsForUserUseCase deleteReceiptsForUser;

	@Autowired
	private RegisterCartIngredientsUseCase registerCartIngredients;

	@Autowired
	private UpdateManualIngredientExpenseUseCase updateManualExpense;

	private Long owner;

	@BeforeEach
	void createOwner() {
		owner = createUser();
	}

	@Test
	void 월별_카테고리와_일별_합계가_날짜별_품목_합계와_같다() throws Exception {
		registerReceipt(owner, "2026-03-03", 3000);
		registerIngredient(owner, "1000");
		registerIngredient(owner, "null");
		registerIngredient(createUser(), "7000");
		registerReceipt(createUser(), "2026-03-03", 9000);

		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.month").value("2026-03"))
				.andExpect(jsonPath("$.totalAmount").value(4000))
				.andExpect(jsonPath("$.averageDiffAmount").doesNotExist())
				.andExpect(jsonPath("$.discardedAmount").value(0))
				.andExpect(jsonPath("$.categories.length()").value(2))
				.andExpect(jsonPath("$.categories[?(@.categoryCode == 'VEGETABLE')].ratio").value(contains(0.25)))
				.andExpect(jsonPath("$.categories[?(@.categoryCode == 'MEAT')].ratio").value(contains(0.75)))
				.andExpect(jsonPath("$.dailyTotals[0].date").value("2026-03-03"))
				.andExpect(jsonPath("$.dailyTotals[0].amount").value(3000))
				.andExpect(jsonPath("$.dailyTotals[1].amount").value(1000));

		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-03").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.date").value("2026-03-03"))
				.andExpect(jsonPath("$.totalAmount").value(3000))
				.andExpect(jsonPath("$.items[0].name").value("돼지고기"))
				.andExpect(jsonPath("$.items[0].categoryCode").value("MEAT"))
				.andExpect(jsonPath("$.items[0].storage").value("FRIDGE"))
				.andExpect(jsonPath("$.items[0].amount").value(500))
				.andExpect(jsonPath("$.items[0].unit").value("G"))
				.andExpect(jsonPath("$.items[0].imageUrl").value("/images/ingredients/pork.webp"))
				.andExpect(jsonPath("$.items[0].price").value(3000));
	}

	@Test
	void 재료가_삭제되거나_소진되어도_직접_등록_지출만_남는다() throws Exception {
		long receiptId = registerReceipt(owner, "2026-03-03", 3000);
		long deleted = registerIngredient(owner, "1000");
		long discarded = registerIngredient(owner, "1500");

		mockMvc.perform(delete(INGREDIENTS + "/" + deleted).cookie(cookie(owner)))
				.andExpect(status().isNoContent());
		mockMvc.perform(post(INGREDIENTS + "/" + discarded + "/consume").cookie(cookie(owner))
						.contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"DISCARDED\",\"amount\":1}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
		mockMvc.perform(delete(RECEIPTS + "/" + receiptId).cookie(cookie(owner)))
				.andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM ingredients WHERE user_id = ? AND receipt_item_id IS NULL AND price = 3000",
				Long.class, owner)).isEqualTo(1);
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(2500));
		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(2500))
				.andExpect(jsonPath("$.items.length()").value(2));
	}

	@Test
	void 직접_등록_지출_가격을_바꾸면_등록일은_그대로이고_합계에_반영된다() throws Exception {
		long noPrice = registerIngredient(owner, "null");
		long priced = registerIngredient(owner, "3000");
		long receiptOnly = registerReceipt(owner, "2026-03-03", 5000);
		long receiptIngredientId = jdbcTemplate.queryForObject(
				"SELECT id FROM ingredients WHERE user_id = ? AND receipt_item_id IS NOT NULL", Long.class, owner);

		updateExpensePrice(noPrice, 3000L);
		updateExpensePrice(priced, 3500L);
		updateExpensePrice(receiptIngredientId, 999L);

		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, noPrice))
				.isEqualTo(3000L);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, priced))
				.isEqualTo(3500L);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT CAST(created_at AS date) FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				LocalDate.class, noPrice)).isEqualTo(LocalDate.of(2026, 3, 4));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class,
				receiptIngredientId)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM receipt_items WHERE receipt_id = ?", Long.class, receiptOnly)).isEqualTo(5000L);

		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(11500));
	}

	@Test
	void 재료_수정에서_가격을_바꾸면_직접_등록_지출에_반영되고_날짜는_등록일_그대로다() throws Exception {
		long noPrice = registerIngredient(owner, "null");
		long priced = registerIngredient(owner, "3000");
		long cartId = registerCartIngredients.registerCartIngredients(List.of(new RegisterIngredientCommand(
				owner, "우유", IngredientCategoryCode.DAIRY_EGG, StorageLocation.FRIDGE,
				null, null, BigDecimal.ONE, IngredientUnit.EA, null, null))).getFirst();

		patchIngredient(noPrice, "{\"price\":3000}");
		patchIngredient(priced, "{\"price\":3500}");
		patchIngredient(cartId, "{\"price\":2000}");

		assertThat(manualPrice(noPrice)).isEqualTo(3000L);
		assertThat(manualPrice(priced)).isEqualTo(3500L);
		assertThat(manualPrice(cartId)).isEqualTo(2000L);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT CAST(created_at AS date) FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				LocalDate.class, noPrice)).isEqualTo(LocalDate.of(2026, 3, 4));
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(8500));

		patchIngredient(priced, "{\"price\":null}");
		assertThat(manualPrice(priced)).isNull();
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(jsonPath("$.totalAmount").value(5000));
	}

	@Test
	void 같은_값이거나_지출에_없는_필드만_수정하면_지출을_바꾸지_않는다() throws Exception {
		long priced = registerIngredient(owner, "3000");
		// 지출 행을 직접 바꿔 두면, 호출되지 않았다는 것을 값으로 알 수 있다.
		jdbcTemplate.update("""
				UPDATE manual_ingredient_expenses SET name = '기록', price = 111, storage = 'FREEZER' WHERE ingredient_id = ?
				""", priced);

		patchIngredient(priced, "{\"price\":3000}");
		patchIngredient(priced, "{\"name\":\"양파\",\"storage\":\"PANTRY\",\"amount\":1,\"confirmedUnit\":\"EA\"}");
		patchIngredient(priced, "{\"expirationDate\":\"2026-03-20\"}");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT concat_ws(':', name, storage, price) FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				String.class, priced)).isEqualTo("기록:FREEZER:111");
	}

	@Test
	void 영수증_재료의_수정은_지출을_만들거나_바꾸지_않는다() throws Exception {
		registerReceipt(owner, "2026-03-03", 5000);
		long receiptIngredientId = jdbcTemplate.queryForObject(
				"SELECT id FROM ingredients WHERE user_id = ? AND receipt_item_id IS NOT NULL", Long.class, owner);

		patchIngredient(receiptIngredientId, "{\"name\":\"소고기\",\"storage\":\"FREEZER\",\"price\":999,\"confirmedUnit\":\"G\"}");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class,
				receiptIngredientId)).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM receipt_items WHERE receipt_id IN (SELECT id FROM receipts WHERE user_id = ?)",
				Long.class, owner)).isEqualTo(5000L);
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(jsonPath("$.totalAmount").value(5000));
	}

	@Test
	void 재료_수정에서_이름과_카테고리를_바꾸면_날짜별_품목과_카테고리_비율에_반영된다() throws Exception {
		long id = registerIngredient(owner, "3000");

		patchIngredient(id, "{\"name\":\"우유\",\"categoryCode\":\"DAIRY_EGG\",\"confirmedUnit\":\"ML\"}");

		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].name").value("우유"))
				.andExpect(jsonPath("$.items[0].categoryCode").value("DAIRY_EGG"))
				.andExpect(jsonPath("$.items[0].unit").value(currentUnit(id)))
				.andExpect(jsonPath("$.items[0].price").value(3000));
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(3000))
				.andExpect(jsonPath("$.categories.length()").value(1))
				.andExpect(jsonPath("$.categories[0].categoryCode").value("DAIRY_EGG"))
				.andExpect(jsonPath("$.categories[0].ratio").value(1.0));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT CAST(created_at AS date) FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				LocalDate.class, id)).isEqualTo(LocalDate.of(2026, 3, 4));
	}

	@Test
	void 이름을_바꿔_단위가_다시_정해지면_바뀐_단위가_지출에_반영된다() throws Exception {
		var response = mockMvc.perform(post(INGREDIENTS).cookie(cookie(owner)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"대파","categoryCode":"VEGETABLE","storage":"FRIDGE","expirationDate":"2026-03-31","amount":1,"price":2000,"confirmedUnit":"BUNCH"}
								"""))
				.andExpect(status().isCreated()).andReturn().getResponse();
		long id = json.readTree(response.getContentAsByteArray()).get("id").asLong();
		assertThat(manualUnit(id)).isEqualTo("BUNCH");

		patchIngredient(id, "{\"name\":\"양파\",\"confirmedUnit\":\"EA\"}");

		assertThat(currentUnit(id)).isEqualTo("EA");
		assertThat(manualUnit(id)).isEqualTo("EA");
		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(jsonPath("$.items[0].name").value("양파"))
				.andExpect(jsonPath("$.items[0].amount").value(1))
				.andExpect(jsonPath("$.items[0].unit").value("EA"));
	}

	@Test
	void 수량을_고치면_날짜별_품목_수량이_바뀌고_금액은_그대로다() throws Exception {
		long id = registerIngredient(owner, "3000");

		patchIngredient(id, "{\"amount\":12}");
		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(jsonPath("$.items[0].amount").value(12));
		patchIngredient(id, "{\"amount\":2}");

		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].amount").value(2))
				.andExpect(jsonPath("$.items[0].price").value(3000))
				.andExpect(jsonPath("$.totalAmount").value(3000));
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(jsonPath("$.totalAmount").value(3000));
	}

	@Test
	void 보관_위치를_고치면_날짜별_품목에_반영된다() throws Exception {
		long id = registerIngredient(owner, "3000");

		patchIngredient(id, "{\"storage\":\"FREEZER\"}");

		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(jsonPath("$.items[0].storage").value("FREEZER"));
	}

	@Test
	void 여러_필드를_한_번에_고쳐도_바뀐_것만_반영하고_안_바뀐_것은_둔다() throws Exception {
		long id = registerIngredient(owner, "3000");
		jdbcTemplate.update("UPDATE manual_ingredient_expenses SET storage = 'FREEZER' WHERE ingredient_id = ?", id);

		// 보관 위치는 같은 값(PANTRY)으로 보내서 바뀌지 않으므로, 지출의 값(FREEZER)이 남는다.
		patchIngredient(id, "{\"name\":\"우유\",\"storage\":\"PANTRY\",\"price\":3500,\"confirmedUnit\":\"ML\"}");

		assertThat(jdbcTemplate.queryForObject(
				"SELECT concat_ws(':', name, storage, price) FROM manual_ingredient_expenses WHERE ingredient_id = ?",
				String.class, id)).isEqualTo("우유:FREEZER:3500");
	}

	@Test
	void 지출_갱신이_실패하면_재료_수정도_롤백된다() throws Exception {
		long id = registerIngredient(owner, "3000");
		jdbcTemplate.execute(
				"ALTER TABLE manual_ingredient_expenses ADD CONSTRAINT ck_test_name CHECK (name <> '실패')");
		try {
			mockMvc.perform(patch(INGREDIENTS + "/" + id).cookie(cookie(owner))
							.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"실패\",\"confirmedUnit\":\"EA\"}"))
					.andExpect(status().is5xxServerError());
		} finally {
			jdbcTemplate.execute("ALTER TABLE manual_ingredient_expenses DROP CONSTRAINT ck_test_name");
		}

		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients WHERE id = ?", String.class, id))
				.isEqualTo("양파");
		assertThat(jdbcTemplate.queryForObject(
				"SELECT name FROM manual_ingredient_expenses WHERE ingredient_id = ?", String.class, id))
				.isEqualTo("양파");
	}

	@Test
	void 다_쓴_뒤_가격을_고칠_수_없어_마지막_지출이_남는다() throws Exception {
		long id = registerIngredient(owner, "1500");
		discardIngredient(owner, id);

		mockMvc.perform(patch(INGREDIENTS + "/" + id).cookie(cookie(owner))
						.contentType(MediaType.APPLICATION_JSON).content("{\"price\":999}"))
				.andExpect(status().isNotFound());

		assertThat(manualPrice(id)).isEqualTo(1500L);
	}

	@Test
	void 직접_등록_지출_변경을_한번에_반영하고_미변경_가격과_등록일을_유지한다() throws Exception {
		long id = registerIngredient(owner, "3000");
		Long categoryId = jdbcTemplate.queryForObject(
				"SELECT id FROM ingredient_categories WHERE code = 'VEGETABLE'", Long.class);
		String originalDate = jdbcTemplate.queryForObject(
				"SELECT created_at::text FROM manual_ingredient_expenses WHERE ingredient_id = ?", String.class, id);

		transactionTemplate.executeWithoutResult(status -> updateManualExpense.update(new Command(
				id, "대파", categoryId, StorageLocation.FRIDGE, new BigDecimal("2"), IngredientUnit.BUNCH, false, null)));
		assertThat(jdbcTemplate.queryForObject("""
				SELECT concat_ws(':', name, category_id, storage, trim_scale(amount), unit, price, created_at)
				FROM manual_ingredient_expenses WHERE ingredient_id = ?
				""", String.class, id)).isEqualTo("대파:" + categoryId + ":FRIDGE:2:BUNCH:3000:" + originalDate);

		transactionTemplate.executeWithoutResult(status -> updateManualExpense.update(new Command(
				id, null, null, null, null, null, true, null)));
		assertThat(manualPrice(id)).isNull();
	}

	@Test
	void 트랜잭션_밖에서_지출_갱신을_부르면_실패한다() throws Exception {
		long priced = registerIngredient(owner, "3000");

		assertThatThrownBy(() -> updateManualExpense.update(new Command(
				priced, null, null, null, null, null, true, 3500L)))
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, priced))
				.isEqualTo(3000L);
	}

	@Test
	void 직접_등록_지출_가격을_지우면_합계에서_빠지고_행_없는_id는_무시한다() throws Exception {
		long priced = registerIngredient(owner, "3000");
		long missingId = priced + 9_999;

		updateExpensePrice(priced, null);
		updateExpensePrice(missingId, 1000L);

		assertThat(jdbcTemplate.queryForObject(
				"SELECT price FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, priced)).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, missingId))
				.isZero();
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(0))
				.andExpect(jsonPath("$.categories").isEmpty())
				.andExpect(jsonPath("$.dailyTotals").isEmpty());
	}

	@Test
	void 가격_없는_직접_등록과_장바구니_이동은_출처만_남기고_식비에서_제외한다() throws Exception {
		long directId = registerIngredient(owner, "null");
		long cartId = registerCartIngredients.registerCartIngredients(List.of(new RegisterIngredientCommand(
				owner, "우유", IngredientCategoryCode.DAIRY_EGG, StorageLocation.FRIDGE,
				null, null, BigDecimal.ONE, IngredientUnit.EA, null, null))).getFirst();
		long receiptId = registerReceipt(owner, "2026-03-03", 3000);
		mockMvc.perform(delete(RECEIPTS + "/" + receiptId).cookie(cookie(owner)))
				.andExpect(status().isNoContent());

		assertThat(jdbcTemplate.queryForList("""
				SELECT ingredient_id FROM manual_ingredient_expenses WHERE user_id = ? AND price IS NULL
				""", Long.class, owner)).containsExactlyInAnyOrder(directId, cartId);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM manual_ingredient_expenses WHERE user_id = ?", Long.class, owner)).isEqualTo(2);
		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(0))
				.andExpect(jsonPath("$.categories").isEmpty())
				.andExpect(jsonPath("$.dailyTotals").isEmpty());
	}

	@Test
	void 회원_탈퇴_정리에서는_이미_삭제한_재료의_지출도_제거한다() throws Exception {
		long deleted = registerIngredient(owner, "1000");
		Long other = createUser();
		registerIngredient(other, "2000");
		mockMvc.perform(delete(INGREDIENTS + "/" + deleted).cookie(cookie(owner)))
				.andExpect(status().isNoContent());

		deleteReceiptsForUser.deleteReceiptsForUser(owner);

		assertThat(jdbcTemplate.queryForList("SELECT user_id FROM manual_ingredient_expenses", Long.class))
				.containsExactly(other);
	}

	@Test
	void 등록일은_KST_월_경계를_따르고_평균은_기록이_있는_지난달만_사용한다() throws Exception {
		clock.setNow(ZonedDateTime.parse("2026-02-28T23:59:59+09:00[Asia/Seoul]"));
		registerIngredient(owner, "1000");
		clock.setNow(ZonedDateTime.parse("2026-03-01T00:00:00+09:00[Asia/Seoul]"));
		registerIngredient(owner, "3000");
		registerReceipt(owner, "2026-01-31", 1501);

		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(3000))
				.andExpect(jsonPath("$.averageDiffAmount").value(1749))
				.andExpect(jsonPath("$.dailyTotals[0].date").value("2026-03-01"));
		mockMvc.perform(get(EXPENSES + "/patterns").param("month", "2026-02").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(1000))
				.andExpect(jsonPath("$.dailyTotals[0].date").value("2026-02-28"));
	}

	@Test
	void 빈_월과_날짜는_빈_목록을_주고_로그인이_필요하다() throws Exception {
		mockMvc.perform(get(EXPENSES + "/patterns")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(EXPENSES + "/patterns").param("month", "2025-10").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(0))
				.andExpect(jsonPath("$.discardedAmount").value(0))
				.andExpect(jsonPath("$.categories").isEmpty())
				.andExpect(jsonPath("$.dailyTotals").isEmpty());
		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2025-10-01").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(0))
				.andExpect(jsonPath("$.items").isEmpty());
		mockMvc.perform(get(EXPENSES + "/discarded-items").param("month", "2025-10").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.month").value("2025-10"))
				.andExpect(jsonPath("$.totalAmount").value(0))
				.andExpect(jsonPath("$.items").isEmpty());
	}

	@Test
	void 버린_식비와_목록은_가격_없는_기록을_합계에서_빼고_최근순이다() throws Exception {
		long priced = registerIngredient(owner, "4000");
		long unpriced = registerIngredient(owner, "null");
		Long otherUser = createUser();
		long other = registerIngredient(otherUser, "9000");
		discardIngredient(owner, priced);
		discardIngredient(owner, unpriced);
		discardIngredient(otherUser, other);

		mockMvc.perform(get(EXPENSES + "/patterns").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.discardedAmount").value(4000));
		mockMvc.perform(get(EXPENSES + "/discarded-items").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.month").value("2026-03"))
				.andExpect(jsonPath("$.totalAmount").value(4000))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].name").value("양파"))
				.andExpect(jsonPath("$.items[0].categoryCode").value("VEGETABLE"))
				.andExpect(jsonPath("$.items[0].imageUrl").value("/images/ingredients/onion.webp"))
				.andExpect(jsonPath("$.items[0].discardedOn").value("2026-03-04"))
				.andExpect(jsonPath("$.items[0].amount").doesNotExist())
				.andExpect(jsonPath("$.items[1].amount").value(4000));
	}

	@Test
	void 사전에_없는_이름은_날짜별_품목과_버린_목록에서_카테고리_이미지를_준다() throws Exception {
		var response = mockMvc.perform(post(INGREDIENTS).cookie(cookie(owner)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"없는재료이름","categoryCode":"MEAT","storage":"FRIDGE","expirationDate":"2026-03-31","amount":1,"price":1000,"confirmedUnit":"EA"}
								"""))
				.andExpect(status().isCreated()).andReturn().getResponse();
		long id = json.readTree(response.getContentAsByteArray()).get("id").asLong();

		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", "2026-03-04").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].imageUrl").value("/images/categories/meat.png"));
		discardIngredient(owner, id);
		mockMvc.perform(get(EXPENSES + "/discarded-items").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[0].name").value("없는재료이름"))
				.andExpect(jsonPath("$.items[0].imageUrl").value("/images/categories/meat.png"));
	}

	@Test
	void 전부_버린_뒤에도_목록에_이름과_카테고리가_남고_월_경계를_지킨다() throws Exception {
		long february = registerIngredient(owner, "1500");
		clock.setNow(ZonedDateTime.parse("2026-02-28T23:59:59+09:00[Asia/Seoul]"));
		discardIngredient(owner, february);

		clock.setNow(ZonedDateTime.parse("2026-03-01T00:00:00+09:00[Asia/Seoul]"));
		long march = registerIngredient(owner, "2500");
		discardIngredient(owner, march);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients WHERE id in (?, ?)", Long.class,
				february, march)).isZero();

		mockMvc.perform(get(EXPENSES + "/discarded-items").param("month", "2026-02").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(1500))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].name").value("양파"))
				.andExpect(jsonPath("$.items[0].categoryCode").value("VEGETABLE"))
				.andExpect(jsonPath("$.items[0].discardedOn").value("2026-02-28"));
		mockMvc.perform(get(EXPENSES + "/patterns").param("month", "2026-03").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.discardedAmount").value(2500));
		mockMvc.perform(get(EXPENSES + "/discarded-items").param("month", "2026-03").cookie(cookie(owner)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalAmount").value(2500))
				.andExpect(jsonPath("$.items[0].discardedOn").value("2026-03-01"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"2025-09", "2026-04", "2026-13", "invalid"})
	void 잘못된_월은_400을_준다(String month) throws Exception {
		mockMvc.perform(get(EXPENSES + "/patterns").param("month", month).cookie(cookie(owner)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get(EXPENSES + "/discarded-items").param("month", month).cookie(cookie(owner)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"2025-09-30", "2026-04-01", "2026-02-31", " "})
	void 잘못된_날짜는_400을_준다(String date) throws Exception {
		mockMvc.perform(get(EXPENSES + "/daily-items").param("date", date).cookie(cookie(owner)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	// 같은 이름·같은 소비기한이면 냉장고에서 한 묶음으로 다뤄져(#614) 하나씩 고치거나 지울 수 없으므로, 넣을 때마다 소비기한을 하루씩 달리한다.
	private int registeredCount;

	private long registerIngredient(Long userId, String price) throws Exception {
		String expirationDate = java.time.LocalDate.of(2026, 3, 31).plusDays(registeredCount++).toString();
		var response = mockMvc.perform(post(INGREDIENTS).cookie(cookie(userId)).contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"name":"양파","categoryCode":"VEGETABLE","storage":"PANTRY","expirationDate":"%s","amount":1,"price":%s,"confirmedUnit":"EA"}
								""".formatted(expirationDate, price)))
				.andExpect(status().isCreated()).andReturn().getResponse();
		return json.readTree(response.getContentAsByteArray()).get("id").asLong();
	}

	private void patchIngredient(long ingredientId, String body) throws Exception {
		mockMvc.perform(patch(INGREDIENTS + "/" + ingredientId).cookie(cookie(owner))
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk());
	}

	private void updateExpensePrice(long ingredientId, Long price) {
		transactionTemplate.executeWithoutResult(status -> updateManualExpense.update(new Command(
				ingredientId, null, null, null, null, null, true, price)));
	}

	private String currentUnit(long ingredientId) {
		return jdbcTemplate.queryForObject("SELECT unit FROM ingredients WHERE id = ?", String.class, ingredientId);
	}

	private String manualUnit(long ingredientId) {
		return jdbcTemplate.queryForObject(
				"SELECT unit FROM manual_ingredient_expenses WHERE ingredient_id = ?", String.class, ingredientId);
	}

	private Long manualPrice(long ingredientId) {
		return jdbcTemplate.queryForObject(
				"SELECT price FROM manual_ingredient_expenses WHERE ingredient_id = ?", Long.class, ingredientId);
	}

	private void discardIngredient(Long userId, long ingredientId) throws Exception {
		mockMvc.perform(post(INGREDIENTS + "/" + ingredientId + "/consume").cookie(cookie(userId))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"type\":\"DISCARDED\",\"amount\":1}"))
				.andExpect(status().isOk());
	}

	private long registerReceipt(Long userId, String date, long price) throws Exception {
		var image = new MockMultipartFile("image", "receipt.jpg", "image/jpeg", new byte[]{1, 2, 3});
		var payload = new MockMultipartFile("payload", "", "application/json", """
				{"storeName":"동네마트","purchasedOn":"%s","items":[
				  {"name":"돼지고기","categoryCode":"MEAT","storage":"FRIDGE","amount":500,"price":%d}
				]}
				""".formatted(date, price).getBytes(StandardCharsets.UTF_8));
		var response = mockMvc.perform(multipart(RECEIPTS).file(image).file(payload).cookie(cookie(userId)))
				.andExpect(status().isCreated()).andReturn().getResponse();
		return json.readTree(response.getContentAsByteArray()).get("receiptId").asLong();
	}

	private Cookie cookie(Long userId) {
		return new Cookie("ACCESS_TOKEN", tokens.issueAccessToken(userId, UserRole.USER));
	}
}
