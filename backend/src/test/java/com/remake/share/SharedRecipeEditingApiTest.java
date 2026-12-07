package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.global.config.UploadProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;
import com.remake.recipe.application.port.out.SaveRecipePort;
import com.remake.recipe.domain.Recipe;
import com.remake.recipe.domain.RecipeIngredient;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.RecipeUnit;
import com.remake.share.application.port.in.DeleteSharedRecipeUseCase;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.RetrySharedRecipePhotoDeletionUseCase;
import com.remake.share.application.port.in.SaveSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.application.port.in.UpdateSharedRecipeUseCase;
import com.remake.share.application.port.out.ManageSharedRecipePort;
import com.remake.support.IntegrationTestSupport;

class SharedRecipeEditingApiTest extends IntegrationTestSupport {
	private static final String ROOT = "/api/v1/user/shared-recipes";
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	private static final byte[] REPLACEMENT = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 2};
	@Autowired private UpdateSharedRecipeUseCase editing;
	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private DeleteSharedRecipeUseCase deletion;
	@Autowired private SaveSharedRecipeUseCase saves;
	@Autowired private SaveRecipePort recipes;
	@Autowired private ManageSharedRecipePort posts;
	@Autowired private RetrySharedRecipePhotoDeletionUseCase retry;
	@Autowired private UploadProperties uploads;
	@Autowired private JwtTokenPort jwtTokens;

	private Long post(Long owner) {
		return publish.publish(owner, createRecipe(owner), "공유 제목", photo(JPEG));
	}

	private SharedRecipePhotoUpload photo(byte[] bytes) {
		return new SharedRecipePhotoUpload("image/jpeg", bytes.length, () -> new ByteArrayInputStream(bytes));
	}

	private MockMultipartHttpServletRequestBuilder request(Long id, String title, byte[] bytes) {
		var request = multipart(HttpMethod.PATCH, ROOT + "/" + id)
				.file(new MockMultipartFile("payload", "", "application/json",
						("{\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8)));
		if (bytes != null) {
			request.file(new MockMultipartFile("image", "photo.jpg", "image/jpeg", bytes));
		}
		return request;
	}

	private String key(Long id) {
		return jdbcTemplate.queryForObject("SELECT image_key FROM shared_recipes WHERE id = ?", String.class, id);
	}

	private Path path(String key) { return Path.of(uploads.rootDirectory()).resolve(key); }
	private long count(String table) { return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class); }

	@Test
	void 제목수정은_사진공유일을_보존하고_실제변경만_수정시각에_반영한다() throws Exception {
		Long owner = createUser(); Long id = post(owner); String oldKey = key(id);
		var before = jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id);
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(jsonPath("$.editedAt").isEmpty()).andExpect(jsonPath("$.canEdit").value(true));
		clock.advance(Duration.ofMinutes(1));
		mockMvc.perform(request(id, "  변경 제목  ", null).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isOk()).andExpect(jsonPath("$.title").value("변경 제목"))
				.andExpect(jsonPath("$.sharedAt").value("2026-03-04T10:00:00+09:00"))
				.andExpect(jsonPath("$.editedAt").value("2026-03-04T10:01:00+09:00"));
		assertThat(key(id)).isEqualTo(oldKey); assertThat(path(oldKey)).hasBinaryContent(JPEG);
		var changed = jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id);
		assertThat(changed.get("created_at")).isEqualTo(before.get("created_at"));
		clock.advance(Duration.ofMinutes(1)); editing.update(owner, id, "변경 제목", null);
		assertThat(jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id)).isEqualTo(changed);
		mockMvc.perform(get(ROOT + "/mine").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(jsonPath("$.content[0].canEdit").value(true))
				.andExpect(jsonPath("$.content[0].editedAt").value("2026-03-04T10:01:00+09:00"));
	}

	@Test
	void 무변경저장은_처음에도_수정이력을_만들지않는다() throws Exception {
		Long owner = createUser(); Long id = post(owner);
		var before = jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id);
		clock.advance(Duration.ofMinutes(1));
		mockMvc.perform(request(id, " 공유 제목 ", null).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isOk()).andExpect(jsonPath("$.editedAt").isEmpty());
		assertThat(jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id)).isEqualTo(before);
	}

	@Test
	void 사진교체는_이전파일을_정리하고_상세목록순위의_URL을_갱신한다() throws Exception {
		Long owner = createUser(); Long reader = createUser(); Long id = post(owner); String oldKey = key(id);
		saves.save(reader, id); clock.advance(Duration.ofMinutes(1));
		var first = editing.update(owner, id, "공유 제목", photo(REPLACEMENT));
		assertThat(first.imageUrl()).contains("?v="); assertThat(key(id)).isNotEqualTo(oldKey);
		assertThat(path(oldKey)).doesNotExist(); assertThat(path(key(id))).hasBinaryContent(REPLACEMENT);
		mockMvc.perform(get(first.imageUrl()).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isOk());
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(jsonPath("$.imageUrl").value(first.imageUrl())).andExpect(jsonPath("$.canEdit").value(false));
		mockMvc.perform(get(ROOT + "/mine").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(jsonPath("$.content[0].imageUrl").value(first.imageUrl()));
		for (String sort : List.of("popular", "latest")) {
			mockMvc.perform(get(ROOT + "/ranking").param("sort", sort).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
					.andExpect(jsonPath("$.content[0].imageUrl").value(first.imageUrl()));
		}
		mockMvc.perform(get(ROOT + "/weekly-top").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(jsonPath("$.items[0].imageUrl").value(first.imageUrl()));
		var second = editing.update(owner, id, "사진과 제목 변경", photo(JPEG));
		assertThat(second.imageUrl()).isNotEqualTo(first.imageUrl());
		mockMvc.perform(get(first.imageUrl()).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isNotFound());
		mockMvc.perform(get(second.imageUrl()).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, reader))
				.andExpect(status().isOk());
		assertThat(count("shared_recipe_photo_deletions")).isZero();
	}

	@Test
	void 타인숨김삭제없는글_로그인과_잘못된입력을_검증한다() throws Exception {
		Long owner = createUser(); Long other = createUser(); Long id = post(owner);
		mockMvc.perform(request(id, "변경", null)).andExpect(status().isUnauthorized());
		for (Long target : List.of(id, Long.MAX_VALUE)) {
			mockMvc.perform(request(target, "변경", JPEG).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, other))
					.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SHARED_RECIPE_NOT_FOUND"));
		}
		for (String title : List.of(" ", "x".repeat(101), "bad\\u0000title")) {
			mockMvc.perform(request(id, title, null).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		}
		for (Long target : List.of(0L, -1L)) {
			mockMvc.perform(request(target, "제목", null).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
					.andExpect(status().isBadRequest());
		}
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'HIDDEN' WHERE id = ?", id);
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.details.status").value("HIDDEN"));
		mockMvc.perform(request(id, "변경", JPEG).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.details.canEdit").value(false));
		mockMvc.perform(request(id, "변경", JPEG).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, other))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.details").doesNotExist());
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'DELETED', title = NULL, image_key = NULL WHERE id = ?", id);
		mockMvc.perform(request(id, "변경", JPEG).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isNotFound());
	}

	@Test
	void 숨김수정은_정리전후_같은안내만_반환하고_내용사진수정이력을_변경하지않는다() throws Exception {
		Long owner = createUser(); Long id = post(owner); String oldKey = key(id);
		LocalDateTime hiddenAt = LocalDateTime.now(clock);
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'HIDDEN', hidden_at = ? WHERE id = ?", hiddenAt, id);
		for (boolean purged : List.of(false, true)) {
			if (purged) {
				clock.advance(Duration.ofDays(30));
				jdbcTemplate.update("UPDATE shared_recipes SET title = NULL, image_key = NULL, content_purged_at = ? WHERE id = ?",
						LocalDateTime.now(clock), id);
			}
			var before = jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id);
			for (byte[] replacement : new byte[][] {null, REPLACEMENT}) {
				var result = mockMvc.perform(request(id, "거절할 제목", replacement)
						.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
						.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"))
						.andExpect(jsonPath("$.message").value("운영자가 숨긴 공유 글입니다. 이 글은 수정하거나 삭제할 수 없습니다."))
						.andExpect(jsonPath("$.details.status").value("HIDDEN"))
						.andExpect(jsonPath("$.details.canEdit").value(false))
						.andExpect(jsonPath("$.details.canDelete").value(false))
						.andExpect(jsonPath("$.title").doesNotExist()).andExpect(jsonPath("$.imageUrl").doesNotExist())
						.andExpect(jsonPath("$.ingredients").doesNotExist()).andReturn();
				assertThat(result.getResponse().getContentAsString()).doesNotContain("공유 제목", oldKey, "거절할 제목");
			}
			assertThat(jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id)).isEqualTo(before);
			assertThat(path(oldKey)).hasBinaryContent(JPEG);
			assertThat(count("shared_recipe_photo_deletions")).isZero();
		}
	}

	@Test
	void 사진은_제거할수없고_빈파일중복파일형식용량을_검증한다() throws Exception {
		Long owner = createUser(); Long id = post(owner); String oldKey = key(id);
		mockMvc.perform(request(id, "제목", new byte[0]).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PHOTO_REQUIRED"));
		mockMvc.perform(request(id, "제목", JPEG).file(new MockMultipartFile("image", "b.jpg", "image/jpeg", JPEG))
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(request(id, "제목", new byte[] {1, 2, 3}).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"));
		mockMvc.perform(request(id, "제목", new byte[5 * 1024 * 1024 + 1]).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isPayloadTooLarge()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
		assertThat(key(id)).isEqualTo(oldKey); assertThat(path(oldKey)).hasBinaryContent(JPEG);
		assertThat(jdbcTemplate.queryForObject("SELECT edited_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isNull();
	}

	@Test
	void 제재는_수정메뉴와_서버수정을_차단하되_삭제는_유지한다() throws Exception {
		Long shareOwner = createUser(); Long shareAdmin = createUser(); Long shareId = post(shareOwner);
		LocalDateTime shareNow = LocalDateTime.now(clock);
		jdbcTemplate.update("INSERT INTO user_sanctions(user_id,shared_recipe_id,level,type,starts_at,ends_at,admin_id,created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
				shareOwner, shareId, 1, "SHARE_BAN", shareNow, shareNow.plusDays(7), shareAdmin, shareNow);
		mockMvc.perform(request(shareId, "수정", null).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, shareOwner))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SHARE_SUSPENDED"));
		mockMvc.perform(get(ROOT + "/" + shareId).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, shareOwner))
				.andExpect(jsonPath("$.canEdit").value(false)).andExpect(jsonPath("$.canDelete").value(true));
		mockMvc.perform(get(ROOT + "/mine").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, shareOwner))
				.andExpect(jsonPath("$.content[0].canEdit").value(false));
		deletion.delete(shareOwner, shareId);

		// #448: 계정 정지는 인증된 API가 ACCOUNT_SUSPENDED. 소유 VISIBLE 삭제는 허용 목록이라 HTTP로 204.
		Long accountOwner = createUser(); Long accountAdmin = createUser(); Long accountId = post(accountOwner);
		LocalDateTime accountNow = LocalDateTime.now(clock);
		jdbcTemplate.update("INSERT INTO user_sanctions(user_id,shared_recipe_id,level,type,starts_at,ends_at,admin_id,created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
				accountOwner, accountId, 3, "ACCOUNT_BAN", accountNow, accountNow.plusDays(7), accountAdmin, accountNow);
		evictAccountBanCache(accountOwner);
		Cookie access = new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(accountOwner, UserRole.USER));
		mockMvc.perform(request(accountId, "수정", null).cookie(access))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		mockMvc.perform(get(ROOT + "/" + accountId).cookie(access))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		mockMvc.perform(get(ROOT + "/mine").cookie(access))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
		mockMvc.perform(delete(ROOT + "/" + accountId).cookie(access))
				.andExpect(status().isNoContent());
	}

	@Test
	void DB실패와_호출자롤백은_기존사진을_보존하고_새사진과_큐를_제거한다() throws Exception {
		Long owner = createUser(); Long id = post(owner); String oldKey = key(id);
		jdbcTemplate.execute("ALTER TABLE shared_recipes ADD CONSTRAINT test_edit_failure CHECK (title <> '실패')");
		try {
			assertThatThrownBy(() -> editing.update(owner, id, "실패", photo(REPLACEMENT)))
					.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
		} finally {
			jdbcTemplate.execute("ALTER TABLE shared_recipes DROP CONSTRAINT test_edit_failure");
		}
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> {
			editing.update(owner, id, "변경", photo(REPLACEMENT)); throw new IllegalStateException("rollback");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(key(id)).isEqualTo(oldKey); assertThat(path(oldKey)).hasBinaryContent(JPEG);
		assertThat(count("shared_recipe_photo_deletions")).isZero();
		try (var files = Files.list(path(oldKey).getParent())) { assertThat(files.toList()).containsExactly(path(oldKey)); }
	}

	@Test
	void 이전파일정리실패도_교체성공을_유지하고_영속큐로_재시도한다() throws Exception {
		Long owner = createUser(); Long id = post(owner); String oldKey = key(id); Path old = path(oldKey);
		Files.delete(old); Files.createDirectory(old); Path blocker = Files.write(old.resolve("blocker"), JPEG);
		try {
			var result = editing.update(owner, id, "새 제목", photo(REPLACEMENT));
			assertThat(path(key(id))).hasBinaryContent(REPLACEMENT);
			assertThat(count("shared_recipe_photo_deletions")).isEqualTo(1);
			mockMvc.perform(get(result.imageUrl()).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner)).andExpect(status().isOk());
		} finally { Files.deleteIfExists(blocker); Files.deleteIfExists(old); }
		retry.retryPending(); assertThat(count("shared_recipe_photo_deletions")).isZero();
	}

	@Test
	void 수정은_원본저장장바구니신고순위보상과_주간공유이력을_보존한다() {
		Long owner = createUser(); Long reader = createUser();
		Long recipe = transactionTemplate.execute(tx -> recipes.save(Recipe.create(owner, RecipeSource.QUICK,
				"원본", 1, 10, null, null, List.of(new RecipeIngredient(null, "양파", BigDecimal.ONE,
						RecipeUnit.EA, IngredientCategoryCode.VEGETABLE)), List.of("익힌다"))).id());
		Long id = publish.publish(owner, recipe, "공유 제목", photo(JPEG)); saves.save(reader, id);
		LocalDateTime now = LocalDateTime.now(clock); var week = now.toLocalDate().minusWeeks(1);
		jdbcTemplate.update("UPDATE saved_recipes SET is_favorite = true WHERE user_id = ?", reader);
		jdbcTemplate.update("UPDATE cart_items SET amount = 3.5, updated_at = ? WHERE user_id = ?", now.plusMinutes(1), reader);
		jdbcTemplate.update("INSERT INTO shared_recipe_reports(shared_recipe_id,reporter_id,reason,created_at) VALUES (?, ?, 'OTHER', ?)", id, reader, now);
		jdbcTemplate.update("INSERT INTO shared_recipe_weekly_ranks(week_start,shared_recipe_id,rank_no,save_count,created_at) VALUES (?, ?, 1, 1, ?)", week, id, now);
		jdbcTemplate.update("INSERT INTO generation_quota_grants(user_id,shared_recipe_id,week_start,rank_no,amount,remaining,expires_at,created_at) VALUES (?, ?, ?, 1, 10, 7, ?, ?)", owner, id, week, now.plusMonths(1), now);
		var tables = List.of("recipes", "recipe_ingredients", "recipe_steps", "saved_recipes", "cart_items",
				"shared_recipe_reports", "shared_recipe_weekly_ranks", "generation_quota_grants");
		var snapshots = tables.stream().map(t -> jdbcTemplate.queryForList("SELECT * FROM " + t)).toList();
		awaitEventWrites(); long events = count("events");
		editing.update(owner, id, "수정", photo(REPLACEMENT));
		assertThat(tables.stream().map(t -> jdbcTemplate.queryForList("SELECT * FROM " + t)).toList()).isEqualTo(snapshots);
		awaitEventWrites(); assertThat(count("events")).isEqualTo(events);
		assertThatThrownBy(() -> publish.publish(owner, recipe, "다시 공유", photo(JPEG)))
				.isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getErrorCode().name()).isEqualTo("ALREADY_SHARED"));
	}

	@Test
	void 제목100자와_사진5MiB_경계를_허용하고_파일읽기실패는_기존글을_보존한다() throws Exception {
		Long owner = createUser(); Long id = post(owner);
		byte[] boundary = new byte[5 * 1024 * 1024];
		System.arraycopy(JPEG, 0, boundary, 0, JPEG.length);
		mockMvc.perform(request(id, "가".repeat(100), boundary).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner))
				.andExpect(status().isOk()).andExpect(jsonPath("$.title").value("가".repeat(100)));
		String oldKey = key(id);
		var before = jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id);
		assertThatThrownBy(() -> editing.update(owner, id, "읽기 실패", new SharedRecipePhotoUpload("image/jpeg", 4,
				() -> { throw new java.io.IOException("test read failure"); })))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode().name()).isEqualTo("SERVICE_UNAVAILABLE"));
		assertThat(jdbcTemplate.queryForMap("SELECT * FROM shared_recipes WHERE id = ?", id)).isEqualTo(before);
		assertThat(path(oldKey)).hasSize(boundary.length);
	}

	@Test
	void 수정이_먼저잠그면_후행숨김삭제가_대기하고_최종비공개상태를_유지한다() throws Exception {
		for (boolean deleted : List.of(false, true)) {
			Long owner = createUser(); Long id = post(owner);
			CountDownLatch locked = new CountDownLatch(1); CountDownLatch release = new CountDownLatch(1);
			try (var pool = Executors.newFixedThreadPool(2)) {
				var first = pool.submit(() -> transactionTemplate.executeWithoutResult(tx -> {
					editing.update(owner, id, "수정", photo(REPLACEMENT));
					locked.countDown(); await(release);
				}));
				try {
					assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
					var second = pool.submit(() -> {
						if (deleted) { deletion.delete(owner, id); }
						else { transactionTemplate.executeWithoutResult(tx -> {
							posts.lockOwned(owner, id);
							jdbcTemplate.update("UPDATE shared_recipes SET status = 'HIDDEN' WHERE id = ?", id);
						}); }
					});
					assertThatThrownBy(() -> second.get(250, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
					release.countDown(); first.get(10, TimeUnit.SECONDS); second.get(10, TimeUnit.SECONDS);
				} finally { release.countDown(); }
			}
			assertThat(jdbcTemplate.queryForObject("SELECT status FROM shared_recipes WHERE id = ?", String.class, id))
					.isEqualTo(deleted ? "DELETED" : "HIDDEN");
			mockMvc.perform(get("/api/v1/user/shared-recipe-photos/" + id)
					.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, owner)).andExpect(status().isNotFound());
		}
	}

	@Test
	void 숨김삭제가_먼저잠그면_후행수정은_기다린뒤_거절한다() throws Exception {
		for (boolean deleted : List.of(false, true)) {
			Long owner = createUser(); Long id = post(owner);
			CountDownLatch locked = new CountDownLatch(1); CountDownLatch release = new CountDownLatch(1);
			try (var pool = Executors.newFixedThreadPool(2)) {
				var first = pool.submit(() -> transactionTemplate.executeWithoutResult(tx -> {
					if (deleted) { deletion.delete(owner, id); }
					else { posts.lockOwned(owner, id); jdbcTemplate.update("UPDATE shared_recipes SET status = 'HIDDEN' WHERE id = ?", id); }
					locked.countDown(); await(release);
				}));
				try {
					assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
					var second = pool.submit(() -> {
						try { editing.update(owner, id, "수정", photo(REPLACEMENT)); return "updated"; }
						catch (BusinessException e) { return e.getErrorCode().name(); }
					});
					assertThatThrownBy(() -> second.get(250, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
					release.countDown(); first.get(10, TimeUnit.SECONDS);
					assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(deleted ? "SHARED_RECIPE_NOT_FOUND" : "FORBIDDEN");
				} finally { release.countDown(); }
			}
		}
	}

	private static void await(CountDownLatch latch) {
		try { if (!latch.await(10, TimeUnit.SECONDS)) { throw new IllegalStateException("timeout"); } }
		catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
	}
}
