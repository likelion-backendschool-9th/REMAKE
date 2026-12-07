package com.remake.ingredient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase.UnitLookup;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitSource;
import com.remake.ingredient.domain.ResolvedIngredientUnit;
import com.remake.support.IntegrationTestSupport;

// 재료명으로 단위 정하기(#145): 실제 사전(V5)으로 정확히 같음 → 들어 있는 이름(같은 카테고리) → EA 순서를 확인한다.
class IngredientUnitResolveTest extends IntegrationTestSupport {

	@Autowired
	private ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;

	private IngredientUnit resolve(String name, IngredientCategoryCode category) {
		return resolveIngredientUnitUseCase.resolveUnit(name, category);
	}

	@Test
	void 일괄_조회는_단위와_출처를_입력_순서대로_반환한다() {
		var lookups = List.of(
				new UnitLookup(" 우유 ", IngredientCategoryCode.ETC),
				new UnitLookup("유기농 우유", IngredientCategoryCode.DAIRY_EGG),
				new UnitLookup("저지방 우유", IngredientCategoryCode.DAIRY_EGG),
				new UnitLookup("쌀과자", IngredientCategoryCode.PROCESSED),
				new UnitLookup("유기농 우유", null),
				new UnitLookup("유기농 우유", IngredientCategoryCode.DAIRY_EGG));

		assertThat(resolveIngredientUnitUseCase.resolveUnits(lookups))
				.containsExactlyElementsOf(lookups.stream()
						.map(lookup -> resolveWithSource(lookup.name(), lookup.categoryCode())).toList());
	}

	@Test
	void 사전_이름과_정확히_같으면_사전_단위다() {
		assertThat(resolve("우유", IngredientCategoryCode.DAIRY_EGG)).isEqualTo(IngredientUnit.PACK);
		assertThat(resolve("대파", IngredientCategoryCode.VEGETABLE)).isEqualTo(IngredientUnit.BUNCH);
		assertThat(resolve("  쌀  ", IngredientCategoryCode.GRAIN)).isEqualTo(IngredientUnit.KG);
	}

	@Test
	void 정확히_같으면_입력한_카테고리가_달라도_사전_단위다() {
		assertThat(resolve("우유", IngredientCategoryCode.ETC)).isEqualTo(IngredientUnit.PACK);
		assertThat(resolve("우유", null)).isEqualTo(IngredientUnit.PACK);
	}

	@Test
	void 수식어가_붙은_이름은_같은_카테고리의_사전_이름으로_정한다() {
		assertThat(resolve("한돈 앞다리 돼지고기", IngredientCategoryCode.MEAT)).isEqualTo(IngredientUnit.G);
		assertThat(resolve("유기농 우유", IngredientCategoryCode.DAIRY_EGG)).isEqualTo(IngredientUnit.PACK);
		assertThat(resolve("맛있는 김치", IngredientCategoryCode.SIDE_DISH)).isEqualTo(IngredientUnit.G);
	}

	@Test
	void 카테고리가_다르면_들어_있어도_EA다() {
		// 쌀(GRAIN, KG)이 들어 있지만 가공식품이라 인정하지 않는다
		assertThat(resolve("쌀과자", IngredientCategoryCode.PROCESSED)).isEqualTo(IngredientUnit.EA);
	}

	@Test
	void 한_글자_사전_이름은_정확히_같을_때만_인정한다() {
		assertThat(resolve("김", IngredientCategoryCode.SEAFOOD)).isEqualTo(IngredientUnit.SHEET);
		assertThat(resolve("구운김", IngredientCategoryCode.SEAFOOD)).isEqualTo(IngredientUnit.EA);
		// 쌀(KG)도 한 글자라 햅쌀에서는 찾지 않는다
		assertThat(resolve("햅쌀", IngredientCategoryCode.GRAIN)).isEqualTo(IngredientUnit.EA);
	}

	@Test
	void 사전에_없으면_EA다() {
		assertThat(resolve("없는재료이름", IngredientCategoryCode.VEGETABLE)).isEqualTo(IngredientUnit.EA);
		assertThat(resolve("없는재료이름", null)).isEqualTo(IngredientUnit.EA);
	}

	@Test
	void 카테고리가_없으면_정확히_같은_이름만_찾는다() {
		assertThat(resolve("유기농 우유", null)).isEqualTo(IngredientUnit.EA);
	}

	@Test
	void 이름이_비어_있으면_INVALID_INPUT이다() {
		assertThatThrownBy(() -> resolve("  ", IngredientCategoryCode.MEAT))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
		assertThatThrownBy(() -> resolve(null, null)).isInstanceOf(BusinessException.class);
	}

	// #642: 사전에서 찾은 단위(원래 EA인 재료 포함)는 CATALOG, 찾지 못해 기본값으로 정한 단위만 DEFAULT다

	private ResolvedIngredientUnit resolveWithSource(String name, IngredientCategoryCode category) {
		return resolveIngredientUnitUseCase.resolve(name, category);
	}

	@Test
	void 사전에서_찾은_단위는_CATALOG다() {
		assertThat(resolveWithSource("대파", IngredientCategoryCode.VEGETABLE))
				.isEqualTo(new ResolvedIngredientUnit(IngredientUnit.BUNCH, IngredientUnitSource.CATALOG));
		// 이름에 같은 카테고리의 사전 이름이 들어 있어도 사전에서 찾은 것이다
		// 사전 단위가 바뀌지 않는 품목(낫토 PACK)으로 본다. 우유는 #608에서 ML로 바뀐다
		assertThat(resolveWithSource("유기농 낫토", IngredientCategoryCode.BEAN_TOFU))
				.isEqualTo(new ResolvedIngredientUnit(IngredientUnit.PACK, IngredientUnitSource.CATALOG));
	}

	@Test
	void 사전에서_원래_EA인_재료도_CATALOG다() {
		ResolvedIngredientUnit egg = resolveWithSource("계란", IngredientCategoryCode.DAIRY_EGG);
		assertThat(egg.unit()).isEqualTo(IngredientUnit.EA);
		assertThat(egg.source()).isEqualTo(IngredientUnitSource.CATALOG);
		assertThat(egg.isDefault()).isFalse();
	}

	@Test
	void 사전에서_찾지_못하면_DEFAULT다() {
		assertThat(resolveWithSource("없는재료이름", IngredientCategoryCode.VEGETABLE))
				.isEqualTo(new ResolvedIngredientUnit(IngredientUnit.EA, IngredientUnitSource.DEFAULT));
		assertThat(resolveWithSource("쌀과자", IngredientCategoryCode.PROCESSED).isDefault()).isTrue();
		assertThat(resolveWithSource("구운김", IngredientCategoryCode.SEAFOOD).isDefault()).isTrue();
		// 카테고리가 없으면 정확히 같은 이름만 찾으므로 수식어가 붙은 이름은 DEFAULT다
		assertThat(resolveWithSource("유기농 우유", null).isDefault()).isTrue();
	}

	@Test
	void resolveUnit은_resolve와_같은_단위다() {
		for (String name : new String[] {"우유", "유기농 우유", "쌀과자", "계란", "없는재료이름"}) {
			assertThat(resolve(name, IngredientCategoryCode.DAIRY_EGG))
					.isEqualTo(resolveWithSource(name, IngredientCategoryCode.DAIRY_EGG).unit());
		}
	}

	@Test
	void resolve도_이름이_비어_있으면_INVALID_INPUT이다() {
		assertThatThrownBy(() -> resolveWithSource(" ", null))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
	}
}
