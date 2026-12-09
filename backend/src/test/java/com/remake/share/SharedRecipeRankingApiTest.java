package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.share.application.port.in.GetSharedRecipeRankingUseCase;
import com.remake.share.domain.SharedRecipe;
import com.remake.support.IntegrationTestSupport;
import com.remake.support.MutableClock;

import jakarta.persistence.EntityManagerFactory;

class SharedRecipeRankingApiTest extends IntegrationTestSupport {
	private static final String ROOT = "/api/v1/user/shared-recipes";
	private Long author;
	private Long reader;
	private LocalDateTime now;
	private LocalDateTime monday;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@BeforeEach
	void setUp() {
		author = createUser();
		reader = createUser();
		now = LocalDateTime.now(clock);
		monday = SharedRecipe.weekStart(clock);
	}

	@ParameterizedTest
	@CsvSource({"popular,false,true", "latest,false,true", "popular,true,true", "latest,true,true",
			"popular,false,false", "popular,true,false", "top,false,true"})
	void 목록_크기와_관계없이_재료를_일괄조회하고_단계는_읽지않는다(String sort, boolean cursor, boolean ranked)
			throws Exception {
		for (int i = 0; i < 25; i++) {
			Long id = post("요약 " + i, monday.plusSeconds(i), "대파", "계란", "물", "소금");
			if (ranked) {
				save(id, reader, now);
			}
			jdbcTemplate.update("""
					INSERT INTO recipe_steps (recipe_id, step_no, content, created_at)
					SELECT recipe_id, 1, '단계 조회 검증', ? FROM shared_recipes WHERE id=?
					""", now, id);
		}
		var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		boolean enabled = statistics.isStatisticsEnabled();
		statistics.setStatisticsEnabled(true);
		try {
			for (int size : "top".equals(sort) ? List.of(3) : List.of(1, 3, 20)) {
				var builder = get(ROOT + ("top".equals(sort) ? "/weekly-top" : "/ranking"));
				if (!"top".equals(sort)) {
					builder.param("sort", sort).param("size", String.valueOf(size));
					if (cursor) {
						builder.param("cursor", "");
					}
				}
				statistics.clear();
				String field = "top".equals(sort) ? "items" : "content";
				request(builder)
						.andExpect(jsonPath("$." + field + ".length()").value(size))
						.andExpect(jsonPath("$." + field + "[0].ingredientSummary").value("대파 · 계란 · 물"))
						.andExpect(jsonPath("$." + field + "[0].extraIngredientCount").value(1));
				System.out.printf("RANKING_QUERIES sort=%s cursor=%s ranked=%s size=%d hibernate=%d%n",
						sort, cursor, ranked, size, statistics.getPrepareStatementCount());
				// 랭킹 자체의 JDBC 쿼리는 제외: 레시피·재료 각 1회, 조리 단계 조회 없음.
				assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
				assertThat(statistics.getEntityStatistics(
						"com.remake.recipe.adapter.out.persistence.RecipeStepJpaEntity").getLoadCount()).isZero();
			}
		} finally {
			statistics.clear();
			statistics.setStatisticsEnabled(enabled);
		}
	}

