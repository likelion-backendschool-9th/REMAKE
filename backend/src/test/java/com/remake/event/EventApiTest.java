package com.remake.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.remake.event.adapter.in.web.EventController;
import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

class EventApiTest extends IntegrationTestSupport {

	@Test
	void 클라이언트_이벤트를_수집하고_모르는_이름은_거절한다() throws Exception {
		Long userId = createUser();
		String body = """
				{
				  "events": [
				    {
				      "name": "app_opened",
				      "screen": "login",
				      "sessionId": "s-1",
				      "occurredAt": "2026-03-04T10:00:00+09:00",
				      "properties": { "entry_source": "direct", "is_standalone": true, "email": "x@y.com" }
				    },
				    { "name": "not_a_real_event", "screen": "login", "properties": {} },
				    { "name": "login_succeeded", "screen": "login", "properties": { "provider": "kakao" } }
				  ]
				}
				""";

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.header(EventController.HEADER_PLATFORM, "PWA")
						.header(EventController.HEADER_APP_VERSION, "1.0.0")
						.content(body))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.accepted").value(1))
				.andExpect(jsonPath("$.rejected").value(2));

		Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class);
		assertThat(count).isEqualTo(1);
		String name = jdbcTemplate.queryForObject("SELECT event_name FROM events", String.class);
		assertThat(name).isEqualTo("app_opened");
		String props = jdbcTemplate.queryForObject("SELECT properties::text FROM events", String.class);
		assertThat(props).contains("entry_source").doesNotContain("email");
		assertThat(jdbcTemplate.queryForObject("SELECT platform FROM events", String.class)).isEqualTo("PWA");
		assertThat(jdbcTemplate.queryForObject("SELECT source FROM events", String.class)).isEqualTo("CLIENT");
		assertThat(jdbcTemplate.queryForObject("SELECT user_id FROM events", Long.class)).isEqualTo(userId);
	}

	@Test
	void 최대_묶음_50개를_한_번에_모두_저장한다() throws Exception {
		Long userId = createUser();
		// 일괄 INSERT가 여러 행 INSERT(32·16·2행)로 나뉘어도 순서·값이 그대로 들어가는지 본다
		String events = IntStream.range(0, 50)
				.mapToObj(i -> """
						{ "name": "screen_viewed", "screen": "fridge_list", "sessionId": "batch-%d",
						  "occurredAt": "2026-03-04T10:00:%02d+09:00",
						  "properties": { "screen_name": "fridge_list", "previous_screen": "home" } }
						""".formatted(i, i))
				.collect(Collectors.joining(",", "{\"events\":[", "]}"));

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(events))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.accepted").value(50))
				.andExpect(jsonPath("$.rejected").value(0));

		assertThat(jdbcTemplate.queryForObject("""
				SELECT COUNT(*) FROM events
				WHERE user_id = ? AND properties->>'screen_name' = 'fridge_list' AND properties->>'previous_screen' = 'home'
				""", Integer.class, userId)).isEqualTo(50);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(DISTINCT session_id) FROM events", Integer.class))
				.isEqualTo(50);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT session_id FROM events WHERE occurred_at = '2026-03-04 10:00:49'", String.class))
				.isEqualTo("batch-49");
	}

	@Test
	void 같은_회원이_같은_clientEventId를_다시_보내면_한_번만_저장한다() throws Exception {
		Long userId = createUser();
		// 떠날 때 보낸 묶음(응답 못 받음)을 다음 페이지가 다시 보내고, 새 이벤트 하나가 붙은 상황
		String first = ingestBody(viewed("c-1"), viewed("c-2"));
		String resent = ingestBody(viewed("c-1"), viewed("c-2"), viewed("c-3"));

		postEvents(userId, first).andExpect(jsonPath("$.accepted").value(2));
		// 이미 저장한 것도 accepted로 센다: 프론트는 받은 것으로 보고 큐에서 뺀다
		postEvents(userId, resent)
				.andExpect(jsonPath("$.accepted").value(3))
				.andExpect(jsonPath("$.rejected").value(0));

		assertThat(jdbcTemplate.queryForList(
				"SELECT client_event_id FROM events WHERE user_id = ? ORDER BY client_event_id", String.class, userId))
				.containsExactly("c-1", "c-2", "c-3");
	}

	@Test
	void 같은_묶음_안의_같은_clientEventId도_한_번만_저장한다() throws Exception {
		Long userId = createUser();

		postEvents(userId, ingestBody(viewed("dup"), viewed("dup"), viewed("other")))
				.andExpect(jsonPath("$.accepted").value(3));

		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE user_id = ?", Integer.class, userId)).isEqualTo(2);
	}

	@Test
	void clientEventId가_같아도_회원이_다르면_각각_저장한다() throws Exception {
		Long userA = createUser();
		Long userB = createUser();

		postEvents(userA, ingestBody(viewed("same-id")));
		postEvents(userB, ingestBody(viewed("same-id")));

		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE client_event_id = 'same-id'", Integer.class)).isEqualTo(2);
	}

	@Test
	void clientEventId가_없거나_형식이_틀리면_거르지_않고_매번_저장한다() throws Exception {
		Long userId = createUser();
		// 이전 앱(id 없음), 허용 문자 밖, 64자 초과
		String body = ingestBody(viewed(null), viewed("has space"), viewed("x".repeat(65)));

		postEvents(userId, body).andExpect(jsonPath("$.accepted").value(3));
		postEvents(userId, body).andExpect(jsonPath("$.accepted").value(3));

		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM events WHERE user_id = ? AND client_event_id IS NULL", Integer.class, userId))
				.isEqualTo(6);
	}

	@Test
	void null_속성_이벤트만_거절하고_같은_배치의_정상_이벤트는_저장한다() throws Exception {
		String body = """
				{
				  "events": [
				    {
				      "name": "app_opened",
				      "screen": "login",
				      "properties": { "entry_source": null, "is_standalone": true }
				    },
				    {
				      "name": "app_opened",
				      "screen": "login",
				      "properties": { "entry_source": "direct", "is_standalone": false }
				    }
				  ]
				}
				""";

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser())
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.accepted").value(1))
				.andExpect(jsonPath("$.rejected").value(1));

		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Integer.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT properties->>'entry_source' FROM events", String.class))
				.isEqualTo("direct");
	}

	@Test
	void 허용_속성에_자유_입력이_오면_거절한다() throws Exception {
		String body = """
				{
				  "events": [
				    {
				      "name": "app_opened",
				      "screen": "login",
				      "properties": { "entry_source": "leak@example.com", "is_standalone": true }
				    },
				    {
				      "name": "app_opened",
				      "screen": "login",
				      "properties": { "entry_source": "direct", "is_standalone": true }
				    }
				  ]
				}
				""";

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser())
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.accepted").value(1))
				.andExpect(jsonPath("$.rejected").value(1));
	}

	@Test
	void 배치가_50개를_넘으면_EVENT_BATCH_TOO_LARGE() throws Exception {
		String events = IntStream.range(0, 51)
				.mapToObj(i -> """
						{"name":"app_opened","screen":"login","properties":{"entry_source":"direct","is_standalone":false}}
						""")
				.collect(Collectors.joining(","));

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser())
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"events\":[" + events + "]}"))
				.andExpect(status().isContentTooLarge())
				.andExpect(jsonPath("$.code").value("EVENT_BATCH_TOO_LARGE"));
	}

	@Autowired
	private EventTracker eventTracker;

	@Test
	void 공통_헤더가_틀리거나_길어도_500_없이_저장하고_그_값만_비운다() throws Exception {
		Long userId = createUser();
		String longSession = "s".repeat(101);
		String longScreen = "x".repeat(101);
		String body = """
				{
				  "events": [
				    {
				      "name": "app_opened",
				      "screen": "%s",
				      "sessionId": "%s",
				      "properties": { "entry_source": "direct", "is_standalone": false }
				    }
				  ]
				}
				""".formatted(longScreen, longSession);

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.header(EventController.HEADER_PLATFORM, "p".repeat(300))
						.header(EventController.HEADER_APP_VERSION, "9".repeat(51))
						.content(body))
				.andExpect(status().isAccepted())
				.andExpect(jsonPath("$.accepted").value(1))
				.andExpect(jsonPath("$.rejected").value(0));

		var row = jdbcTemplate.queryForMap("SELECT platform, app_version, session_id, screen FROM events");
		assertThat(row.get("platform")).isNull();
		assertThat(row.get("app_version")).isNull();
		assertThat(row.get("session_id")).isNull();
		assertThat(row.get("screen")).isNull();
	}

	@Test
	void 플랫폼_헤더는_대소문자와_상관없이_정의된_값만_남긴다() throws Exception {
		Long userId = createUser();

		mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.header(EventController.HEADER_PLATFORM, " twa ")
						.header(EventController.HEADER_APP_VERSION, "0.1.0")
						.content("""
								{ "events": [ { "name": "app_opened", "screen": "login",
								  "properties": { "entry_source": "direct", "is_standalone": true } } ] }
								"""))
				.andExpect(status().isAccepted());

		var row = jdbcTemplate.queryForMap("SELECT platform, app_version FROM events");
		assertThat(row.get("platform")).isEqualTo("TWA");
		assertThat(row.get("app_version")).isEqualTo("0.1.0");
	}

	@Test
	void 서버_이벤트는_같은_요청의_플랫폼과_앱_버전_헤더를_남긴다() throws Exception {
		Long userId = createUser();

		mockMvc.perform(put("/api/v1/user/onboarding")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.header(EventController.HEADER_PLATFORM, "PWA")
						.header(EventController.HEADER_APP_VERSION, "0.2.0")
						.content("""
								{ "householdSize": 2, "allergenCodes": [] }
								"""))
				.andExpect(status().isNoContent());

		awaitEventWrites();
		var row = jdbcTemplate.queryForMap(
				"SELECT source, platform, app_version FROM events WHERE event_name = 'onboarding_completed' AND user_id = ?",
				userId);
		assertThat(row.get("source")).isEqualTo("SERVER");
		assertThat(row.get("platform")).isEqualTo("PWA");
		assertThat(row.get("app_version")).isEqualTo("0.2.0");
	}

	@Test
	void 요청_밖에서_남긴_서버_이벤트는_플랫폼과_앱_버전을_비운다() {
		Long userId = createUser();

		// 스케줄·비동기 작업처럼 HTTP 요청이 없는 곳에서 남긴다
		eventTracker.track(EventName.LOGIN_SUCCEEDED, Screen.LOGIN,
				Map.of("provider", "kakao", "is_new_user", false), EventTrackCommand.ofUser(userId));

		awaitEventWrites();
		var row = jdbcTemplate.queryForMap(
				"SELECT platform, app_version, client_event_id FROM events WHERE event_name = 'login_succeeded' AND user_id = ?",
				userId);
		assertThat(row.get("platform")).isNull();
		assertThat(row.get("app_version")).isNull();
		assertThat(row.get("client_event_id")).isNull();
	}

	private ResultActions postEvents(Long userId, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/user/events")
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, userId)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isAccepted());
	}

	private static String ingestBody(String... events) {
		return String.join(",", events).transform(joined -> "{\"events\":[" + joined + "]}");
	}

	private static String viewed(String clientEventId) {
		String id = clientEventId == null ? "" : ", \"clientEventId\": \"%s\"".formatted(clientEventId);
		return """
				{ "name": "screen_viewed", "screen": "fridge_list",
				  "properties": { "screen_name": "fridge_list", "previous_screen": "home" }%s }
				""".formatted(id);
	}
}
