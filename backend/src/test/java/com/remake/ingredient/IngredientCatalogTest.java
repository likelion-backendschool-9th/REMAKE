package com.remake.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.support.IntegrationTestSupport;

// 재료 사전: Flyway 기준 데이터(V5)와 다른 기능이 쓰는 UseCase를 확인한다. 사전은 서버 안에서만 쓰고 공개 API가 없다.
class IngredientCatalogTest extends IntegrationTestSupport {

	@Autowired
	private GetIngredientCatalogUseCase getIngredientCatalogUseCase;

	@Autowired
	private LoadIngredientCatalogPort loadIngredientCatalogPort;

	@Test
	void 기준_데이터는_카테고리_12종_모두에_항목이_있고_이름이_겹치지_않는다() {
		Integer categories = jdbcTemplate.queryForObject("SELECT count(DISTINCT category_id) FROM ingredient_catalog",
				Integer.class);
		Integer total = jdbcTemplate.queryForObject("SELECT count(*) FROM ingredient_catalog", Integer.class);
		Integer distinct = jdbcTemplate.queryForObject("SELECT count(DISTINCT name) FROM ingredient_catalog",
				Integer.class);

		assertThat(categories).isEqualTo(12);
		assertThat(total).isEqualTo(distinct).isGreaterThan(100);
	}

	@Test
	void 대표_알레르기_재료가_들어_있다() {
		List<String> common = jdbcTemplate.queryForList(
				"SELECT name FROM ingredient_catalog WHERE is_common_exclusion ORDER BY name", String.class);

		assertThat(common).contains("달걀", "우유", "땅콩", "대두", "밀", "메밀", "갑각류", "새우", "게", "고등어", "돼지고기",
				"복숭아", "토마토", "호두");
	}

	@Test
	void 같은_재료의_다른_표기는_각자_행이_있고_대표_알레르기는_하나에만_표시한다() {
		List<String> common = jdbcTemplate.queryForList(
				"SELECT name FROM ingredient_catalog WHERE is_common_exclusion", String.class);

		assertThat(common).contains("달걀", "쇠고기").doesNotContain("계란", "소고기");
		assertThat(getIngredientCatalogUseCase.findCatalogItemByName("계란")).isPresent();
		assertThat(getIngredientCatalogUseCase.findCatalogItemByName("소고기")).isPresent();
	}

	@Test
	void 모든_항목에_냉장고_단위가_있고_대표_재료는_흔히_사는_단위다() {
		Integer withoutUnit = jdbcTemplate.queryForObject(
				"SELECT count(*) FROM ingredient_catalog WHERE unit NOT IN ('G', 'KG', 'ML', 'L', 'EA', 'PACK', 'BUNCH', 'PIECE', 'SHEET')",
				Integer.class);

		assertThat(withoutUnit).isZero();
		assertThat(unitOf("달걀")).isEqualTo(IngredientUnit.EA);
		assertThat(unitOf("계란")).isEqualTo(IngredientUnit.EA);
		assertThat(unitOf("우유")).isEqualTo(IngredientUnit.ML);
		assertThat(unitOf("두부")).isEqualTo(IngredientUnit.EA);
		assertThat(unitOf("대파")).isEqualTo(IngredientUnit.BUNCH);
		assertThat(unitOf("쌀")).isEqualTo(IngredientUnit.KG);
		assertThat(unitOf("간장")).isEqualTo(IngredientUnit.ML);
		assertThat(unitOf("돼지고기")).isEqualTo(IngredientUnit.G);
	}

	// #608(결정 #588): 포장에 무게·용량이 적히는 PACK 품목 43개는 G·ML로 바꾸고, 보류 3개와 유지 11개만 PACK으로 남는다
	@Test
	void PACK_품목_43개는_G_ML로_바뀌고_보류_유지_14개만_PACK이다() {
		List<String> toMl = List.of("우유", "저지방우유", "두유");
		List<String> toG = List.of(
				"콩나물", "숙주", "버섯", "느타리버섯", "새송이버섯", "팽이버섯", "양송이버섯", "표고버섯", "목이버섯",
				"고사리", "방울토마토", "방울양배추", "샐러드채소", "무순",
				"치즈", "요거트", "그릭요거트", "크림치즈",
				"베이컨", "햄", "소시지", "육포",
				"맛살", "어묵",
				"유부", "두부면", "청국장", "템페",
				"냉동감자튀김", "냉동과일", "냉동닭가슴살", "냉동돈가스", "냉동만두", "냉동새우", "냉동야채",
				"냉동치킨너겟", "떡갈비", "순대", "훈제오리",
				"김자반");
		List<String> stillPack = List.of("상추", "깻잎", "청경채",
				"녹차", "홍차", "보리차", "옥수수차", "낫토", "냉동볶음밥", "어묵탕", "과자", "젤리", "쿠키", "샐러드");

		assertThat(toMl.size() + toG.size()).isEqualTo(43);
		toMl.forEach(name -> assertThat(unitOf(name)).as(name).isEqualTo(IngredientUnit.ML));
		toG.forEach(name -> assertThat(unitOf(name)).as(name).isEqualTo(IngredientUnit.G));
		assertThat(jdbcTemplate.queryForList(
				"SELECT name FROM ingredient_catalog WHERE unit = 'PACK'", String.class))
				.containsExactlyInAnyOrderElementsOf(stillPack);
	}