	@Test
	void 월요일부터_현재까지_유지중인_저장만_세고_누적수와_본인저장은_제외한다() throws Exception {
		Long old = post("지난주 인기", monday.minusWeeks(2));
		Long current = post("이번주 인기", monday.minusWeeks(1));
		for (int i = 0; i < 4; i++) {
			save(old, createUser(), monday.minusSeconds(1));
		}
		save(old, author, now);
		save(old, createUser(), now.plusSeconds(1));
		save(old, createUser(), monday.plusWeeks(1));
		save(current, reader, monday);
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.content[0].id").value(current))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[1].rank").value(nullValue()));
		request(get(ROOT + "/weekly-top"))
				.andExpect(jsonPath("$.items[0].id").value(current));
	}

	@Test
	void 실제_저장취소와_재저장이_순위에_반영된다() throws Exception {
		Long first = post("먼저 공유", monday);
		Long second = post("나중 공유", monday.plusHours(1));
		save(first, reader, now);
		save(second, reader, now);
		request(get(ROOT + "/ranking")).andExpect(jsonPath("$.content[0].id").value(first));
		request(delete(ROOT + "/" + first + "/save")).andExpect(jsonPath("$.saved").value(false));
		request(get(ROOT + "/ranking")).andExpect(jsonPath("$.content[0].id").value(second))
				.andExpect(jsonPath("$.totalElements").value(2));
		request(get(ROOT + "/weekly-top")).andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(second));
		request(put(ROOT + "/" + first + "/save")).andExpect(jsonPath("$.saved").value(true));
		request(get(ROOT + "/ranking")).andExpect(jsonPath("$.content[0].id").value(first))
				.andExpect(jsonPath("$.totalElements").value(2));
	}

	@Test
	void 정각_대비_상승과_하락을_반환하고_동일순위와_기록없음은_null이다() throws Exception {
		Long up = post("상승", monday);
		Long down = post("하락", monday.plusHours(1));
		Long same = post("동일", monday.plusHours(2));
		Long fresh = post("신규", monday.plusHours(3));
		save(up, reader, now);
		save(up, createUser(), now);
		save(down, reader, now);
		save(same, reader, now);
		save(fresh, reader, now);
		baseline(up, 4, now);
		baseline(down, 1, now);
		baseline(same, 3, now);
		previous(fresh, 1, monday.minusWeeks(2));
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.content[0].rank").value(1))
				.andExpect(jsonPath("$.content[0].rankChange").value(3))
				.andExpect(jsonPath("$.content[1].rankChange").value(-1))
				.andExpect(jsonPath("$.content[2].rankChange").value(nullValue()))
				.andExpect(jsonPath("$.content[3].rankChange").value(nullValue()));
		request(get(ROOT + "/weekly-top"))
				.andExpect(jsonPath("$.items.length()").value(3))
				.andExpect(jsonPath("$.items[0].rankChange").doesNotExist())
				.andExpect(jsonPath("$.items[0].sharedAt").doesNotExist())
				.andExpect(jsonPath("$.items[0].saveCount").doesNotExist())
				.andExpect(jsonPath("$.items[0].userId").doesNotExist());
	}

	@Test
	void 최신순은_저장수와_무관한_공유시각순이고_순위와변동이_null이다() throws Exception {
		Long old = post("오래된 글", monday.minusWeeks(1));
		Long newest = post("최신 글", now);
		Long sameTime = post("같은 시각", now);
		save(old, reader, now);
		previous(newest, 1, monday.minusWeeks(1));
		request(get(ROOT + "/ranking").param("sort", "latest"))
				.andExpect(jsonPath("$.content[0].id").value(sameTime))
				.andExpect(jsonPath("$.content[1].id").value(newest))
				.andExpect(jsonPath("$.content[2].id").value(old))
				.andExpect(jsonPath("$.content[0].rank").value(nullValue()))
				.andExpect(jsonPath("$.content[1].rankChange").value(nullValue()))
				.andExpect(jsonPath("$.content[0].sharedAt").value("2026-03-04T10:00:00+09:00"));
	}

	@Test
	void 검색과_페이지를_적용해도_전체순위를_유지하고_제목만_검색한다() throws Exception {
		Long other = post("다른 제목", monday);
		Long first = post("Chicken 하나", monday.plusHours(1));
		Long second = post("CHICKEN 둘", monday.plusHours(2));
		save(other, reader, now);
		save(first, reader, now);
		save(second, reader, now);
		request(get(ROOT + "/ranking").param("q", " chicken ").param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(first))
				.andExpect(jsonPath("$.content[0].rank").value(2))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(1))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.hasNext").value(true));
		request(get(ROOT + "/ranking").param("q", "chicken").param("size", "1").param("page", "1"))
				.andExpect(jsonPath("$.content[0].id").value(second))
				.andExpect(jsonPath("$.content[0].rank").value(3))
				.andExpect(jsonPath("$.hasNext").value(false));
		request(get(ROOT + "/ranking").param("q", "chicken").param("page", "2"))
				.andExpect(jsonPath("$.content").isEmpty())
				.andExpect(jsonPath("$.totalElements").value(2));
		request(get(ROOT + "/ranking").param("sort", "latest").param("q", "chicken"))
				.andExpect(jsonPath("$.totalElements").value(2))
				.andExpect(jsonPath("$.content[0].id").value(second));
	}

	@Test
	void 띄어쓰기와_탭_줄바꿈_전각공백_NBSP를_무시하고_offset_검색과_건수를_일치시킨다() throws Exception {
		Long other = post("다른 요리", monday);
		Long spaced = post("두부 찌개", monday.plusMinutes(1));
		Long compact = post("두부찌개", monday.plusMinutes(2));
		Long unranked = post("두부\t\u3000\u00a0찌개", monday.plusMinutes(3));
		for (Long id : List.of(other, spaced, compact)) { save(id, reader, now); }
		Long hidden = post("두부 찌개 숨김", monday);
		jdbcTemplate.update("UPDATE shared_recipes SET status='HIDDEN', hidden_at=? WHERE id=?", now, hidden);
		Long deleted = post("두부찌개 삭제", monday);
		jdbcTemplate.update("UPDATE shared_recipes SET status='DELETED', title=NULL, image_key=NULL WHERE id=?", deleted);

		for (String sort : List.of("popular", "latest")) {
			var expected = "popular".equals(sort) ? List.of(spaced, compact, unranked) : List.of(unranked, compact, spaced);
			for (String query : List.of("두부찌개", "두부 찌개", "  두부  찌개  ", "두부\t찌개", "두부\n찌개", "두부\u3000찌개", "두부\u00a0찌개", "\u00a0두부찌개\u00a0")) {
				for (int page = 0; page < expected.size(); page++) {
					var result = request(get(ROOT + "/ranking").param("sort", sort).param("q", query)
							.param("size", "1").param("page", Integer.toString(page)))
							.andExpect(jsonPath("$.content.length()").value(1))
							.andExpect(jsonPath("$.content[0].id").value(expected.get(page)))
							.andExpect(jsonPath("$.totalElements").value(3))
							.andExpect(jsonPath("$.hasNext").value(page < 2));
					if ("popular".equals(sort) && page < 2) {
						result.andExpect(jsonPath("$.content[0].rank").value(page + 2));
					} else {
						result.andExpect(jsonPath("$.content[0].rank").value(nullValue()));
					}
				}
			}
			request(get(ROOT + "/ranking").param("sort", sort).param("q", "두부찌개").param("page", "3").param("size", "1"))
					.andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.totalElements").value(3));
		}
		request(get(ROOT + "/ranking").param("q", "두부찌개"))
				.andExpect(jsonPath("$.content[0].title").value("두부 찌개"));
	}

	@Test
	void 공백을_무시한_cursor검색은_순위권과_0건목록을_중복누락없이_이어받는다() throws Exception {
		Long first = post("두부 찌개", monday);
		Long second = post("두부찌개", monday.plusMinutes(1));
		save(first, reader, now);
		save(second, reader, now);
		Long older = post("두부\t\u00a0찌개", monday.plusMinutes(2));
		Long newer = post("두부\u3000찌개", monday.plusMinutes(3));
		post("검색 밖", monday.plusMinutes(4));
		for (String sort : List.of("popular", "latest")) {
			for (String query : List.of("두부찌개", "두부 찌개", "두부\u00a0찌개")) {
				var expected = "popular".equals(sort) ? List.of(first, second, newer, older) : List.of(newer, older, second, first);
				String cursor = "";
				for (int page = 0; page < expected.size(); page++) {
					var result = request(get(ROOT + "/ranking").param("sort", sort).param("q", query)
							.param("cursor", cursor).param("size", "1"))
							.andExpect(jsonPath("$.content.length()").value(1))
							.andExpect(jsonPath("$.content[0].id").value(expected.get(page)))
							.andExpect(jsonPath("$.totalElements").value(4))
							.andExpect(jsonPath("$.hasNext").value(page < 3));
					var body = JSON.readTree(result.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
					if (page < 3) {
						cursor = body.path("nextCursor").asString();
						if ("popular".equals(sort)) { assertThat(cursor).startsWith(page == 0 ? "p." : "z."); }
					} else {
						assertThat(body.path("nextCursor").isNull()).isTrue();
					}
				}
				// 결과가 같아도 검색어가 달라지면 기존 cursor를 재사용하지 않는다.
				String next = nextCursor(get(ROOT + "/ranking").param("sort", sort).param("q", query).param("cursor", "").param("size", "1"));
				for (String changed : List.of("다른 검색", query.equals("두부찌개") ? "두부 찌개" : "두부찌개")) {
					mockMvc.perform(get(ROOT + "/ranking").param("sort", sort).param("q", changed).param("cursor", next)
							.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
							.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
				}
			}
		}
	}

	@Test
	void 공백만_검색하면_빈검색과_같고_부분검색과_대소문자검색은_유지한다() throws Exception {
		Long first = post("Chicken Soup", monday);
		post("다른 요리", monday.plusMinutes(1));
		for (String sort : List.of("popular", "latest")) {
			for (String cursor : List.of("offset", "")) {
				for (String query : List.of("", "\u00a0", " \t\n\r\f\u000b\u3000\u00a0 ")) {
					var builder = get(ROOT + "/ranking").param("sort", sort).param("q", query);
					if (cursor.isEmpty()) { builder.param("cursor", ""); }
					request(builder).andExpect(jsonPath("$.content.length()").value(2))
							.andExpect(jsonPath("$.totalElements").value(2));
				}
				for (String query : List.of("CHICKENsoup", "ken so", "c h i c k e n")) {
					var builder = get(ROOT + "/ranking").param("sort", sort).param("q", query);
					if (cursor.isEmpty()) { builder.param("cursor", ""); }
					request(builder).andExpect(jsonPath("$.content[0].id").value(first))
							.andExpect(jsonPath("$.totalElements").value(1));
				}
			}
		}
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Long.class)).isZero();
	}

	@Test
	void 인기순은_TOP100을_먼저_정하고_최신순은_100위밖의_글도_검색한다() throws Exception {
		for (int i = 0; i < 100; i++) {
			save(post("공유 " + i, monday.plusSeconds(i)), reader, now);
		}
		Long last = post("100위 밖", monday.plusHours(1));
		save(last, reader, now);
		request(get(ROOT + "/ranking").param("size", "100"))
				.andExpect(jsonPath("$.totalElements").value(100))
				.andExpect(jsonPath("$.content.length()").value(100))
				.andExpect(jsonPath("$.content[99].rank").value(100))
				.andExpect(jsonPath("$.hasNext").value(false));
		request(get(ROOT + "/ranking").param("q", "100위 밖"))
				.andExpect(jsonPath("$.totalElements").value(0));
		request(get(ROOT + "/ranking").param("sort", "latest").param("q", "100위 밖"))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(last));
	}

	@Test
	void 검색어의_와일드카드와_SQL문자는_문자그대로_검색하고_이벤트를_발행하지않는다() throws Exception {
		Long special = post("100%_양파's", monday);
		Long other = post("다른 글", now);
		save(special, reader, now);
		save(other, reader, now);
		request(get(ROOT + "/ranking").param("q", "%_"))
				.andExpect(jsonPath("$.totalElements").value(1))
				.andExpect(jsonPath("$.content[0].id").value(special));
		request(get(ROOT + "/ranking").param("q", "' OR 1=1 --"))
				.andExpect(jsonPath("$.content").isEmpty());
		request(get(ROOT + "/ranking").param("q", " "))
				.andExpect(jsonPath("$.totalElements").value(2));
		request(get(ROOT + "/ranking").param("q", "가".repeat(10000)))
				.andExpect(jsonPath("$.content").isEmpty());
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM events", Long.class)).isZero();
	}

	@Test
	void 같은원본의_다른주_공유글과_내저장은_해당게시글의_저장수에_합산하지않는다() throws Exception {
		Long first = post("지난주 공유글", monday.minusWeeks(1));
		Long recipeId = jdbcTemplate.queryForObject("SELECT recipe_id FROM shared_recipes WHERE id=?", Long.class, first);
		Long second = jdbcTemplate.queryForObject("""
				INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
				VALUES (?, '이번주 공유글', 'ranking-test.jpg', 'VISIBLE', ?, ?) RETURNING id
				""", Long.class, recipeId, monday, monday);
		save(second, reader, now);
		jdbcTemplate.update("INSERT INTO saved_recipes (user_id, recipe_id, saved_at) VALUES (?, ?, ?)",
				createUser(), recipeId, now);
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.content[0].id").value(second))
				.andExpect(jsonPath("$.totalElements").value(2));
	}

	@Test
	void 숨김글은_어떤_목록에도_노출하지않고_검색_0건과_빈목록은_정상응답이다() throws Exception {
		Long hidden = post("숨김", monday);
		save(hidden, reader, now);
		jdbcTemplate.update("UPDATE shared_recipes SET status='HIDDEN' WHERE id=?", hidden);
		request(get(ROOT + "/weekly-top")).andExpect(jsonPath("$.items").isEmpty());
		for (String sort : List.of("popular", "latest")) {
			request(get(ROOT + "/ranking").param("sort", sort))
					.andExpect(jsonPath("$.content").isEmpty())
					.andExpect(jsonPath("$.totalElements").value(0))
					.andExpect(jsonPath("$.hasNext").value(false));
		}
		post("공개", monday);
		request(get(ROOT + "/ranking").param("q", "없는 제목"))
				.andExpect(jsonPath("$.content").isEmpty());
	}

	@Test
	void TOP3가_3개미만이어도_있는만큼_반환하며_물과_꼬집과_약간도_요약에_포함한다() throws Exception {
		Long post = post("간단 요리", monday, "물", "후추", "소금");
		save(post, reader, now);
		request(get(ROOT + "/weekly-top"))
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(post))
				.andExpect(jsonPath("$.items[0].ingredientSummary").value("물 · 후추 · 소금"))
				.andExpect(jsonPath("$.items[0].extraIngredientCount").value(0))
				.andExpect(jsonPath("$.items[0].imageUrl").value("/api/v1/user/shared-recipe-photos/" + post));
	}

	@Test
	void 모든목록이_원본순서의_앞3개와_나머지개수를_같이반환하며_재료0개도_허용한다() throws Exception {
		save(post("다섯 재료", monday, "닭가슴살", "청상추", "계란", "물", "소금"), reader, now);
		save(post("재료 없음", monday.plusHours(1)), reader, now);
		request(get(ROOT + "/weekly-top"))
				.andExpect(jsonPath("$.items[0].ingredientSummary").value("닭가슴살 · 청상추 · 계란"))
				.andExpect(jsonPath("$.items[0].extraIngredientCount").value(2))
				.andExpect(jsonPath("$.items[1].ingredientSummary").value(""))
				.andExpect(jsonPath("$.items[1].extraIngredientCount").value(0));
		for (String sort : List.of("popular", "latest")) {
			request(get(ROOT + "/ranking").param("sort", sort).param("q", "다섯 재료"))
					.andExpect(jsonPath("$.content[0].ingredientSummary").value("닭가슴살 · 청상추 · 계란"))
					.andExpect(jsonPath("$.content[0].extraIngredientCount").value(2));
		}
	}

	@Test
	void 이번주_유효저장이_없어도_인기목록에_순위없이_보이고_TOP3에는_없다() throws Exception {
		post("저장 없음", monday.minusWeeks(3));
		Long old = post("지난주 저장만", monday.minusWeeks(2));
		Long own = post("본인 저장만", monday.minusWeeks(1));
		save(old, reader, monday.minusSeconds(1));
		save(own, author, now);
		request(get(ROOT + "/weekly-top")).andExpect(jsonPath("$.items").isEmpty());
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.content.length()").value(3))
				.andExpect(jsonPath("$.content[0].rank").value(nullValue()))
				.andExpect(jsonPath("$.content[0].rankChange").value(nullValue()))
				.andExpect(jsonPath("$.content[0].id").value(own))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.hasNext").value(false));
		request(get(ROOT + "/ranking").param("sort", "latest"))
				.andExpect(jsonPath("$.totalElements").value(3));
	}

	@Test
	void 유효저장이_있는_2개만_연속순위로_반환하고_0건글로_TOP3를_채우지않는다() throws Exception {
		post("오래된 저장 0건", monday.minusWeeks(3));
		Long one = post("유효 저장 하나", monday.minusWeeks(2));
		post("중간 저장 0건", monday.minusWeeks(1));
		Long two = post("유효 저장 둘", monday);
		save(one, reader, now);
		save(two, reader, now);
		save(two, createUser(), now);
		request(get(ROOT + "/weekly-top"))
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].id").value(two))
				.andExpect(jsonPath("$.items[0].rank").value(1))
				.andExpect(jsonPath("$.items[1].id").value(one))
				.andExpect(jsonPath("$.items[1].rank").value(2));
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.totalElements").value(4))
				.andExpect(jsonPath("$.content[0].rank").value(1))
				.andExpect(jsonPath("$.content[1].rank").value(2))
				.andExpect(jsonPath("$.content[2].rank").value(nullValue()));
	}

	@Test
	void KST_월요일0시에_집계주가_바뀌고_지난주확정순위와_비교하지않는다() throws Exception {
		clock.setNow(ZonedDateTime.of(2026, 3, 1, 23, 59, 59, 0, MutableClock.ZONE));
		Long old = post("이전 주", LocalDateTime.now(clock).minusDays(1));
		Long fresh = post("새 주", LocalDateTime.now(clock));
		save(old, reader, LocalDateTime.now(clock));
		previous(fresh, 2, LocalDateTime.of(2026, 2, 23, 0, 0));
		request(get(ROOT + "/ranking")).andExpect(jsonPath("$.content[0].id").value(old))
				.andExpect(jsonPath("$.weekLabel").value("2월 넷째 주"));
		clock.setNow(ZonedDateTime.of(2026, 3, 2, 0, 0, 0, 0, MutableClock.ZONE));
		save(fresh, reader, LocalDateTime.now(clock));
		request(get(ROOT + "/ranking"))
				.andExpect(jsonPath("$.weekLabel").value("3월 첫째 주"))
				.andExpect(jsonPath("$.content[0].id").value(fresh))
				.andExpect(jsonPath("$.content[0].rankChange").value(nullValue()));
	}

	@Test
	void 잘못된_정렬과_페이지는_INVALID_INPUT이고_로그인이_필요하다() throws Exception {
		for (String[] invalid : List.of(new String[]{"sort", "POPULAR"}, new String[]{"sort", "other"},
				new String[]{"page", "-1"}, new String[]{"page", "abc"}, new String[]{"size", "0"},
				new String[]{"size", "101"}, new String[]{"size", "2147483648"})) {
			mockMvc.perform(get(ROOT + "/ranking").param(invalid[0], invalid[1])
					.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		request(get(ROOT + "/ranking").param("page", "2147483647").param("size", "100"))
				.andExpect(jsonPath("$.content").isEmpty());
		mockMvc.perform(get(ROOT + "/ranking")).andExpect(status().isUnauthorized());
		mockMvc.perform(get(ROOT + "/weekly-top")).andExpect(status().isUnauthorized());
	}

	private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();

	@Test
	void 인기_cursor는_저장취소와_순위역전_TOP100진입에도_첫목록을_유지한다() throws Exception {
		Long first = post("첫 글", monday);
		Long second = post("둘째 글", monday.plusMinutes(1));
		Long third = post("셋째 글", monday.plusMinutes(2));
		save(first, reader, now);
		save(second, reader, now);
		save(third, reader, now);
		baseline(second, 3, now);
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "1"));
		jdbcTemplate.update("DELETE FROM saved_recipes WHERE shared_recipe_id = ?", second);
		save(third, createUser(), now);
		save(post("새로 진입", monday.minusDays(1)), reader, now);
		var page = request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(second))
				.andExpect(jsonPath("$.content[0].rank").value(2))
				.andExpect(jsonPath("$.content[0].rankChange").value(1));
		String next = JSON.readTree(page.andReturn().getResponse().getContentAsString()).path("nextCursor").asString();
		request(get(ROOT + "/ranking").param("cursor", next).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(third))
				.andExpect(jsonPath("$.content[0].rank").value(3))
				.andExpect(jsonPath("$.hasNext").value(false))
				.andExpect(jsonPath("$.nextCursor").value(nullValue()));
		// 같은 cursor 재시도도 같은 페이지를 반환한다.
		request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(second));
	}

	@Test
	void TOP100_밖의_글이_1위로_올라도_기존_100개를_빠짐없이_이어받는다() throws Exception {
		var original = new java.util.ArrayList<Long>();
		for (int i = 0; i < 101; i++) {
			Long id = post("경계 " + i, monday.plusSeconds(i));
			save(id, reader, now);
			original.add(id);
		}
		Long zero = post("무순위 추가 글", monday);
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "10"));
		save(original.get(100), createUser(), now);
		var received = new java.util.ArrayList<Long>(original.subList(0, 10));
		while (cursor != null) {
			String body = request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "10"))
					.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
			var page = JSON.readTree(body);
			page.path("content").forEach(item -> received.add(item.path("id").asLong()));
			cursor = page.path("hasNext").asBoolean() ? page.path("nextCursor").asString() : null;
			assertThat(received.size()).isLessThanOrEqualTo(101);
		}
		var expected = new java.util.ArrayList<>(original.subList(0, 100));
		expected.add(zero);
		assertThat(received).containsExactlyElementsOf(expected);
	}

	@Test
	void 인기_cursor는_숨김삭제를_건너뛰고_현재제목을_반환하며_다음글을_채운다() throws Exception {
		Long first = post("검색 첫 글", monday);
		Long hidden = post("검색 숨김", monday.plusMinutes(1));
		Long deleted = post("검색 삭제", monday.plusMinutes(2));
		Long last = post("검색 마지막", monday.plusMinutes(3));
		for (Long id : List.of(first, hidden, deleted, last)) {
			save(id, reader, now);
		}
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("q", "검색").param("size", "1"));
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'HIDDEN', hidden_at = ? WHERE id = ?", now, hidden);
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'DELETED', title = NULL, image_key = NULL WHERE id = ?", deleted);
		jdbcTemplate.update("UPDATE shared_recipes SET title = '수정한 제목' WHERE id = ?", last);
		request(get(ROOT + "/ranking").param("cursor", cursor).param("q", "검색").param("size", "1"))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(last))
				.andExpect(jsonPath("$.content[0].title").value("수정한 제목"))
				.andExpect(jsonPath("$.content[0].rank").value(4))
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@Test
	void 배포중_구버전이_만든_지난주비교_세션을_거부한다() throws Exception {
		save(post("하나", monday), reader, now);
		save(post("둘", monday.plusMinutes(1)), reader, now);
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "1"));
		jdbcTemplate.update("UPDATE shared_ranking_snapshots SET comparison_version = 0");
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", cursor).param("size", "1")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 인기_cursor는_타사용자_검색조건변경_만료_오류를_거부하고_정리한다() throws Exception {
		for (int i = 0; i < 2; i++) {
			save(post("검색 " + i, monday.plusMinutes(i)), reader, now);
		}
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "1"));
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", cursor).param("size", "1")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isBadRequest());
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", cursor).param("q", "검색")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader)).andExpect(status().isBadRequest());
		clock.advance(java.time.Duration.ofHours(24));
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", cursor)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		rankingUseCase.deleteExpiredSnapshots();
		rankingUseCase.deleteExpiredSnapshots();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_ranking_snapshots", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_ranking_snapshot_items", Long.class)).isZero();
	}

	@Autowired
	private GetSharedRecipeRankingUseCase rankingUseCase;

	@Test
	void 최신_cursor는_동일시각_ID순서와_새글삽입_직전글삭제에도_누락없이_이어받는다() throws Exception {
		Long old = post("오래된 글", monday);
		Long middle = post("중간 글", now);
		Long newest = post("먼저 읽을 글", now);
		String cursor = nextCursor(get(ROOT + "/ranking").param("sort", "latest").param("cursor", "").param("size", "1"));
		post("새 글", now.plusSeconds(1));
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'DELETED', title = NULL, image_key = NULL WHERE id = ?", newest);
		var page = request(get(ROOT + "/ranking").param("sort", "latest").param("cursor", cursor).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(middle))
				.andExpect(jsonPath("$.content[0].rank").value(nullValue()));
		String next = JSON.readTree(page.andReturn().getResponse().getContentAsString()).path("nextCursor").asString();
		request(get(ROOT + "/ranking").param("sort", "latest").param("cursor", next).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(old))
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@Test
	void 잘못된_cursor와_offset혼용은_INVALID_INPUT이다() throws Exception {
		for (String value : List.of("broken", "p.invalid.1", "p.00000000-0000-0000-0000-000000000000.0",
				"p.00000000-0000-0000-0000-000000000000.101", "z.invalid._", "z.00000000-0000-0000-0000-000000000000.bad", "x".repeat(513))) {
			for (String sort : List.of("popular", "latest")) {
				mockMvc.perform(get(ROOT + "/ranking").param("sort", sort).param("cursor", value)
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
						.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
			}
		}
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", "").param("page", "1")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader)).andExpect(status().isBadRequest());
		request(get(ROOT + "/ranking").param("cursor", ""))
				.andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.hasNext").value(false));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_ranking_snapshots", Long.class)).isZero();
	}

	@Test
	void 저장0건_추가목록은_100개를_넘어도_최신순으로_빠짐없이_이어받는다() throws Exception {
		var ids = new java.util.ArrayList<Long>();
		for (int i = 0; i < 105; i++) { ids.add(post("저장 없음 " + i, monday)); }
		var received = new java.util.ArrayList<Long>();
		String cursor = "";
		do {
			var result = request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "20"))
					.andExpect(jsonPath("$.totalElements").value(105));
			var body = JSON.readTree(result.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
			body.path("content").forEach(row -> { received.add(row.path("id").asLong()); assertThat(row.path("rank").isNull()).isTrue(); });
			cursor = body.path("hasNext").asBoolean() ? body.path("nextCursor").asString() : null;
			assertThat(received.size()).isLessThanOrEqualTo(105);
		} while (cursor != null);
		java.util.Collections.reverse(ids);
		assertThat(received).containsExactlyElementsOf(ids);
		request(get(ROOT + "/ranking").param("size", "100").param("page", "1"))
				.andExpect(jsonPath("$.content.length()").value(5))
				.andExpect(jsonPath("$.content[0].id").value(ids.get(100)));
	}

	@Test
	void 순위에서_0건목록으로_넘어가도_저장취소한_순위글은_중복하지않고_검색과_권한을_확인한다() throws Exception {
		Long ranked = post("검색 순위", monday);
		save(ranked, reader, now);
		Long older = post("검색 0건 이전", monday.plusMinutes(1));
		Long newer = post("검색 0건 최신", monday.plusMinutes(2));
		post("비대상", monday.plusMinutes(3));
		String cursor = nextCursor(get(ROOT + "/ranking").param("q", "검색 ").param("cursor", "").param("size", "1"));
		assertThat(cursor).startsWith("z.");
		jdbcTemplate.update("DELETE FROM saved_recipes WHERE shared_recipe_id=?", ranked);
		mockMvc.perform(get(ROOT + "/ranking").param("q", "검색 ").param("cursor", cursor)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isBadRequest());
		mockMvc.perform(get(ROOT + "/ranking").param("q", "다름").param("cursor", cursor)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader)).andExpect(status().isBadRequest());
		var page = request(get(ROOT + "/ranking").param("q", "검색 ").param("cursor", cursor).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(newer))
				.andExpect(jsonPath("$.content[0].rank").value(nullValue()))
				.andExpect(jsonPath("$.totalElements").value(3));
		String next = JSON.readTree(page.andReturn().getResponse().getContentAsString()).path("nextCursor").asString();
		jdbcTemplate.update("UPDATE shared_recipes SET status='DELETED', title=NULL, image_key=NULL WHERE id=?", newer);
		post("검색 새 글", now.plusSeconds(1));
		request(get(ROOT + "/ranking").param("q", "검색 ").param("cursor", next).param("size", "1"))
				.andExpect(jsonPath("$.content[0].id").value(older))
				.andExpect(jsonPath("$.hasNext").value(false));
		clock.advance(java.time.Duration.ofHours(24));
		mockMvc.perform(get(ROOT + "/ranking").param("q", "검색 ").param("cursor", next)
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader)).andExpect(status().isBadRequest());
	}

	@Test
	void 저장0건은_숨김삭제를_제외하고_검색해도_순위를_부여하지않는다() throws Exception {
		Long visible = post("0건 공개", monday);
		Long hidden = post("0건 숨김", monday);
		Long deleted = post("0건 삭제", monday);
		jdbcTemplate.update("UPDATE shared_recipes SET status='HIDDEN', hidden_at=? WHERE id=?", now, hidden);
		jdbcTemplate.update("UPDATE shared_recipes SET status='DELETED', title=NULL, image_key=NULL WHERE id=?", deleted);
		for (String cursor : List.of("", "offset")) {
			var req = get(ROOT + "/ranking").param("q", "0건");
			if (cursor.isEmpty()) { req.param("cursor", ""); }
			request(req).andExpect(jsonPath("$.content.length()").value(1))
					.andExpect(jsonPath("$.content[0].id").value(visible))
					.andExpect(jsonPath("$.content[0].rank").value(nullValue()));
		}
	}

	@Test
	void 순위구간_마지막페이지의_남은칸을_0건글로_채우고_새저장은_추가목록에서_제외한다() throws Exception {
		Long ranked = post("순위 글", monday);
		save(ranked, reader, now);
		Long oldest = post("0건 오래된 글", monday.plusMinutes(1));
		Long middle = post("0건 중간 글", monday.plusMinutes(2));
		Long newest = post("0건 새 글", monday.plusMinutes(3));
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "2"));
		request(get(ROOT + "/ranking").param("size", "2"))
				.andExpect(jsonPath("$.content[0].id").value(ranked))
				.andExpect(jsonPath("$.content[1].id").value(newest))
				.andExpect(jsonPath("$.content[1].rank").value(nullValue()));
		save(middle, reader, now);
		request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "2"))
				.andExpect(jsonPath("$.content.length()").value(1))
				.andExpect(jsonPath("$.content[0].id").value(oldest))
				.andExpect(jsonPath("$.hasNext").value(false));
	}

	@ParameterizedTest
	@org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
	void 인기_cursor는_순위여부와_관계없이_주가바뀌면_거부한다(boolean ranked) throws Exception {
		clock.setNow(ZonedDateTime.of(2026, 3, 8, 23, 59, 0, 0, MutableClock.ZONE));
		Long older = post("이전 글", monday);
		Long newer = post("최신 글", monday.plusMinutes(1));
		if (ranked) {
			save(older, reader, LocalDateTime.now(clock));
			save(newer, reader, LocalDateTime.now(clock));
		}
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "1"));
		clock.advance(java.time.Duration.ofMinutes(2));
		mockMvc.perform(get(ROOT + "/ranking").param("cursor", cursor).param("size", "1")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Autowired
	private com.remake.share.application.port.in.CaptureHourlyRecipeRanksUseCase hourlyRanks;

	@Test
	void 정각기준만_고정하고_현재순위와_변동은_새조회마다_바뀐다() throws Exception {
		Long first = post("첫 글", monday);
		Long second = post("둘째 글", monday.plusMinutes(1));
		Long third = post("셋째 글", monday.plusMinutes(2));
		for (Long id : List.of(first, second, third)) {
			save(id, reader, now);
		}
		hourlyRanks.capture();
		String cursor = nextCursor(get(ROOT + "/ranking").param("cursor", "").param("size", "1"));
		clock.advance(java.time.Duration.ofMinutes(20));
		save(third, createUser(), LocalDateTime.now(clock));
		request(get(ROOT + "/ranking").param("cursor", ""))
				.andExpect(jsonPath("$.content[0].id").value(third))
				.andExpect(jsonPath("$.content[0].rankChange").value(2))
				.andExpect(jsonPath("$.weekStart").value("2026-03-02T00:00:00+09:00"))
				.andExpect(jsonPath("$.rankingAt").value("2026-03-04T10:20:00+09:00"))
				.andExpect(jsonPath("$.rankBaselineAt").value("2026-03-04T10:00:00+09:00"));
		clock.advance(java.time.Duration.ofMinutes(20));
		save(first, createUser(), LocalDateTime.now(clock));
		request(get(ROOT + "/ranking").param("q", "셋째"))
				.andExpect(jsonPath("$.content[0].rank").value(2))
				.andExpect(jsonPath("$.content[0].rankChange").value(1));
		// 같은 시간 중복 실행은 기준을 덮어쓰지 않는다.
		hourlyRanks.capture();
		request(get(ROOT + "/ranking").param("q", "셋째"))
				.andExpect(jsonPath("$.content[0].rankChange").value(1));
		// 기존 더 보기 세션은 원래 순위·변동·시각을 유지한다.
		request(get(ROOT + "/ranking").param("cursor", cursor).param("size", "2"))
				.andExpect(jsonPath("$.content[1].id").value(third))
				.andExpect(jsonPath("$.content[1].rank").value(3))
				.andExpect(jsonPath("$.content[1].rankChange").value(nullValue()))
				.andExpect(jsonPath("$.rankingAt").value("2026-03-04T10:00:00+09:00"));
		clock.advance(java.time.Duration.ofMinutes(20));
		// 새 정각 작업이 아직 커밋되지 않았으면 이전 시간으로 대체하지 않는다.
		request(get(ROOT + "/ranking").param("q", "셋째"))
				.andExpect(jsonPath("$.content[0].rankChange").value(nullValue()));
		hourlyRanks.capture();
		request(get(ROOT + "/ranking").param("q", "셋째"))
				.andExpect(jsonPath("$.content[0].rankChange").value(nullValue()))
				.andExpect(jsonPath("$.rankBaselineAt").value("2026-03-04T11:00:00+09:00"));
		request(get(ROOT + "/ranking").param("sort", "latest"))
				.andExpect(jsonPath("$.rankBaselineAt").value(nullValue()));
	}

	@Test
	void 빈정각도_완료기록을_남기며_나중에_진입한글은_기준이없다() throws Exception {
		hourlyRanks.capture();
		Long fresh = post("신규", monday);
		save(fresh, reader, now);
		hourlyRanks.capture();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_batches", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_items", Long.class)).isZero();
		request(get(ROOT + "/ranking")).andExpect(jsonPath("$.content[0].rankChange").value(nullValue()));
	}

	@Test
	void 정각기준_저장과_완료기록은_롤백후_재시도할수있다() {
		Long id = post("롤백", monday);
		save(id, reader, now);
		org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> {
			hourlyRanks.capture();
			throw new IllegalStateException("rollback");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_batches", Long.class)).isZero();
		hourlyRanks.capture();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_items", Long.class)).isEqualTo(1);
	}

	@Test
	void 정각기준은_전체_TOP100만_기록하고_이전기준은_정리한다() {
		for (int i = 0; i < 101; i++) {
			Long id = post("기준 " + i, monday.plusSeconds(i));
			save(id, reader, now);
		}
		Long zero = post("저장 없음", monday);
		Long own = post("본인만 저장", monday);
		save(own, author, now);
		hourlyRanks.capture();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_items", Long.class)).isEqualTo(100);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_items WHERE shared_recipe_id IN (?, ?)", Long.class, zero, own)).isZero();
		clock.advance(java.time.Duration.ofHours(25));
		hourlyRanks.capture();
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_batches", Long.class)).isEqualTo(1);
	}

	@Test
	void 동시_정각집계는_하나만_기록한다() throws Exception {
		Long id = post("동시", monday);
		save(id, reader, now);
		var start = new java.util.concurrent.CountDownLatch(1);
		try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
			var calls = new java.util.ArrayList<java.util.concurrent.Future<?>>();
			for (int i = 0; i < 2; i++) {
				calls.add(executor.submit(() -> {
					try {
						start.await();
						hourlyRanks.capture();
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
						throw new IllegalStateException(e);
					}
				}));
			}
			start.countDown();
			for (var call : calls) {
				call.get(10, java.util.concurrent.TimeUnit.SECONDS);
			}
		}
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_batches", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM shared_recipe_hourly_rank_items", Long.class)).isEqualTo(1);
	}

	private String nextCursor(MockHttpServletRequestBuilder builder) throws Exception {
		String body = request(builder).andExpect(jsonPath("$.hasNext").value(true))
				.andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		return JSON.readTree(body).path("nextCursor").asString();
	}

	private ResultActions request(MockHttpServletRequestBuilder request) throws Exception {
		return mockMvc.perform(request.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isOk());
	}

	private Long post(String title, LocalDateTime sharedAt, String... names) {
		Long recipeId = createRecipe(author);
		for (int i = 0; i < names.length; i++) {
			// INSERT 순서도 뒤집어 sort_order가 원본 순서를 결정하는지 검증한다.
			int order = names.length - 1 - i;
			jdbcTemplate.update("""
					INSERT INTO recipe_ingredients (recipe_id, name, amount, unit, sort_order, created_at)
					VALUES (?, ?, NULL, ?, ?, ?)
					""", recipeId, names[order], switch (names[order]) {
					case "물" -> "ML";
					case "후추" -> "PINCH";
					case "소금" -> "TO_TASTE";
					default -> "EA";
				}, order, now);
		}
		return jdbcTemplate.queryForObject("""
				INSERT INTO shared_recipes (recipe_id, title, image_key, status, created_at, updated_at)
				VALUES (?, ?, 'ranking-test.jpg', 'VISIBLE', ?, ?) RETURNING id
				""", Long.class, recipeId, title, sharedAt, sharedAt);
	}

	private void save(Long postId, Long userId, LocalDateTime savedAt) {
		jdbcTemplate.update("""
				INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, saved_at)
				SELECT ?, recipe_id, id, ? FROM shared_recipes WHERE id=?
				""", userId, savedAt, postId);
	}

	private void baseline(Long postId, int rank, LocalDateTime time) {
		var hour = time.truncatedTo(java.time.temporal.ChronoUnit.HOURS);
		jdbcTemplate.update("INSERT INTO shared_recipe_hourly_rank_batches VALUES (?, ?) ON CONFLICT DO NOTHING", hour, now);
		jdbcTemplate.update("INSERT INTO shared_recipe_hourly_rank_items VALUES (?, ?, ?)", hour, postId, rank);
	}

	private void previous(Long postId, int rank, LocalDateTime weekStart) {
		jdbcTemplate.update("""
				INSERT INTO shared_recipe_weekly_ranks (week_start, shared_recipe_id, rank_no, save_count, created_at)
				VALUES (?, ?, ?, 1, ?)
				""", weekStart.toLocalDate(), postId, rank, now);
	}
}
