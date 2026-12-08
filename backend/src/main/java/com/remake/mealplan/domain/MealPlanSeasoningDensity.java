package com.remake.mealplan.domain;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.remake.ingredient.domain.IngredientCategoryCode;

/**
 * 식단표 장부에서만 쓰는 기본 양념의 근사 g/ml(#707 12-09 c안). 냉장고 양념 줄에 계량 환산표(#610) 값이 없을 때만 채운다.
 * <p>
 * 조리법 AI는 양념을 작은술·큰술로 쓰는데 재료 사전의 소금·설탕·고추장·된장·후추·깨는 g라, 환산값이 없으면 냉장고에 있어도 붙지 않고
 * 장바구니에 담겼다(12-09 실측: 기본 양념 490줄 중 379줄). 장부는 남은 양을 가늠하는 데만 쓰고 실제 차감은 요리 완료 때 따로 하므로
 * (StockLedger) 근사값을 쓴다. 식단표가 장바구니에 담을 양념 줄을 사전 단위(g)로 바꿀 때도 같은 값을 쓴다(MealPlanComposer).
 * 장바구니 기능 자체·요리 완료 차감·화면 표시는 이 값을 쓰지 않는다.
 * <p>
 * 값은 계량스푼에 담아 윗면을 평평하게 깎은 양(큰술 15ml) 기준의 어림값이다. 입자·종류에 따라 10~20% 차이가 난다.
 * 계량 환산표에 정식 값이 들어오면 그 값이 우선이고, 이 표에서 지운다.
 */
public final class MealPlanSeasoningDensity {

	/** 기준 이름 → g/ml(큰술당 무게 ÷ 15). */
	static final Map<String, BigDecimal> GRAMS_PER_ML;

	static {
		Map<String, BigDecimal> values = new LinkedHashMap<>();
		values.put("소금", new BigDecimal("1.0")); // 1큰술 약 15g. 고운 소금 1.2, 꽃소금·천일염 0.8~0.9의 가운데
		values.put("설탕", new BigDecimal("0.85")); // 1큰술 약 12.5g(백설탕)
		values.put("고추장", new BigDecimal("1.25")); // 1큰술 약 19g
		values.put("된장", new BigDecimal("1.15")); // 1큰술 약 17~18g
		values.put("후추", new BigDecimal("0.45")); // 1큰술 약 7g(가루)
		values.put("깨", new BigDecimal("0.6")); // 1큰술 약 9g(볶은 통깨)
		GRAMS_PER_ML = Map.copyOf(values);
	}

	/** 이름 규칙으로 맞추지 못하는 다른 표기. */
	private static final Map<String, String> ALIASES = Map.of("후춧가루", "후추");

	private final MealPlanIngredientNames names;

	public MealPlanSeasoningDensity(MealPlanIngredientNames names) {
		this.names = names;
	}

	/** 양념 줄이고 g/ml이 비어 있으면 근사값을 채운다. 그 밖은 그대로 돌려준다. */
	public FridgeStock withFallback(FridgeStock stock) {
		if (stock.gramsPerMl() != null || stock.categoryCode() != IngredientCategoryCode.SEASONING) {
			return stock;
		}
		return gramsPerMl(stock.name()).map(stock::withGramsPerMl).orElse(stock);
	}

	/**
	 * 양념 이름(냉장고 양념 줄, 장바구니로 갈 양념 줄)의 근사 g/ml. 기준 이름이 같거나(참깨 → 깨) 두 글자 이상 기본 양념 이름이 들어 있으면
	 * (꽃소금 → 소금) 맞춘다. 막는 짝(초고추장은 고추장 아님)은 맞추지 않는다(MealPlanIngredientNames.contains).
	 * 여럿이 맞으면 긴 이름이 먼저다.
	 */
	public Optional<BigDecimal> gramsPerMl(String fridgeName) {
		String name = ALIASES.getOrDefault(fridgeName.strip(), fridgeName.strip());
		return GRAMS_PER_ML.entrySet().stream()
				.filter(entry -> names.matches(entry.getKey(), name, IngredientCategoryCode.SEASONING))
				.max((a, b) -> Integer.compare(a.getKey().length(), b.getKey().length()))
				.map(Map.Entry::getValue);
	}
}