	private IngredientUnit unitOf(String name) {
		return getIngredientCatalogUseCase.findCatalogItemByName(name).orElseThrow().unit();
	}

	@Test
	void 다른_기능이_쓰는_UseCase는_id와_이름으로_읽는다() {
		IngredientCatalogItem egg = getIngredientCatalogUseCase.findCatalogItemByName(" 달걀 ").orElseThrow();

		assertThat(egg.commonExclusion()).isTrue();
		assertThat(getIngredientCatalogUseCase.getCatalogItemsByIds(List.of(egg.id(), -1L)))
				.extracting(IngredientCatalogItem::name).containsExactly("달걀");
		assertThat(getIngredientCatalogUseCase.getCatalogItemsByIds(List.of())).isEmpty();
		assertThat(getIngredientCatalogUseCase.findCatalogItemByName("없는재료이름")).isEmpty();
		assertThat(getIngredientCatalogUseCase.findCatalogItemByName("  ")).isEmpty();
	}

	@Test
	void 캐시한_사전은_DB의_사전과_같다() {
		List<String> dbNames = jdbcTemplate.queryForList("SELECT name FROM ingredient_catalog ORDER BY name", String.class);
		List<IngredientCatalogItem> dbItems = jdbcTemplate.query(
				"SELECT id, category_id, name, unit, shelf_life_days, is_common_exclusion, image_url FROM ingredient_catalog",
				(rs, row) -> new IngredientCatalogItem(rs.getLong("id"), rs.getLong("category_id"), rs.getString("name"),
						IngredientUnit.valueOf(rs.getString("unit")), (Integer) rs.getObject("shelf_life_days"),
						rs.getBoolean("is_common_exclusion"), rs.getString("image_url")));

		// 이름 목록은 DB 정렬 규칙의 순서 그대로다(영수증 분류가 이 목록을 쓴다)
		assertThat(loadIngredientCatalogPort.loadNames()).containsExactlyElementsOf(dbNames);
		assertThat(loadIngredientCatalogPort.loadByIds(dbItems.stream().map(IngredientCatalogItem::id).toList()))
				.containsExactlyInAnyOrderElementsOf(dbItems);
		for (IngredientCatalogItem item : dbItems) {
			assertThat(loadIngredientCatalogPort.loadByName(item.name())).contains(item);
		}
		dbItems.stream().map(IngredientCatalogItem::categoryId).distinct().forEach(categoryId ->
				assertThat(loadIngredientCatalogPort.loadByCategoryId(categoryId))
						.containsExactlyInAnyOrderElementsOf(
								dbItems.stream().filter(item -> item.categoryId().equals(categoryId)).toList()));
	}

	@Test
	void 처음_읽은_뒤에는_DB를_다시_읽지_않고_캐시를_비우면_다시_읽는다() {
		IngredientUnit original = unitOf("우유");
		IngredientUnit changed = original == IngredientUnit.ML ? IngredientUnit.L : IngredientUnit.ML;
		try {
			jdbcTemplate.update("UPDATE ingredient_catalog SET unit = ? WHERE name = '우유'", changed.name());

			assertThat(unitOf("우유")).isEqualTo(original);

			clearIngredientCatalogCache();
			assertThat(unitOf("우유")).isEqualTo(changed);
		} finally {
			// 사전은 테스트 사이에 비워지지 않는 기준 데이터라 되돌린다
			jdbcTemplate.update("UPDATE ingredient_catalog SET unit = ? WHERE name = '우유'", original.name());
			clearIngredientCatalogCache();
		}
	}
}
