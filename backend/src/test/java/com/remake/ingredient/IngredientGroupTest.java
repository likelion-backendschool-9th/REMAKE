package com.remake.ingredient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

// 냉장고 목록에서 같은 재료·같은 소비기한 묶기(#614). 원본 행은 그대로 두고 목록·요약·사용·폐기만 묶음으로 다룬다. 오늘은 2026-03-04이다.
class IngredientGroupTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/ingredients";
	private static final LocalDate TODAY = LocalDate.of(2026, 3, 4);

	private Long me;
	private Long other;

	@BeforeEach
	void setUpUsers() {
		me = createUser();
		other = createUser();
	}

	/** 실온 참기름(ml). 남은 양·처음 양은 amount, 소비기한은 daysLeft일 뒤 */
	private Long sesameOil(Long userId, int daysLeft, String amount, Long price) {
		Long id = createIngredient(userId, "SEASONING", "참기름", TODAY.plusDays(daysLeft), price);
		jdbcTemplate.update("UPDATE ingredients SET amount = ?, initial_amount = ?, unit = 'ML', storage = 'PANTRY'"
				+ " WHERE id = ?", new BigDecimal(amount), new BigDecimal(amount), id);
		return id;
	}

	private MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	private MockHttpServletRequestBuilder consume(Long id, String type, String amount) {
		return as(me, post(URL + "/" + id + "/consume").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"type\": \"" + type + "\", \"amount\": " + amount + " }"));
	}

	private BigDecimal amountOf(Long id) {
		return jdbcTemplate.queryForObject("SELECT amount FROM ingredients WHERE id = ?", BigDecimal.class, id);
	}

	private boolean exists(Long id) {
		return jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients WHERE id = ?", Long.class, id) > 0;
	}

	// ---- 목록·요약 ----

	@Test
	void 같은_재료_같은_소비기한은_한_줄로_묶고_양을_더한다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(as(me, get(URL)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(first))
				.andExpect(jsonPath("$.items[0].name").value("참기름"))
				.andExpect(jsonPath("$.items[0].amount").value(20))
				.andExpect(jsonPath("$.items[0].unit").value("ML"))
				.andExpect(jsonPath("$.items[0].dDay").value(180))
				.andExpect(jsonPath("$.items[0].ingredientIds", contains(first.intValue(), second.intValue())));
		// 원본 행은 합치지 않는다
		assertThat(amountOf(first)).isEqualByComparingTo("15");
		assertThat(amountOf(second)).isEqualByComparingTo("5");
	}

	@Test
	void 소비기한_보관_위치_단위_카테고리_사용자가_다르면_따로_보인다() throws Exception {
		Long base = sesameOil(me, 180, "15", null);
		Long otherDate = sesameOil(me, 181, "5", null);
		Long otherStorage = sesameOil(me, 180, "5", null);
		jdbcTemplate.update("UPDATE ingredients SET storage = 'FRIDGE' WHERE id = ?", otherStorage);
		Long otherUnit = sesameOil(me, 180, "5", null);
		jdbcTemplate.update("UPDATE ingredients SET unit = 'G' WHERE id = ?", otherUnit);
		Long otherCategory = sesameOil(me, 180, "5", null);
		jdbcTemplate.update("UPDATE ingredients SET category_id = ? WHERE id = ?", categoryId("ETC"), otherCategory);
		sesameOil(other, 180, "5", null);

		mockMvc.perform(as(me, get(URL)))
				.andExpect(jsonPath("$.items.length()").value(5))
				.andExpect(jsonPath("$.items[0].id").value(base))
				.andExpect(jsonPath("$.items[0].amount").value(15))
				.andExpect(jsonPath("$.items[0].ingredientIds", contains(base.intValue())))
				.andExpect(jsonPath("$.items[4].id").value(otherDate));
	}

	@Test
	void 요약은_목록처럼_묶음_하나를_한_개로_센다() throws Exception {
		sesameOil(me, 1, "15", null);
		sesameOil(me, 1, "5", null);
		sesameOil(me, 10, "5", null);

		mockMvc.perform(as(me, get(URL + "/summary")))
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.soon").value(1))
				.andExpect(jsonPath("$.ok").value(1));
		mockMvc.perform(as(me, get(URL))).andExpect(jsonPath("$.items.length()").value(2));
	}

	@Test
	void 거르기_뒤에도_묶음이_유지된다() throws Exception {
		Long first = sesameOil(me, 1, "15", null);
		sesameOil(me, 1, "5", null);

		mockMvc.perform(as(me, get(URL).param("status", "SOON").param("storage", "PANTRY")))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(first))
				.andExpect(jsonPath("$.items[0].amount").value(20));
	}

	// ---- 사용·폐기 ----

	@Test
	void 묶음에서_쓰면_먼저_등록된_행부터_빼고_다_쓴_행은_지운다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(first, "USED", "18"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingAmount").value(2))
				.andExpect(jsonPath("$.deleted").value(false));

		assertThat(exists(first)).isFalse();
		assertThat(amountOf(second)).isEqualByComparingTo("2");
		// 기록은 원본 행별로 남는다(다 쓴 행은 재료 연결 없이)
		List<Map<String, Object>> logs = jdbcTemplate.queryForList(
				"SELECT ingredient_id, amount, type FROM ingredient_logs ORDER BY id");
		assertThat(logs).hasSize(2);
		assertThat(logs.get(0).get("ingredient_id")).isNull();
		assertThat((BigDecimal) logs.get(0).get("amount")).isEqualByComparingTo("15");
		assertThat(logs.get(1).get("ingredient_id")).isEqualTo(second);
		assertThat((BigDecimal) logs.get(1).get("amount")).isEqualByComparingTo("3");
		mockMvc.perform(as(me, get(URL)))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(second))
				.andExpect(jsonPath("$.items[0].amount").value(2));
	}

	@Test
	void 묶음_어느_원본_id로_보내도_먼저_등록된_행부터_뺀다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(second, "USED", "4")).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingAmount").value(16));

		assertThat(amountOf(first)).isEqualByComparingTo("11");
		assertThat(amountOf(second)).isEqualByComparingTo("5");
	}

	@Test
	void 묶음을_모두_쓰면_원본이_모두_지워지고_deleted가_true다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(first, "USED", "20"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingAmount").value(0))
				.andExpect(jsonPath("$.deleted").value(true));

		assertThat(exists(first)).isFalse();
		assertThat(exists(second)).isFalse();
		mockMvc.perform(as(me, get(URL))).andExpect(jsonPath("$.items.length()").value(0));
	}

	@Test
	void 묶음_합계보다_많이_빼면_INSUFFICIENT_QUANTITY이고_아무것도_바뀌지_않는다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(first, "USED", "20.001"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"))
				.andExpect(jsonPath("$.details.remaining").value(20));

		assertThat(amountOf(first)).isEqualByComparingTo("15");
		assertThat(amountOf(second)).isEqualByComparingTo("5");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredient_logs", Long.class)).isZero();
	}

	@Test
	void 묶음에서_버리면_금액은_원본마다_그_행의_가격으로_계산해_더한다() throws Exception {
		// 15ml 3000원(1ml 200원) + 5ml 가격 없음. 18ml를 버리면 15ml는 3000원, 3ml는 금액 없음
		Long first = sesameOil(me, 180, "15", 3000L);
		Long second = sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(first, "DISCARDED", "18"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.costAmount").value(3000));

		assertThat(jdbcTemplate.queryForList("SELECT cost_amount FROM ingredient_logs ORDER BY id", Long.class))
				.containsExactly(3000L, null);
		assertThat(amountOf(second)).isEqualByComparingTo("2");
	}

	@Test
	void 묶음에서_쓰면_이벤트는_한_번만_보내고_비율은_처음_양의_합_기준이다() throws Exception {
		Long first = sesameOil(me, 180, "15", null);
		sesameOil(me, 180, "5", null);

		mockMvc.perform(consume(first, "USED", "18")).andExpect(status().isOk());

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM events", Long.class)).isEqualTo(1);
		String props = jdbcTemplate.queryForObject("SELECT properties::text FROM events", String.class);
		assertThat(props).contains("\"use_via\": \"manual\"", "\"category_code\": \"SEASONING\"",
				"\"used_ratio\": 0.9").doesNotContain("참기름");
	}

	@Test
	void 다른_사용자의_같은_재료는_묶음에서_빼지_않는다() throws Exception {
		Long mine = sesameOil(me, 180, "15", null);
		Long theirs = sesameOil(other, 180, "5", null);

		mockMvc.perform(consume(mine, "USED", "16"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INSUFFICIENT_QUANTITY"));
		mockMvc.perform(consume(theirs, "USED", "1")).andExpect(status().isNotFound());
		assertThat(amountOf(theirs)).isEqualByComparingTo("5");
	}

	@Test
	void 같은_묶음을_동시에_써도_합계가_맞고_기록이_어긋나지_않는다() throws Exception {
		for (int round = 0; round < 10; round++) {
			jdbcTemplate.update("DELETE FROM ingredient_logs");
			jdbcTemplate.update("DELETE FROM ingredients WHERE user_id = ?", me);
			Long first = sesameOil(me, 180, "15", null);
			Long second = sesameOil(me, 180, "5", null);
			ExecutorService pool = Executors.newFixedThreadPool(2);
			CyclicBarrier start = new CyclicBarrier(2);
			try {
				List<Future<Integer>> futures = new ArrayList<>();
				for (Long target : List.of(first, second)) {
					futures.add(pool.submit(() -> {
						start.await();
						return mockMvc.perform(consume(target, "USED", "8")).andReturn().getResponse().getStatus();
					}));
				}
				for (Future<Integer> future : futures) {
					assertThat(future.get()).isEqualTo(200);
				}
			} finally {
				pool.shutdownNow();
			}
			BigDecimal left = jdbcTemplate.queryForObject(
					"SELECT coalesce(sum(amount), 0) FROM ingredients WHERE user_id = ?", BigDecimal.class, me);
			BigDecimal logged = jdbcTemplate.queryForObject("SELECT sum(amount) FROM ingredient_logs",
					BigDecimal.class);
			assertThat(left).isEqualByComparingTo("4");
			assertThat(logged).isEqualByComparingTo("16");
		}
	}
}
