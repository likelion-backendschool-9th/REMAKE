package com.remake.monitoring;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class MonitoringApiTest extends IntegrationTestSupport {

	private static final LocalDateTime IN_PERIOD = LocalDateTime.of(2026, 3, 3, 15, 0);
	private static final LocalDateTime TODAY = LocalDateTime.of(2026, 3, 4, 9, 0);

	@Autowired
	private JwtTokenPort jwtTokens;

	@Test
	void USER_쿠키로_대시보드를_보면_403이다() throws Exception {
		Long userId = createUser();
		Cookie access = new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(userId, UserRole.USER));

		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(access))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
	}

	@Test
	void 이벤트가_없으면_비율은_null이고_주차는_8개다() throws Exception {
		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.northStar.rate").value(nullValue()))
				.andExpect(jsonPath("$.northStar.diffFromLastWeek").value(nullValue()))
				.andExpect(jsonPath("$.northStar.weekly", hasSize(8)))
				.andExpect(jsonPath("$.northStar.weekly[0].weekStart").value("2026-01-12"))
				.andExpect(jsonPath("$.northStar.weekly[0].rate").value(nullValue()))
				.andExpect(jsonPath("$.northStar.weekly[7].weekStart").value("2026-03-02"))
				.andExpect(jsonPath("$.pendingReportCount").value(0))
				.andExpect(jsonPath("$.discardedAmount.amount").value(0))
				.andExpect(jsonPath("$.discardedAmount.noPriceCount").value(0))
				.andExpect(jsonPath("$.kpis", hasSize(8)))
				.andExpect(jsonPath("$.kpis[0].metricId").value("M01"))
				.andExpect(jsonPath("$.kpis[0].value").value(nullValue()))
				.andExpect(jsonPath("$.kpis[0].target").value(0.7))
				.andExpect(jsonPath("$.kpis[0].achieved").value(nullValue()))
				.andExpect(jsonPath("$.kpis[3].metricId").value("M04"))
				.andExpect(jsonPath("$.kpis[3].target").value(0.2))
				.andExpect(jsonPath("$.kpis[7].metricId").value("M15"))
				.andExpect(jsonPath("$.anomalies", hasSize(0)));
	}

	@Test
	void 기간_안_이벤트로_북극성과_퍼널을_계산한다() throws Exception {
		Long first = createUser();
		Long second = createUser();
		insertEvent("ingredient_used", first, false, IN_PERIOD, "{}");
		insertEvent("ingredient_used", first, false, IN_PERIOD, "{}");
		insertEvent("ingredient_discarded", second, false, IN_PERIOD, "{}");
		insertEvent("ingredient_discarded", second, false, IN_PERIOD, "{}");
		insertEvent("ingredient_used", first, true, IN_PERIOD, "{}");
		insertEvent("ingredient_used", first, false, TODAY, "{}");
		insertEvent("login_succeeded", first, false, IN_PERIOD, "{}");
		insertEvent("login_succeeded", second, false, IN_PERIOD, "{}");
		insertEvent("signup_completed", first, false, IN_PERIOD, "{}");
		insertEvent("ingredient_added", first, false, IN_PERIOD, "{}");

		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.northStar.rate").value(0.5));

		mockMvc.perform(get("/api/v1/admin/funnels").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.core[0].eventName").value("login_succeeded"))
				.andExpect(jsonPath("$.core[0].userCount").value(2))
				.andExpect(jsonPath("$.core[0].rateFromPrev").value(nullValue()))
				.andExpect(jsonPath("$.core[0].dropHigh").value(false))
				.andExpect(jsonPath("$.core[1].eventName").value("signup_completed"))
				.andExpect(jsonPath("$.core[1].userCount").value(1))
				.andExpect(jsonPath("$.core[1].rateFromPrev").value(0.5))
				.andExpect(jsonPath("$.core[1].dropHigh").value(true))
				.andExpect(jsonPath("$.core[2].userCount").value(0))
				.andExpect(jsonPath("$.core[2].dropHigh").value(true))
				.andExpect(jsonPath("$.core[3].eventName").value("ingredient_added"))
				.andExpect(jsonPath("$.core[3].userCount").value(1))
				.andExpect(jsonPath("$.core[3].rateFromPrev").value(nullValue()))
				.andExpect(jsonPath("$.receipt[0].userCount").value(0))
				.andExpect(jsonPath("$.receipt[0].dropHigh").value(false));
	}

	@Test
	void 이벤트_검색은_최신순이고_시드를_뺀다() throws Exception {
		Long userId = createUser();
		Long other = createUser();
		insertEvent("login_succeeded", userId, false, IN_PERIOD, "{\"provider\":\"kakao\"}");
		insertEvent("app_opened", userId, true, IN_PERIOD.plusHours(1), "{}");
		insertEvent("ingredient_added", other, false, IN_PERIOD.plusHours(2), "{\"category_code\":\"MEAT\"}");

		Cookie admin = adminCookie();
		mockMvc.perform(get("/api/v1/admin/events").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content", hasSize(2)))
				.andExpect(jsonPath("$.content[0].eventName").value("ingredient_added"))
				.andExpect(jsonPath("$.content[0].userId").value(other))
				.andExpect(jsonPath("$.content[0].isSeed").value(false))
				.andExpect(jsonPath("$.content[0].properties.category_code").value("MEAT"))
				.andExpect(jsonPath("$.content[0].occurredAt").value("2026-03-03T17:00:00+09:00"))
				.andExpect(jsonPath("$.content[1].eventName").value("login_succeeded"))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.hasNext").value(false));

		mockMvc.perform(get("/api/v1/admin/events").param("excludeSeed", "false").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.content[1].eventName").value("app_opened"))
				.andExpect(jsonPath("$.content[1].isSeed").value(true));

		mockMvc.perform(get("/api/v1/admin/events").param("name", "login_succeeded").param("userId", String.valueOf(userId))
						.cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].eventName").value("login_succeeded"))
				.andExpect(jsonPath("$.content[0].source").value("SERVER"));
	}

	@Test
	void 모르는_탭과_기간은_400이다() throws Exception {
		Cookie admin = adminCookie();
		mockMvc.perform(get("/api/v1/admin/metrics/not-a-tab").cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(get("/api/v1/admin/dashboard").param("period", "YESTERDAY").cookie(admin))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 지표_탭은_카드와_7일_시계열을_돌려준다() throws Exception {
		Cookie admin = adminCookie();
		expectTab(admin, "registration", 3);
		mockMvc.perform(get("/api/v1/admin/metrics/registration").cookie(admin))
				.andExpect(jsonPath("$.cards[0].metricId").value("M03"))
				.andExpect(jsonPath("$.cards[1].metricId").value("M04"))
				.andExpect(jsonPath("$.cards[2].metricId").value("M05"))
				.andExpect(jsonPath("$.tables[0].key").value("scanResults"));
		expectTab(admin, "consumption", 3);
		expectTab(admin, "ai", 4);
		expectTab(admin, "meal-plan-cart", 3);
		expectTab(admin, "shared", 3);
		expectTab(admin, "retention", 3);
		expectTab(admin, "cost", 3);
		expectTab(admin, "error", 1);
	}

	private void expectTab(Cookie admin, String tab, int cards) throws Exception {
		mockMvc.perform(get("/api/v1/admin/metrics/" + tab).cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cards", hasSize(cards)))
				.andExpect(jsonPath("$.tables").isArray())
				.andExpect(jsonPath("$.daily", hasSize(7)));
	}

	@Test
	void 숫자가_아닌_OCR_수정_건수는_지표_조회를_실패시키지_않는다() throws Exception {
		Long userId = createUser();
		insertEvent("receipt_result_abandoned", userId, false, IN_PERIOD,
				"{\"edited_item_count\": true, \"deleted_item_count\": \"abc\", \"ocr_item_count\": true}");
		insertEvent("receipt_saved", userId, false, IN_PERIOD,
				"{\"edited_item_count\": 1, \"deleted_item_count\": 0, \"ocr_item_count\": 4}");

		Cookie admin = adminCookie();
		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kpis[3].metricId").value("M04"))
				.andExpect(jsonPath("$.kpis[3].value").value(0.25));
		mockMvc.perform(get("/api/v1/admin/metrics/registration").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cards[1].metricId").value("M04"))
				.andExpect(jsonPath("$.cards[1].value").value(0.25));
	}

	@Test
	void 확인할_날이_지나지_않은_가입은_리텐션_분모에서_뺀다() throws Exception {
		Long matured = createUser();
		Long recent = createUser();
		Long waiting = createUser();
		insertEvent("signup_completed", matured, false, LocalDateTime.of(2026, 2, 10, 9, 0), "{}");
		insertEvent("app_opened", matured, false, LocalDateTime.of(2026, 2, 17, 9, 0), "{}");
		insertEvent("signup_completed", recent, false, LocalDateTime.of(2026, 2, 26, 9, 0), "{}");
		insertEvent("app_opened", recent, false, LocalDateTime.of(2026, 2, 27, 9, 0), "{}");
		insertEvent("signup_completed", waiting, false, LocalDateTime.of(2026, 3, 3, 9, 0), "{}");
		insertEvent("app_opened", waiting, false, LocalDateTime.of(2026, 3, 3, 10, 0), "{}");

		Cookie admin = adminCookie();
		mockMvc.perform(get("/api/v1/admin/metrics/retention").param("period", "LAST_7_DAYS").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cards[0].value").value(1))
				.andExpect(jsonPath("$.cards[1].value").value(nullValue()));
		mockMvc.perform(get("/api/v1/admin/metrics/retention").param("period", "LAST_30_DAYS").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.cards[0].value").value(0.5))
				.andExpect(jsonPath("$.cards[1].value").value(1));
		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.kpis[7].value").value(1));
	}

	@Test
	void 공유_상위는_저장_이벤트_수_순이고_저장이_없는_글은_빠진다() throws Exception {
		Long userId = createUser();
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("10"));
		insertEvent("shared_recipe_viewed", userId, false, IN_PERIOD,
				"{\"shared_recipe_id\":10,\"view_from\":\"ranking\",\"rank_bucket\":\"1-3\"}");
		insertEvent("shared_recipe_viewed", userId, false, IN_PERIOD,
				"{\"shared_recipe_id\":10,\"view_from\":\"ranking\",\"rank_bucket\":\"1-3\"}");
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("30"));
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("30"));
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("30"));
		insertEvent("shared_recipe_reported", userId, false, IN_PERIOD,
				"{\"shared_recipe_id\":30,\"report_reason\":\"ad_title\"}");
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("20"));
		insertEvent("recipe_saved", userId, false, IN_PERIOD, sharedSave("20"));
		insertEvent("shared_recipe_viewed", userId, false, IN_PERIOD,
				"{\"shared_recipe_id\":40,\"view_from\":\"ranking\",\"rank_bucket\":\"4-10\"}");

		mockMvc.perform(get("/api/v1/admin/metrics/shared").cookie(adminCookie()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tables[0].key").value("topViewed"))
				.andExpect(jsonPath("$.tables[0].rows", hasSize(3)))
				.andExpect(jsonPath("$.tables[0].rows[0].sharedRecipeId").value("30"))
				.andExpect(jsonPath("$.tables[0].rows[0].saves").value(3))
				.andExpect(jsonPath("$.tables[0].rows[0].views").value(0))
				.andExpect(jsonPath("$.tables[0].rows[0].reports").value(1))
				.andExpect(jsonPath("$.tables[0].rows[1].sharedRecipeId").value("20"))
				.andExpect(jsonPath("$.tables[0].rows[1].saves").value(2))
				.andExpect(jsonPath("$.tables[0].rows[2].sharedRecipeId").value("10"))
				.andExpect(jsonPath("$.tables[0].rows[2].saves").value(1))
				.andExpect(jsonPath("$.tables[0].rows[2].views").value(2));
	}

	@Test
	void 신고_이상_징후는_3건부터_뜨고_OCR_실패는_1건이어도_뜬다() throws Exception {
		Long userId = createUser();
		LocalDateTime recentHour = LocalDateTime.of(2026, 3, 4, 9, 30);
		LocalDateTime usualHour = LocalDateTime.of(2026, 3, 3, 9, 30);
		insertEvent("receipt_scan_succeeded", userId, false, usualHour, "{}");
		insertEvent("receipt_scan_failed", userId, false, recentHour, "{}");
		insertEvent("shared_recipe_reported", userId, false, recentHour,
				"{\"shared_recipe_id\":1,\"report_reason\":\"ad_title\"}");
		insertEvent("shared_recipe_reported", userId, false, recentHour,
				"{\"shared_recipe_id\":2,\"report_reason\":\"other\"}");

		Cookie admin = adminCookie();
		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anomalies", hasSize(1)))
				.andExpect(jsonPath("$.anomalies[0].metric").value("ocrFailRate"));

		insertEvent("shared_recipe_reported", userId, false, recentHour,
				"{\"shared_recipe_id\":3,\"report_reason\":\"dangerous_recipe\"}");
		mockMvc.perform(get("/api/v1/admin/dashboard").cookie(admin))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anomalies", hasSize(2)))
				.andExpect(jsonPath("$.anomalies[0].metric").value("ocrFailRate"))
				.andExpect(jsonPath("$.anomalies[1].metric").value("reportCount"));
	}

	private static String sharedSave(String sharedRecipeId) {
		return "{\"recipe_id\":1,\"save_source\":\"shared\",\"cart_added_count\":0,\"shared_recipe_id\":"
				+ sharedRecipeId + "}";
	}

	private Cookie adminCookie() {
		Long adminId = createUser();
		jdbcTemplate.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", adminId);
		return new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(adminId, UserRole.ADMIN));
	}

	private void insertEvent(String name, Long userId, boolean seed, LocalDateTime occurredAt, String properties) {
		jdbcTemplate.update("""
				INSERT INTO events (event_name, user_id, session_id, source, screen, properties, platform,
				                    app_version, is_seed, occurred_at, created_at)
				VALUES (?, ?, 'sess', 'SERVER', 'fridge_list', ?::jsonb, 'WEB', '1.0.0', ?, ?, ?)
				""", name, userId, properties, seed, occurredAt, occurredAt);
	}
}
