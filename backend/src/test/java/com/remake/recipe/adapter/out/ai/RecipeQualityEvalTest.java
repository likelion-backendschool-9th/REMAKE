package com.remake.recipe.adapter.out.ai;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import com.remake.global.config.GeminiProperties;
import com.remake.global.error.BusinessException;
import com.remake.recipe.application.port.out.GeneratedRecipe;
import com.remake.recipe.application.port.out.RecipeAiRequest;
import com.remake.recipe.application.port.out.RecipeAiRequest.FridgeItem;
import com.remake.recipe.domain.CookTime;
import com.remake.recipe.domain.CookingMethod;
import com.remake.recipe.domain.CookingTool;
import com.remake.recipe.domain.CustomOptions;
import com.remake.recipe.domain.Cuisine;
import com.remake.recipe.domain.RecipeSource;
import com.remake.recipe.domain.Taste;
import com.remake.user.domain.AllergenCode;

import tools.jackson.databind.json.JsonMapper;

/**
 * 레시피 품질 평가 도구. 실제 Gemini를 부르므로 평소({@code ./gradlew test})에는 건너뛴다. CI에서도 돌지 않는다.
 * <p>
 * 고정한 냉장고 입력 {@link #cases()}로 레시피를 만들고, 사람이 읽기 쉬운 마크다운과 기계 점검 결과를
 * {@code backend/build/recipe-eval/<label>.md}에 쓴다. 프롬프트·temperature·모델을 바꾸기 전후에 같은 입력으로 돌려
 * 점수를 비교하는 데 쓴다(점수는 사람이 파일을 읽고 매긴다).
 * <p>
 * 실행(키는 셸 환경변수로만 넘기고, 이 파일과 결과 파일에 적지 않는다):
 * <pre>
 * $env:RECIPE_EVAL = "true"; $env:GEMINI_API_KEY = "..."; $env:RECIPE_EVAL_LABEL = "baseline"
 * ./gradlew test --tests "*RecipeQualityEvalTest"
 * </pre>
 * 환경변수: RECIPE_EVAL(true일 때만 실행), GEMINI_API_KEY(필수), GEMINI_MODEL(선택), RECIPE_EVAL_LABEL(결과 파일 이름, 기본 run),
 * RECIPE_EVAL_RUNS(입력마다 몇 번 만들지, 기본 1), RECIPE_EVAL_PAUSE_MS(호출 사이 쉬는 시간, 기본 4500. 무료 티어 분당 한도용).
 * Spring 앱을 띄우지 않으므로 Docker도 필요 없다.
 */
