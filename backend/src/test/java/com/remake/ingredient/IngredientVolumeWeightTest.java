package com.remake.ingredient;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.remake.ingredient.application.port.in.GetIngredientVolumeWeightUseCase;
import com.remake.support.IntegrationTestSupport;

// 재료별 g/ml 환산표(#610): Flyway 기준 데이터(V48)와 장바구니·요리 차감·식단표가 같이 쓰는 조회 UseCase를 확인한다.
class IngredientVolumeWeightTest extends IntegrationTestSupport {

	@Autowired
	private GetIngredientVolumeWeightUseCase getIngredientVolumeWeightUseCase;

	@Test
	void 첫_값은_고춧가루와_다진마늘이고_출처가_있다() {
		List<String> rows = jdbcTemplate.queryForList("""
				SELECT c.name || '=' || w.grams_per_ml FROM ingredient_volume_weights w
				JOIN ingredient_catalog c ON c.id = w.catalog_id
				WHERE w.source <> '' ORDER BY c.name
				""", String.class);

		assertThat(rows).containsExactly("고춧가루=0.500", "다진마늘=0.800");
	}

	@Test
	void 사전_이름과_정확히_같을_때만_찾는다() {
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("고춧가루")).hasValueSatisfying(
				value -> assertThat(value).isEqualByComparingTo("0.5"));
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl(" 다진마늘 ")).hasValueSatisfying(
				value -> assertThat(value).isEqualByComparingTo("0.8"));

		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("다진 마늘")).isEmpty();
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("고운 고춧가루")).isEmpty();
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("고춧")).isEmpty();
	}

	@Test
	void 사전에_있어도_값이_없거나_사전에_없는_이름은_비어_있다() {
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("간장")).isEmpty();
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("없는재료")).isEmpty();
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl("")).isEmpty();
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl((String) null)).isEmpty();
	}

	@Test
	void 여러_이름을_한_번에_찾으면_값이_있는_이름만_받은_그대로_돌려준다() {
		var result = getIngredientVolumeWeightUseCase.findGramsPerMl(
				Arrays.asList("고춧가루", " 다진마늘", "간장", "다진 마늘", null, "고춧가루"));

		assertThat(result).containsOnlyKeys("고춧가루", " 다진마늘");
		assertThat(result.get("고춧가루")).isEqualByComparingTo(new BigDecimal("0.5"));
		assertThat(result.get(" 다진마늘")).isEqualByComparingTo(new BigDecimal("0.8"));
		assertThat(getIngredientVolumeWeightUseCase.findGramsPerMl(List.of())).isEmpty();
	}
}
