package com.remake.share;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.share.application.port.in.GetReferenceSharedRecipesUseCase;
import com.remake.share.application.port.in.ReferenceSharedRecipe;
import com.remake.support.IntegrationTestSupport;

/** 식단표 참고 레시피로 넘기는 공개 공유 레시피(#576). */
class SharedRecipeReferenceTest extends IntegrationTestSupport {

	@Autowired
	private GetReferenceSharedRecipesUseCase useCase;

	private Long author;
	private LocalDateTime now;

	@BeforeEach
	void setUp() {
		author = createUser();
		now = LocalDateTime.now(clock);
	}

	@Test
	void 공개_글만_누적_저장_수_순으로_돌려주고_같으면_최근_공유_순이며_저장_0번도_맨_뒤에_넣는다() {
		Long few = recipe("감자조림", "감자", "간장");
		jdbcTemplate.update("UPDATE recipes SET cook_minutes = 25 WHERE id = ?", few);
		Long many = recipe("돼지고기 김치찌개", "돼지고기", "김치");
		Long older = recipe("계란말이", "계란");
		Long none = recipe("두부부침", "두부");
		Long hidden = recipe("숨긴 레시피", "양파");
		Long deleted = recipe("지운 레시피", "양파");
		Long fewPost = post(few, "VISIBLE", now.minusDays(1));
		Long manyPost = post(many, "VISIBLE", now.minusDays(2));
		Long olderPost = post(older, "VISIBLE", now.minusDays(3));
		post(none, "VISIBLE", now);
		save(post(hidden, "HIDDEN", now), createUser());
		save(post(deleted, "DELETED", now), createUser());
		save(manyPost, createUser());
		save(manyPost, createUser());
		save(fewPost, createUser());
		save(olderPost, createUser());
		// 작성자 본인의 저장은 공유 랭킹처럼 세지 않는다(세면 older가 2번이 되어 few보다 앞선다)
		save(olderPost, author);

		List<ReferenceSharedRecipe> found = useCase.getReferenceRecipes(10);

		assertThat(found).extracting(ReferenceSharedRecipe::recipeId).containsExactly(many, few, older, none);
		assertThat(found.getFirst().ingredientNames()).containsExactly("돼지고기", "김치");
		// 저장 수는 순위에 쓴 값 그대로(작성자 본인 저장 뺌), 조리 시간은 원본 레시피 값이다(식단표 요리 후보, #707)
		assertThat(found).extracting(ReferenceSharedRecipe::saveCount).containsExactly(2, 1, 1, 0);
		assertThat(found).extracting(ReferenceSharedRecipe::cookMinutes).containsExactly(10, 25, 10, 10);
		assertThat(useCase.getReferenceRecipes(2)).extracting(ReferenceSharedRecipe::recipeId)
				.containsExactly(many, few);
	}

	@Test
	void 제목은_사용자가_쓴_공유_글_제목이_아니라_원본_레시피_제목이고_여러_주_공유는_하나로_묶는다() {
		Long recipeId = recipe("버섯볶음", "버섯");
		save(post(recipeId, "VISIBLE", now.minusWeeks(1)), createUser());
		save(post(recipeId, "VISIBLE", now), createUser());

		List<ReferenceSharedRecipe> found = useCase.getReferenceRecipes(10);

		assertThat(found).hasSize(1);
		assertThat(found.getFirst().title()).isEqualTo("버섯볶음").doesNotContain("공유 글 제목");
		// 여러 주 공유의 저장 수는 더한다
		assertThat(found.getFirst().saveCount()).isEqualTo(2);
	}

	@Test
	void 같은_원본의_숨김_삭제_글_저장은_순위에_세지_않고_공개_글이_모두_없어지면_후보에서_빠진다() {
		Long mixed = recipe("감자조림", "감자");
		Long other = recipe("두부부침", "두부");
		Long noVisible = recipe("양파볶음", "양파");
		// mixed: 공개 글 저장 1번, 같은 원본의 숨김·삭제 글 저장 3번씩(세면 other보다 앞선다)
		Long mixedVisible = post(mixed, "VISIBLE", now.minusWeeks(2));
		save(mixedVisible, createUser());
		Long mixedHidden = post(mixed, "HIDDEN", now.minusWeeks(1));
		Long mixedDeleted = post(mixed, "DELETED", now);
		for (int i = 0; i < 3; i++) {
			save(mixedHidden, createUser());
			save(mixedDeleted, createUser());
		}
		Long otherPost = post(other, "VISIBLE", now.minusWeeks(3));
		save(otherPost, createUser());
		save(otherPost, createUser());
		save(post(noVisible, "HIDDEN", now.minusWeeks(1)), createUser());
		save(post(noVisible, "DELETED", now), createUser());

		assertThat(useCase.getReferenceRecipes(10)).extracting(ReferenceSharedRecipe::recipeId)
				.containsExactly(other, mixed);

		// 마지막 공개 글까지 삭제되면 원본이 후보에서 빠진다
		jdbcTemplate.update("UPDATE shared_recipes SET status = 'DELETED', title = NULL, image_key = NULL WHERE id = ?",
				mixedVisible);

		assertThat(useCase.getReferenceRecipes(10)).extracting(ReferenceSharedRecipe::recipeId)
				.containsExactly(other);
	}

	private Long recipe(String title, String... names) {
		Long recipeId = createRecipe(author);
		jdbcTemplate.update("UPDATE recipes SET title = ? WHERE id = ?", title, recipeId);
		for (int i = 0; i < names.length; i++) {
			jdbcTemplate.update("""
					INSERT INTO recipe_ingredients (recipe_id, name, amount, unit, sort_order, created_at)
					VALUES (?, ?, 1, 'EA', ?, ?)
					""", recipeId, names[i], i, now);
		}
		return recipeId;
	}

	private Long post(Long recipeId, String status, LocalDateTime sharedAt) {
		boolean deleted = status.equals("DELETED");
		return jdbcTemplate.queryForObject("""
				INSERT INTO shared_recipes (recipe_id, title, image_key, status, hidden_at, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
				""", Long.class, recipeId, deleted ? null : "공유 글 제목", deleted ? null : "reference-test.jpg",
				status, status.equals("HIDDEN") ? sharedAt : null, sharedAt, sharedAt);
	}

	private void save(Long postId, Long userId) {
		jdbcTemplate.update("""
				INSERT INTO saved_recipes (user_id, recipe_id, shared_recipe_id, saved_at)
				SELECT ?, recipe_id, id, ? FROM shared_recipes WHERE id = ?
				""", userId, now, postId);
	}
}
