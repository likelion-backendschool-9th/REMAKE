package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import com.remake.global.config.UploadProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.share.application.port.in.PublishSharedRecipeUseCase;
import com.remake.share.application.port.in.ReportSharedRecipeUseCase;
import com.remake.share.application.port.in.HandleSharedRecipeReportUseCase;
import com.remake.share.application.port.in.DeleteSharedRecipeUseCase;
import com.remake.share.application.port.in.ExpireHiddenSharedRecipesUseCase;
import com.remake.share.application.port.in.RetrySharedRecipePhotoDeletionUseCase;
import com.remake.share.application.port.in.SaveSharedRecipeUseCase;
import com.remake.share.application.port.in.SharedRecipePhotoUpload;
import com.remake.share.application.port.out.ExpireHiddenSharedRecipePort;
import com.remake.share.domain.SharedRecipeReportReason;
import com.remake.share.domain.SharedRecipeReportResult;
import com.remake.support.IntegrationTestSupport;

class HiddenSharedRecipePolicyApiTest extends IntegrationTestSupport {
	private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1};
	private static final String ROOT = "/api/v1/user/shared-recipes";
	@Autowired private PublishSharedRecipeUseCase publish;
	@Autowired private ReportSharedRecipeUseCase reports;
	@Autowired private HandleSharedRecipeReportUseCase handling;
	@Autowired private DeleteSharedRecipeUseCase deletion;
	@Autowired private ExpireHiddenSharedRecipesUseCase expiry;
	@Autowired private RetrySharedRecipePhotoDeletionUseCase retry;
	@Autowired private ExpireHiddenSharedRecipePort retention;
	@Autowired private SaveSharedRecipeUseCase saves;
	@Autowired private UploadProperties uploads;
	@Autowired private com.remake.user.application.port.in.DeleteAccountUseCase accounts;

	private Long post(Long author) {
		return publish.publish(author, createRecipe(author), "공유 제목", new SharedRecipePhotoUpload(
				"image/jpeg", JPEG.length, () -> new ByteArrayInputStream(JPEG)));
	}
	private Long hide(Long author) {
		Long id = post(author);
		reports.report(createUser(), id, SharedRecipeReportReason.OTHER);
		handling.handle(createUser(), id, SharedRecipeReportResult.VIOLATION);
		return id;
	}
	private Path file(Long id) {
		return Path.of(uploads.rootDirectory()).resolve(jdbcTemplate.queryForObject(
				"SELECT image_key FROM shared_recipes WHERE id = ?", String.class, id));
	}
	private void purged(Long id) {
		assertThat(jdbcTemplate.queryForMap("SELECT status, title, image_key FROM shared_recipes WHERE id = ?", id))
				.containsEntry("status", "HIDDEN").containsEntry("title", null).containsEntry("image_key", null);
		assertThat(jdbcTemplate.queryForObject("SELECT content_purged_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id))
				.isNotNull();
	}
	private long count(String table) { return jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class); }

	@Test
	void 신고접수만으로는_작성자권한을_막지않고_운영자확인때부터_안내만_제공한다() throws Exception {
		Long author = createUser(); Long id = post(author); Long other = createUser();
		reports.report(other, id, SharedRecipeReportReason.OTHER);
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
				.andExpect(status().isOk()).andExpect(jsonPath("$.canEdit").value(true)).andExpect(jsonPath("$.canDelete").value(true));
		clock.advance(Duration.ofHours(2)); LocalDateTime hiddenAt = LocalDateTime.now(clock);
		handling.handle(createUser(), id, SharedRecipeReportResult.VIOLATION);
		assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isEqualTo(hiddenAt);
		for (var request : List.of(get(ROOT + "/" + id), delete(ROOT + "/" + id))) {
			mockMvc.perform(request.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
					.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"))
					.andExpect(jsonPath("$.details.status").value("HIDDEN"))
					.andExpect(jsonPath("$.details.canDelete").value(false)).andExpect(jsonPath("$.details.canEdit").value(false))
					.andExpect(jsonPath("$.title").doesNotExist()).andExpect(jsonPath("$.steps").doesNotExist());
		}
		mockMvc.perform(delete(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, other))
				.andExpect(status().isNotFound());
		assertThat(file(id)).exists();
	}

	@Test
	void 최초숨김_30일직전에는_유지하고_정확한경계에서_정리하며_반복해도_변하지않는다() throws Exception {
		Long author = createUser(); Long id = hide(author); Path path = file(id);
		LocalDateTime hiddenAt = LocalDateTime.now(clock);
		clock.advance(Duration.ofDays(30).minusSeconds(1));
		assertThat(expiry.expire()).isZero(); assertThat(path).exists();
		clock.advance(Duration.ofSeconds(1));
		assertThat(expiry.expire()).isEqualTo(1); purged(id); assertThat(path).doesNotExist();
		LocalDateTime purgedAt = jdbcTemplate.queryForObject("SELECT content_purged_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id);
		clock.advance(Duration.ofDays(1)); assertThat(expiry.expire()).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT content_purged_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isEqualTo(purgedAt);
		assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isEqualTo(hiddenAt);
		mockMvc.perform(get(ROOT + "/mine").requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
				.andExpect(status().isOk()).andExpect(jsonPath("$.content[0].title").isEmpty())
				.andExpect(jsonPath("$.content[0].canEdit").value(false)).andExpect(jsonPath("$.content[0].canDelete").value(false));
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isForbidden());
	}

	@Test
	void 제재종료후_새공유는_허용하되_숨김글은_복원하거나_기한을_연장하지않는다() throws Exception {
		Long author = createUser(); Long id = hide(author); LocalDateTime hiddenAt = LocalDateTime.now(clock);
		assertThatThrownBy(() -> post(author)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SHARE_SUSPENDED));
		clock.advance(Duration.ofDays(7)); Long next = post(author);
		mockMvc.perform(get(ROOT + "/" + next).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
				.andExpect(status().isOk()).andExpect(jsonPath("$.canEdit").value(true));
		mockMvc.perform(get(ROOT + "/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isForbidden());
		assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isEqualTo(hiddenAt);
		assertThat(expiry.expire()).isZero();
	}

	@Test
	void 탈퇴와_최근수정시각은_최초기한을_변경하지않는다() throws Exception {
		Long author = createUser(); Long id = hide(author); LocalDateTime hiddenAt = LocalDateTime.now(clock);
		clock.advance(Duration.ofDays(29));
		jdbcTemplate.update("UPDATE users SET email = 'hidden-retention@example.test' WHERE id = ?", author);
		var code = new java.util.concurrent.atomic.AtomicReference<String>();
		org.mockito.Mockito.doAnswer(invocation -> { code.set(invocation.getArgument(1)); return null; })
				.when(deletionCodeMailAdapter).send(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString());
		mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/user/account/deletion-code")
				.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isCreated());
		accounts.delete(new com.remake.user.application.port.in.DeleteAccountUseCase.Command(author,
				com.remake.user.domain.DeletionMethod.EMAIL_CODE, code.get(), null, null, null));
		jdbcTemplate.update("UPDATE shared_recipes SET updated_at = ? WHERE id = ?", LocalDateTime.now(clock), id);
		clock.advance(Duration.ofDays(1)); assertThat(expiry.expire()).isEqualTo(1); purged(id);
		assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id = ?", LocalDateTime.class, id)).isEqualTo(hiddenAt);
	}

	@Test
	void 정리트랜잭션_롤백은_내용과사진을_유지하고_큐를_남기지않는다() {
		Long id = hide(createUser()); Path path = file(id); clock.advance(Duration.ofDays(30));
		assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(tx -> {
			assertThat(expiry.expire()).isEqualTo(1); assertThat(path).exists();
			throw new IllegalStateException("rollback");
		})).isInstanceOf(IllegalStateException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT title FROM shared_recipes WHERE id = ?", String.class, id)).isEqualTo("공유 제목");
		assertThat(count("shared_recipe_photo_deletions")).isZero(); assertThat(path).exists();
		assertThat(expiry.expire()).isEqualTo(1); purged(id);
	}

	@Test
	void 사진삭제실패는_영속큐로_재시도하고_원문접근은_이미_차단한다() throws Exception {
		Long author = createUser(); Long id = hide(author); Path path = file(id);
		Files.delete(path); Files.createDirectory(path); Path blocker = Files.write(path.resolve("blocker"), JPEG);
		clock.advance(Duration.ofDays(30));
		try {
			assertThat(expiry.expire()).isEqualTo(1); purged(id);
			assertThat(count("shared_recipe_photo_deletions")).isEqualTo(1);
			mockMvc.perform(get("/api/v1/user/shared-recipe-photos/" + id).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
					.andExpect(status().isNotFound());
			retry.retryPending(); assertThat(count("shared_recipe_photo_deletions")).isEqualTo(1);
		} finally { Files.deleteIfExists(blocker); Files.deleteIfExists(path); }
		Files.write(path, JPEG); retry.retryPending();
		assertThat(path).doesNotExist(); assertThat(count("shared_recipe_photo_deletions")).isZero();
	}

	@Test
	void 동시정리는_한번만_적용하고_사진이_이미없어도_성공한다() throws Exception {
		Long id = hide(createUser()); Files.delete(file(id)); clock.advance(Duration.ofDays(30));
		CountDownLatch start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(2)) {
			Callable<Integer> action = () -> { start.await(); return expiry.expire(); };
			var first = pool.submit(action); var second = pool.submit(action); start.countDown();
			assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
		}
		purged(id); assertThat(count("shared_recipe_photo_deletions")).isZero();
	}

	@Test
	void 자동정리는_원본_타인저장즐겨찾기_장바구니_신고제재_확정순위보상을_보존한다() {
		Long author = createUser(); Long reader = createUser(); Long id = post(author);
		Long original = jdbcTemplate.queryForObject("SELECT recipe_id FROM shared_recipes WHERE id = ?", Long.class, id);
		LocalDateTime now = LocalDateTime.now(clock); var week = now.toLocalDate().minusWeeks(1);
		jdbcTemplate.update("INSERT INTO recipe_ingredients(recipe_id,name,amount,unit,sort_order,category_code,created_at) VALUES (?,'양파',1,'EA',0,'VEGETABLE',?)", original, now);
		jdbcTemplate.update("INSERT INTO recipe_steps(recipe_id,step_no,content,created_at) VALUES (?,1,'익힌다',?)", original, now);
		saves.save(reader, id);
		jdbcTemplate.update("UPDATE saved_recipes SET is_favorite = true WHERE user_id = ?", reader);
		jdbcTemplate.update("UPDATE cart_items SET amount = 3.5, updated_at = ? WHERE user_id = ?", now.plusMinutes(1), reader);
		jdbcTemplate.update("INSERT INTO shared_recipe_weekly_ranks(week_start,shared_recipe_id,rank_no,save_count,created_at) VALUES (?,?,1,1,?)", week, id, now);
		jdbcTemplate.update("INSERT INTO shared_recipe_weekly_settlements VALUES (?,?)", week, now);
		jdbcTemplate.update("INSERT INTO generation_quota_grants(user_id,shared_recipe_id,week_start,rank_no,amount,remaining,expires_at,created_at) VALUES (?,?,?,1,10,7,?,?)", author, id, week, now.plusMonths(2), now);
		reports.report(reader, id, SharedRecipeReportReason.OTHER);
		handling.handle(createUser(), id, SharedRecipeReportResult.VIOLATION);
		awaitEventWrites(); long events = count("events"); clock.advance(Duration.ofDays(30));
		assertThat(expiry.expire()).isEqualTo(1); purged(id);
		assertThat(count("recipes")).isEqualTo(1);
		assertThat(count("recipe_ingredients")).isEqualTo(1); assertThat(count("recipe_steps")).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM cart_items WHERE user_id = ?", BigDecimal.class, reader)).isEqualByComparingTo("3.5");
		assertThat(jdbcTemplate.queryForMap("SELECT shared_recipe_id,is_favorite FROM saved_recipes WHERE user_id = ?", reader))
				.containsEntry("shared_recipe_id", id).containsEntry("is_favorite", true);
		for (String table : List.of("shared_recipe_reports", "user_sanctions", "shared_recipe_weekly_ranks", "generation_quota_grants")) {
			assertThat(jdbcTemplate.queryForObject("SELECT shared_recipe_id FROM " + table, Long.class)).isEqualTo(id);
		}
		assertThat(jdbcTemplate.queryForObject("SELECT remaining FROM generation_quota_grants", Integer.class)).isEqualTo(7);
		assertThat(count("shared_recipe_weekly_settlements")).isEqualTo(1);
		awaitEventWrites(); assertThat(count("events")).isEqualTo(events);
	}

	@Test
	void 기존숨김시각_보정은_최초위반처리근거만_사용하고_근거없는행을_날조하지않는다() throws Exception {
		String migration = new ClassPathResource("db/migration/V40__retain_and_expire_hidden_shared_recipe_content.sql")
				.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		transactionTemplate.executeWithoutResult(tx -> {
			// 임시 테이블이 이 트랜잭션 동안에만 실제 테이블 이름을 가린다.
			jdbcTemplate.execute("CREATE TEMP TABLE shared_recipes (id bigint, status varchar(20), title text, image_key text, updated_at timestamp, CONSTRAINT ck_shared_recipes_content CHECK (true)) ON COMMIT DROP");
			jdbcTemplate.execute("CREATE TEMP TABLE shared_recipe_reports(shared_recipe_id bigint,status varchar(20),result varchar(20),handled_at timestamp) ON COMMIT DROP");
			jdbcTemplate.execute("INSERT INTO shared_recipes VALUES (1,'HIDDEN','제목','사진','2026-12-01'),(2,'HIDDEN','제목','사진','2026-12-01')");
			jdbcTemplate.execute("INSERT INTO shared_recipe_reports VALUES (1,'DONE','VIOLATION','2026-10-01'),(1,'DONE','VIOLATION','2026-11-01'),(2,'DONE','NO_ISSUE','2026-10-01')");
			jdbcTemplate.execute(migration);
			assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id=1", LocalDateTime.class)).isEqualTo(LocalDateTime.of(2026,10,1,0,0));
			assertThat(retention.countUnresolvedHiddenPosts()).isEqualTo(1);
			assertThat(jdbcTemplate.queryForObject("SELECT hidden_at FROM shared_recipes WHERE id=2", LocalDateTime.class)).isNull();
		});
	}
	@Test
	void 정리와_운영자삭제가_경합해도_최소이력과_사진큐가_손상되지않는다() throws Exception {
		Long author = createUser(); Long id = hide(author); Path path = file(id);
		// 기존 처리 후 새로 유입된 대기 이력을 재현한다. 신고 API는 이미 HIDDEN인 글을 거절한다.
		jdbcTemplate.update("INSERT INTO shared_recipe_reports(shared_recipe_id,reporter_id,reason,created_at) VALUES (?,?,'OTHER',?)", id, createUser(), LocalDateTime.now(clock));
		Long admin = createUser(); clock.advance(Duration.ofDays(30));
		CountDownLatch start = new CountDownLatch(1);
		try (var pool = Executors.newFixedThreadPool(2)) {
			var first = pool.submit(() -> { start.await(); return expiry.expire(); });
			var second = pool.submit(() -> { start.await(); return handling.handle(admin, id, SharedRecipeReportResult.DELETED); });
			start.countDown(); first.get(10, TimeUnit.SECONDS); second.get(10, TimeUnit.SECONDS);
		}
		assertThat(jdbcTemplate.queryForMap("SELECT status,title,image_key FROM shared_recipes WHERE id = ?", id))
				.containsEntry("status", "DELETED").containsEntry("title", null).containsEntry("image_key", null);
		assertThat(count("shared_recipe_reports")).isEqualTo(2); assertThat(count("user_sanctions")).isEqualTo(2);
		assertThat(path).doesNotExist(); assertThat(count("shared_recipe_photo_deletions")).isZero();
	}

	@Test
	void 제재중_다른공개글은_수정권한만_막고_작성자삭제는_허용한다() throws Exception {
		Long author = createUser(); Long visible = post(author); Long hidden = hide(author);
		mockMvc.perform(get(ROOT + "/" + visible).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author))
				.andExpect(status().isOk()).andExpect(jsonPath("$.canEdit").value(false)).andExpect(jsonPath("$.canDelete").value(true));
		deletion.delete(author, visible);
		mockMvc.perform(get(ROOT + "/" + visible).requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, author)).andExpect(status().isNotFound());
		assertThatThrownBy(() -> deletion.delete(author, hidden)).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
	}

}