@EnabledIfEnvironmentVariable(named = "RECIPE_EVAL", matches = "true")
class RecipeQualityEvalTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final LocalDate SOON = LocalDate.of(2026, 11, 28);
	private static final LocalDate LATER = LocalDate.of(2026, 12, 20);
	private static final Pattern MINUTES = Pattern.compile("(\\d+)\\s*분");
	private static final Pattern TIME_CUE = Pattern.compile("\\d+\\s*(분|초)");
	private static final Pattern HEAT_CUE = Pattern.compile("(약불|중불|중약불|센불|강불|약한 불|중간 불|센 불|전자레인지|오븐|에어프라이어|\\d+\\s*도)");

	/** 평가 입력 한 건. */
	private record EvalCase(String name, RecipeAiRequest request) {
	}

	private static FridgeItem item(long id, String name, String amount, String unit, boolean soon) {
		return new FridgeItem(id, name, new BigDecimal(amount), unit, soon ? SOON : LATER, soon);
	}

	private static RecipeAiRequest quick(int servings, boolean supplement, List<AllergenCode> excluded,
			FridgeItem... items) {
		return new RecipeAiRequest(RecipeSource.QUICK, servings, supplement, List.of(items), null, excluded);
	}

	private static RecipeAiRequest custom(int servings, boolean supplement, Taste taste, CookTime cookTime,
			CookingTool tool, CookingMethod method, Cuisine cuisine, List<AllergenCode> excluded, FridgeItem... items) {
		List<Long> ids = List.of(items).stream().map(FridgeItem::ingredientId).toList();
		return new RecipeAiRequest(RecipeSource.CUSTOM, servings, supplement, List.of(items),
				new CustomOptions(servings, ids, taste, cookTime, tool, method, cuisine, excluded), excluded);
	}

	/** 대표 입력. 재료가 적은 경우, 임박 재료, 어울리지 않는 조합, 알레르기, 보충 켬·끔, 인분 1~4, 커스텀 옵션을 섞는다. */
	static List<EvalCase> cases() {
		List<AllergenCode> none = List.of();
		List<EvalCase> cases = new ArrayList<>();
		cases.add(new EvalCase("01 빠른·2인·보충끔·재료 2개", quick(2, false, none,
				item(1, "계란", "4", "EA", true), item(2, "대파", "1", "BUNCH", false))));
		cases.add(new EvalCase("02 빠른·2인·보충켬·가정식 재료", quick(2, true, none,
				item(1, "계란", "6", "EA", false), item(2, "대파", "1", "BUNCH", true), item(3, "양파", "2", "EA", false),
				item(4, "두부", "1", "PACK", true), item(5, "김치", "300", "G", false))));
		cases.add(new EvalCase("03 빠른·2인·보충끔·채소와 두부", quick(2, false, none,
				item(1, "두부", "1", "PACK", true), item(2, "애호박", "1", "EA", false), item(3, "양파", "1", "EA", false),
				item(4, "대파", "1", "BUNCH", false))));
		cases.add(new EvalCase("04 빠른·2인·보충켬·임박 재료 여러 개", quick(2, true, none,
				item(1, "우유", "500", "ML", true), item(2, "베이컨", "200", "G", true), item(3, "계란", "4", "EA", false),
				item(4, "슬라이스 치즈", "4", "PACK", true))));
		cases.add(new EvalCase("05 빠른·2인·보충켬·어울리지 않는 조합", quick(2, true, none,
				item(1, "우유", "500", "ML", false), item(2, "김치", "300", "G", true), item(3, "초콜릿", "100", "G", false),
				item(4, "멸치", "50", "G", false))));
		cases.add(new EvalCase("06 빠른·4인·보충켬·고기와 채소", quick(4, true, none,
				item(1, "돼지고기 앞다리살", "400", "G", true), item(2, "감자", "3", "EA", false),
				item(3, "당근", "1", "EA", false), item(4, "양파", "2", "EA", false))));
		cases.add(new EvalCase("07 빠른·1인·보충끔·냉동 재료", quick(1, false, none,
				item(1, "냉동만두", "10", "EA", false), item(2, "대파", "1", "BUNCH", false))));
		cases.add(new EvalCase("08 빠른·2인·보충켬·알레르기(냉장고에 있는 새우·계란 제외)", quick(2, true,
				List.of(AllergenCode.SHRIMP, AllergenCode.EGG),
				item(1, "냉동새우", "200", "G", true), item(2, "계란", "4", "EA", false), item(3, "애호박", "1", "EA", false),
				item(4, "양파", "1", "EA", false))));
		cases.add(new EvalCase("09 빠른·3인·보충켬·재료 1개", quick(3, true, none,
				item(1, "감자", "5", "EA", false))));
		cases.add(new EvalCase("10 커스텀·2인·보충켬·매운 볶음 15분 이내", custom(2, true, Taste.SPICY, CookTime.WITHIN_15,
				CookingTool.FRYING_PAN, CookingMethod.STIR_FRY, Cuisine.KOREAN, none,
				item(1, "돼지고기 목살", "300", "G", true), item(2, "양파", "1", "EA", false), item(3, "대파", "1", "BUNCH", false),
				item(4, "김치", "200", "G", false))));
		cases.add(new EvalCase("11 커스텀·4인·보충켬·순한 찌개 30분 이내", custom(4, true, Taste.MILD, CookTime.WITHIN_30,
				CookingTool.POT, CookingMethod.SOUP_STEW, Cuisine.KOREAN, none,
				item(1, "두부", "1", "PACK", true), item(2, "애호박", "1", "EA", false), item(3, "감자", "2", "EA", false),
				item(4, "양파", "1", "EA", false), item(5, "대파", "1", "BUNCH", false))));
		cases.add(new EvalCase("12 커스텀·2인·보충켬·양식 오븐", custom(2, true, null, CookTime.WITHIN_60,
				CookingTool.OVEN, CookingMethod.GRILL, Cuisine.WESTERN, none,
				item(1, "닭가슴살", "500", "G", true), item(2, "브로콜리", "1", "EA", false), item(3, "감자", "2", "EA", false))));
		cases.add(new EvalCase("13 커스텀·2인·보충끔·에어프라이어 짠맛", custom(2, false, Taste.SALTY, CookTime.WITHIN_15,
				CookingTool.AIR_FRYER, null, Cuisine.SIMPLE, none,
				item(1, "고구마", "3", "EA", false), item(2, "베이컨", "100", "G", true))));
		cases.add(new EvalCase("14 커스텀·2인·보충켬·분식", custom(2, true, Taste.SPICY, null,
				CookingTool.FRYING_PAN, null, Cuisine.BUNSIK, none,
				item(1, "떡볶이떡", "300", "G", true), item(2, "어묵", "4", "PACK", false), item(3, "대파", "1", "BUNCH", false))));
		cases.add(new EvalCase("15 커스텀·3인·보충켬·밥솥 1시간", custom(3, true, null, CookTime.WITHIN_60,
				CookingTool.RICE_COOKER, null, Cuisine.SIMPLE, none,
				item(1, "쌀", "600", "G", false), item(2, "당근", "1", "EA", false), item(3, "표고버섯", "5", "EA", true),
				item(4, "소고기 다짐육", "150", "G", true))));
		cases.add(new EvalCase("16 커스텀·2인·보충켬·무침(오징어)", custom(2, true, Taste.SPICY, CookTime.WITHIN_30,
				null, CookingMethod.SEASONED, Cuisine.KOREAN, none,
				item(1, "오징어", "2", "EA", true), item(2, "양파", "1", "EA", false), item(3, "청양고추", "3", "EA", false))));
		return cases;
	}

	@Test
	void 레시피를_만들어_파일로_저장한다() throws IOException, InterruptedException {
		String apiKey = System.getenv("GEMINI_API_KEY");
		if (apiKey == null || apiKey.isBlank()) {
			throw new IllegalStateException("GEMINI_API_KEY 환경변수가 필요합니다.");
		}
		String model = envOrDefault("GEMINI_MODEL", GeminiProperties.DEFAULT_MODEL);
		String label = envOrDefault("RECIPE_EVAL_LABEL", "run");
		int runs = Integer.parseInt(envOrDefault("RECIPE_EVAL_RUNS", "1"));
		long pauseMs = Long.parseLong(envOrDefault("RECIPE_EVAL_PAUSE_MS", "4500"));

		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(10));
		requestFactory.setReadTimeout(Duration.ofSeconds(90));
		RestClient restClient = RestClient.builder().baseUrl(GeminiProperties.DEFAULT_BASE_URL)
				.requestFactory(requestFactory).build();
		GeminiRecipeAdapter adapter = new GeminiRecipeAdapter(restClient,
				new GeminiProperties(apiKey, model, null, null), JSON);

		StringBuilder summary = new StringBuilder();
		StringBuilder body = new StringBuilder();
		int total = 0;
		int failed = 0;
		int flagged = 0;
		// 일부 입력만 다시 돌릴 때: RECIPE_EVAL_ONLY="01,08,15" (입력 이름 앞 번호)
		List<String> only = List.of(envOrDefault("RECIPE_EVAL_ONLY", "").split(",")).stream()
				.map(String::strip).filter(s -> !s.isEmpty()).toList();
		for (EvalCase evalCase : cases()) {
			if (!only.isEmpty() && only.stream().noneMatch(evalCase.name()::startsWith)) {
				continue;
			}
			List<String> previousTitles = new ArrayList<>();
			for (int run = 1; run <= runs; run++) {
				total++;
				RecipeAiRequest base = evalCase.request();
				RecipeAiRequest current = previousTitles.isEmpty() ? base
						: new RecipeAiRequest(base.source(), base.servings(), base.supplementEnabled(),
								base.fridgeIngredients(), base.customOptions(), base.excludedAllergenCodes(),
								previousTitles);
				String title = runs > 1 ? evalCase.name() + " (#" + run + ")" : evalCase.name();
				body.append("\n## ").append(title).append("\n\n").append(describeInput(current)).append("\n");
				try {
					GeneratedRecipe recipe = adapter.generate(current);
					previousTitles.add(0, recipe.title());
					List<String> problems = check(current, recipe);
					if (!problems.isEmpty()) {
						flagged++;
					}
					body.append(render(recipe, problems));
					summary.append("| ").append(title).append(" | ").append(recipe.title()).append(" | ")
							.append(problems.isEmpty() ? "-" : String.join("; ", problems)).append(" |\n");
				} catch (BusinessException e) {
					failed++;
					body.append("**생성 실패**: ").append(e.getErrorCode()).append("\n");
					summary.append("| ").append(title).append(" | (실패) | ").append(e.getErrorCode()).append(" |\n");
				}
				Thread.sleep(pauseMs);
			}
		}

		StringBuilder out = new StringBuilder();
		out.append("# 레시피 품질 평가: ").append(label).append("\n\n");
		out.append("- 모델: ").append(model).append("\n");
		out.append("- 호출 ").append(total).append("건, 생성 실패 ").append(failed).append("건, 기계 점검에 걸린 건 ")
				.append(flagged).append("건\n");
		out.append("- 점수는 아래 각 레시피를 읽고 사람이 매긴다. 항목(각 0~2점): 따라 하면 요리가 되는가 / 양과 간이 맞는가 / ")
				.append("시간·불 세기가 현실적인가 / 순서가 맞는가 / 재료 조합이 말이 되는가\n\n");
		out.append("| 입력 | 제목 | 기계 점검 |\n| --- | --- | --- |\n").append(summary).append(body);

		Path dir = Path.of("build", "recipe-eval");
		Files.createDirectories(dir);
		Path file = dir.resolve(label.replaceAll("[^A-Za-z0-9_.-]", "_") + ".md");
		Files.writeString(file, out.toString());
		System.out.println("레시피 평가 결과: " + file.toAbsolutePath());
	}

	private static String envOrDefault(String name, String fallback) {
		String value = System.getenv(name);
		return value == null || value.isBlank() ? fallback : value;
	}

	private static String describeInput(RecipeAiRequest request) {
		StringBuilder text = new StringBuilder();
		text.append("- ").append(request.source()).append(", ").append(request.servings()).append("인분, 재료 보충 ")
				.append(request.supplementEnabled() ? "켬" : "끔").append("\n");
		text.append("- 냉장고: ");
		List<String> items = new ArrayList<>();
		for (FridgeItem item : request.fridgeIngredients()) {
			items.add(item.name() + " " + item.amount().stripTrailingZeros().toPlainString() + item.unit()
					+ (item.expiringSoon() ? "(임박)" : ""));
		}
		text.append(String.join(", ", items)).append("\n");
		if (!request.excludedAllergenCodes().isEmpty()) {
			text.append("- 제외 알레르기: ").append(request.excludedAllergenCodes()).append("\n");
		}
		CustomOptions options = request.customOptions();
		if (options != null) {
			text.append("- 옵션: 맛=").append(options.taste()).append(", 시간=").append(options.cookTime())
					.append(", 도구=").append(options.tool()).append(", 방식=").append(options.method())
					.append(", 유형=").append(options.cuisine()).append("\n");
		}
		return text.toString();
	}

	private static String render(GeneratedRecipe recipe, List<String> problems) {
		StringBuilder text = new StringBuilder();
		text.append("\n**").append(recipe.title()).append("** · ").append(recipe.cookMinutes()).append("분\n\n");
		text.append("재료\n");
		if (recipe.ingredients() != null) {
			for (GeneratedRecipe.Ingredient ingredient : recipe.ingredients()) {
				text.append("- ").append(ingredient.name()).append(" ")
						.append(ingredient.amount() == null ? "" : ingredient.amount().stripTrailingZeros().toPlainString())
						.append(" ").append(ingredient.unit())
						.append(ingredient.fridgeIngredientId() == null ? " (냉장고 밖)" : "").append("\n");
			}
		}
		text.append("\n조리\n");
		if (recipe.steps() != null) {
			int number = 1;
			for (String step : recipe.steps()) {
				text.append(number++).append(". ").append(step).append("\n");
			}
		}
		if (recipe.tips() != null) {
			text.append("\n팁: ").append(recipe.tips()).append("\n");
		}
		if (!problems.isEmpty()) {
			text.append("\n> 기계 점검: ").append(String.join("; ", problems)).append("\n");
		}
		text.append("\n점수: ☐ / ☐ / ☐ / ☐ / ☐\n");
		return text.toString();
	}

	/** 사람이 보기 전에 걸러낼 수 있는 명백한 문제만 점검한다. 통과해도 좋은 레시피라는 뜻은 아니다. */
	static List<String> check(RecipeAiRequest request, GeneratedRecipe recipe) {
		List<String> problems = new ArrayList<>();
		List<String> steps = recipe.steps() == null ? List.of() : recipe.steps();
		List<GeneratedRecipe.Ingredient> ingredients = recipe.ingredients() == null ? List.of() : recipe.ingredients();
		String stepsText = String.join(" ", steps);

		if (steps.size() < 4 || steps.size() > 10) {
			problems.add("단계 " + steps.size() + "개");
		}
		long withTime = steps.stream().filter(step -> TIME_CUE.matcher(step).find()).count();
		long withHeat = steps.stream().filter(step -> HEAT_CUE.matcher(step).find()).count();
		if (withTime * 2 < steps.size()) {
			problems.add("시간 단서 있는 단계 " + withTime + "/" + steps.size());
		}
		if (withHeat == 0) {
			problems.add("불 세기·가열 도구 단서 없음");
		}
		for (GeneratedRecipe.Ingredient ingredient : ingredients) {
			String name = ingredient.name() == null ? "" : ingredient.name().strip();
			if (!name.isEmpty() && !stepsText.contains(name) && !stepsText.contains(shortName(name))) {
				problems.add("단계에 안 나오는 재료: " + name);
			}
			if (ingredient.fridgeIngredientId() != null) {
				request.fridgeIngredients().stream()
						.filter(item -> item.ingredientId().equals(ingredient.fridgeIngredientId())).findFirst()
						.ifPresent(item -> {
							if (ingredient.amount() != null && sameUnit(item.unit(), ingredient.unit())
									&& ingredient.amount().compareTo(item.amount()) > 0) {
								problems.add("보유량 초과: " + name);
							}
						});
			} else if (!request.supplementEnabled() && !"물".equals(name)) {
				problems.add("보충 끔인데 냉장고 밖 재료: " + name);
			}
		}
		int sum = 0;
		for (String step : steps) {
			Matcher matcher = MINUTES.matcher(step == null ? "" : step);
			while (matcher.find()) {
				sum += Integer.parseInt(matcher.group(1));
			}
		}
		if (recipe.cookMinutes() != null && sum > 0 && sum > recipe.cookMinutes() * 2) {
			problems.add("단계의 분 합(" + sum + ") > 조리 시간(" + recipe.cookMinutes() + ")의 2배");
		}
		if (request.customOptions() != null && request.customOptions().cookTime() != null
				&& recipe.cookMinutes() != null) {
			int limit = switch (request.customOptions().cookTime()) {
				case WITHIN_15 -> 15;
				case WITHIN_30 -> 30;
				case WITHIN_60 -> 60;
				case ANY -> Integer.MAX_VALUE;
			};
			if (recipe.cookMinutes() > limit) {
				problems.add("조리 시간 제한 초과: " + recipe.cookMinutes() + "분");
			}
		}
		return problems;
	}

	private static boolean sameUnit(String fridgeUnit, String recipeUnit) {
		return fridgeUnit != null && recipeUnit != null
				&& fridgeUnit.toUpperCase(Locale.ROOT).equals(recipeUnit.toUpperCase(Locale.ROOT));
	}

	/** "돼지고기 앞다리살"처럼 긴 이름은 첫 낱말만으로도 단계에 나온 것으로 본다. */
	private static String shortName(String name) {
		int space = name.indexOf(' ');
		return space > 0 ? name.substring(0, space) : name;
	}

}
