package com.remake.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

class NotificationApiTest extends IntegrationTestSupport {

	private static final String BASE = "/api/v1/user/notifications";
	private Long me;
	private Long other;

	@BeforeEach
	void setUpUsers() {
		me = createUser();
		other = createUser();
	}

	private MockHttpServletRequestBuilder as(Long userId, MockHttpServletRequestBuilder builder) {
		return builder.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId);
	}

	private void insertNotification(Long userId, String type, String message, LocalDateTime createdAt,
			LocalDateTime readAt) {
		insertNotification(userId, type, message, createdAt, readAt, null);
	}

	private void insertNotification(Long userId, String type, String message, LocalDateTime createdAt,
			LocalDateTime readAt, Long mealPlanId) {
		jdbcTemplate.update("""
				INSERT INTO notifications (user_id, type, message, read_at, created_at, meal_plan_id)
				VALUES (?, ?, ?, ?, ?, ?)
				""", userId, type, message, readAt, createdAt, mealPlanId);
	}

	@Test
	void 로그인_없으면_401이다() throws Exception {
		mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(BASE + "/summary")).andExpect(status().isUnauthorized());
		mockMvc.perform(patch(BASE + "/1/read")).andExpect(status().isUnauthorized());
	}

	@Test
	void 알림이_없으면_요약은_빈_값이다() throws Exception {
		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestId").doesNotExist())
				.andExpect(jsonPath("$.latestMessage").doesNotExist())
				.andExpect(jsonPath("$.latestType").doesNotExist())
				.andExpect(jsonPath("$.latestMealPlanId").doesNotExist())
				.andExpect(jsonPath("$.unreadCount").value(0))
				.andExpect(jsonPath("$.unreadMessages.length()").value(0));
	}

	@Test
	void 요약은_최근_알림_식별자와_문구와_안_읽은_수를_돌려준다() throws Exception {
		LocalDateTime t0 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRED", "오래된", t0, t0);
		clock.advance(Duration.ofMinutes(1));
		LocalDateTime t1 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRY_SOON", "최신 임박", t1, null);
		insertNotification(other, "EXPIRED", "남의것", t1, null);

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestMessage").value("최신 임박"))
				.andExpect(jsonPath("$.latestType").value("EXPIRY_SOON"))
				.andExpect(jsonPath("$.latestMealPlanId").doesNotExist())
				.andExpect(jsonPath("$.latestId").isNumber())
				.andExpect(jsonPath("$.unreadCount").value(1))
				.andExpect(jsonPath("$.unreadMessages.length()").value(1))
				.andExpect(jsonPath("$.unreadMessages[0]").value("최신 임박"));
	}

	@Test
	void 요약은_안_읽은_문구와_최신_type을_함께_돌려준다() throws Exception {
		LocalDateTime t0 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRED", "오래된", t0, t0);
		clock.advance(Duration.ofMinutes(1));
		LocalDateTime t1 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRY_SOON", "임박1", t1, null);
		clock.advance(Duration.ofMinutes(1));
		LocalDateTime t2 = LocalDateTime.now(clock);
		insertNotification(me, "MEAL_PLAN_COMPLETED", "완료", t2, null);
		insertNotification(other, "EXPIRED", "남의것", t2, null);

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestMessage").value("완료"))
				.andExpect(jsonPath("$.latestType").value("MEAL_PLAN_COMPLETED"))
				.andExpect(jsonPath("$.latestId").isNumber())
				.andExpect(jsonPath("$.unreadCount").value(2))
				.andExpect(jsonPath("$.unreadMessages.length()").value(2))
				.andExpect(jsonPath("$.unreadMessages[0]").value("완료"))
				.andExpect(jsonPath("$.unreadMessages[1]").value("임박1"));
	}

	@Test
	void 최신_식단표_완성_알림을_읽어도_요약은_같은_알림을_반환한다() throws Exception {
		LocalDateTime t0 = LocalDateTime.now(clock);
		Long mealPlanId = jdbcTemplate.queryForObject("""
				INSERT INTO meal_plans (user_id, start_date, purpose, meal_types, servings, generated_days, status, created_at, updated_at)
				VALUES (?, ?, 'BALANCED', 'BREAKFAST,LUNCH,DINNER', 2, 5, 'COMPLETED', ?, ?)
				RETURNING id
				""", Long.class, me, t0.toLocalDate(), t0, t0);
		insertNotification(me, "EXPIRY_SOON", "먼저 도착한 미읽음 알림", t0.minusMinutes(1), null);
		insertNotification(me, "MEAL_PLAN_COMPLETED", "식단표가 완성됐어요", t0, null, mealPlanId);

		String beforeReading = mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestType").value("MEAL_PLAN_COMPLETED"))
				.andExpect(jsonPath("$.latestMealPlanId").value(mealPlanId))
				.andExpect(jsonPath("$.unreadCount").value(2))
				.andReturn().getResponse().getContentAsString();
		Number latestId = JsonPath.read(beforeReading, "$.latestId");
		mockMvc.perform(as(me, patch(BASE + "/" + latestId + "/read")))
				.andExpect(status().isNoContent());

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.latestId").value(latestId))
				.andExpect(jsonPath("$.latestMessage").value("식단표가 완성됐어요"))
				.andExpect(jsonPath("$.latestType").value("MEAL_PLAN_COMPLETED"))
				.andExpect(jsonPath("$.latestMealPlanId").value(mealPlanId))
				.andExpect(jsonPath("$.unreadCount").value(1))
				.andExpect(jsonPath("$.unreadMessages.length()").value(1))
				.andExpect(jsonPath("$.unreadMessages[0]").value("먼저 도착한 미읽음 알림"));
	}

	@Test
	void 요약의_안_읽은_문구는_최근_5건까지다() throws Exception {
		LocalDateTime base = LocalDateTime.now(clock).minusDays(6);
		for (int i = 1; i <= 6; i++) {
			insertNotification(me, "EXPIRY_SOON", "미읽음" + i, base.plusDays(i), null);
		}

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(6))
				.andExpect(jsonPath("$.unreadMessages.length()").value(5))
				.andExpect(jsonPath("$.unreadMessages[0]").value("미읽음6"))
				.andExpect(jsonPath("$.unreadMessages[4]").value("미읽음2"))
				.andExpect(jsonPath("$.latestType").value("EXPIRY_SOON"))
				.andExpect(jsonPath("$.latestId").isNumber());
	}

	@Test
	void 목록은_최근순이고_조회해도_미읽음이_유지된다() throws Exception {
		LocalDateTime t0 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRED", "첫번째", t0, null);
		clock.advance(Duration.ofMinutes(1));
		LocalDateTime t1 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRY_SOON", "두번째", t1, null);

		mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[0].message").value("두번째"))
				.andExpect(jsonPath("$.content[0].type").value("EXPIRY_SOON"))
				.andExpect(jsonPath("$.content[0].mealPlanId").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[1].message").value("첫번째"))
				.andExpect(jsonPath("$.content[1].read").value(false))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(20))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.hasNext").value(false));

		Integer unread = jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL",
				Integer.class, me);
		assertThat(unread).isEqualTo(2);

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(jsonPath("$.unreadCount").value(2))
				.andExpect(jsonPath("$.latestMessage").value("두번째"));
	}

	@Test
	void 선택한_알림만_읽음이고_다시_열어도_다른_알림은_미읽음이다() throws Exception {
		LocalDateTime t0 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRED", "읽은것", t0, t0);
		clock.advance(Duration.ofMinutes(1));
		insertNotification(me, "EXPIRY_SOON", "새것", LocalDateTime.now(clock), null);
		insertNotification(me, "MEAL_PLAN_FAILED", "또 다른 미읽음", LocalDateTime.now(clock).minusSeconds(1), null);

		String firstResponse = mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].message").value("새것"))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[1].read").value(false))
				.andExpect(jsonPath("$.content[2].read").value(true))
				.andReturn().getResponse().getContentAsString();
		Number notificationId = JsonPath.read(firstResponse, "$.content[0].id");
		String readPath = BASE + "/" + notificationId + "/read";

		mockMvc.perform(as(other, patch(readPath))).andExpect(status().isNoContent());
		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(jsonPath("$.unreadCount").value(2));
		mockMvc.perform(as(me, patch(readPath))).andExpect(status().isNoContent());
		LocalDateTime firstReadAt = LocalDateTime.now(clock);
		clock.advance(Duration.ofMinutes(1));
		mockMvc.perform(as(me, patch(readPath))).andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT read_at FROM notifications WHERE id = ?",
				LocalDateTime.class, notificationId.longValue())).isEqualTo(firstReadAt);

		mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].read").value(true))
				.andExpect(jsonPath("$.content[1].read").value(false))
				.andExpect(jsonPath("$.content[2].read").value(true));
		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(jsonPath("$.unreadCount").value(1));
	}

	@Test
	void 남의_알림은_목록에_나오지_않는다() throws Exception {
		insertNotification(other, "EXPIRED", "남의것", LocalDateTime.now(clock), null);

		mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0))
				.andExpect(jsonPath("$.totalElements").value(0));
	}

	@Test
	void 목록은_페이징하고_다음_페이지가_있으면_hasNext다() throws Exception {
		// EXPIRED는 회원·하루 1건 유니크라, 페이징용으로 서로 다른 날짜·타입을 쓴다.
		LocalDateTime day0 = LocalDateTime.now(clock).minusDays(2);
		LocalDateTime day1 = LocalDateTime.now(clock).minusDays(1);
		LocalDateTime day2 = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRED", "첫번째", day0, null);
		insertNotification(me, "EXPIRED", "두번째", day1, null);
		insertNotification(me, "MEAL_PLAN_FAILED", "세번째", day2, null);

		mockMvc.perform(as(me, get(BASE).param("page", "0").param("size", "2")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(2))
				.andExpect(jsonPath("$.content[0].message").value("세번째"))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.hasNext").value(true));

		mockMvc.perform(as(me, get(BASE).param("page", "1").param("size", "2")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].message").value("첫번째"))
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@Test
	void 다음_페이지와_재방문에서도_선택하지_않은_알림은_미읽음이다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		for (int i = 1; i <= 21; i++) {
			insertNotification(me, "EXPIRY_SOON", "미읽음" + i, now.minusSeconds(i), null);
		}
		insertNotification(me, "EXPIRED", "이미 읽음", now.minusMinutes(1), now.minusSeconds(1));
		insertNotification(other, "EXPIRED", "다른 회원의 미읽음", now, null);

		String firstResponse = mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.hasNext").value(true))
				.andReturn().getResponse().getContentAsString();
		String openedAt = JsonPath.read(firstResponse, "$.openedAt");

		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(21));
		mockMvc.perform(as(other, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(1));
		mockMvc.perform(as(me, get(BASE).param("page", "1").param("openedAt", openedAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.openedAt").value(openedAt))
				.andExpect(jsonPath("$.content[0].message").value("미읽음21"))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[1].read").value(true));

		String reopenResponse = mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andReturn().getResponse().getContentAsString();
		String reopenedAt = JsonPath.read(reopenResponse, "$.openedAt");
		mockMvc.perform(as(me, get(BASE).param("page", "1").param("openedAt", reopenedAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[1].read").value(true));
	}

	@Test
	void 다음_페이지는_방문_중_새로_온_알림을_첫_방문에_넣거나_읽음_처리하지_않는다() throws Exception {
		LocalDateTime now = LocalDateTime.now(clock);
		insertNotification(me, "EXPIRY_SOON", "이전 알림", now.minusSeconds(1), null);
		insertNotification(me, "MEAL_PLAN_FAILED", "가장 최근 알림", now, null);
		String firstResponse = mockMvc.perform(as(me, get(BASE).param("size", "1")))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		String openedAt = JsonPath.read(firstResponse, "$.openedAt");

		clock.advance(Duration.ofSeconds(1));
		insertNotification(me, "EXPIRY_SOON", "스크롤 중 새 알림", LocalDateTime.now(clock), null);
		mockMvc.perform(as(me, get(BASE).param("page", "1").param("size", "1").param("openedAt", openedAt)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[0].message").value("이전 알림"))
				.andExpect(jsonPath("$.content[0].read").value(false));
		// 이전 클라이언트가 openedAt 없이 다음 페이지를 불러와도 읽음 처리는 하지 않는다.
		mockMvc.perform(as(me, get(BASE).param("page", "1").param("size", "1")))
				.andExpect(status().isOk());
		mockMvc.perform(as(me, get(BASE + "/summary")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unreadCount").value(3));

		mockMvc.perform(as(me, get(BASE)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content[0].message").value("스크롤 중 새 알림"))
				.andExpect(jsonPath("$.content[0].read").value(false))
				.andExpect(jsonPath("$.content[1].read").value(false));
	}
}
