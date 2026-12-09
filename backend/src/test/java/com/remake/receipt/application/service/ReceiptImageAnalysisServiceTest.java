package com.remake.receipt.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.out.ReadReceiptTextPort;
import com.remake.receipt.application.port.out.ReadReceiptTextPort.ClassifiedFood;

class ReceiptImageAnalysisServiceTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private final EventTracker events = mock(EventTracker.class);
	private final GetIngredientCatalogUseCase catalog = mock(GetIngredientCatalogUseCase.class);
	private final GetIngredientCategoriesUseCase categories = mock(GetIngredientCategoriesUseCase.class);
	private final Map<String, IngredientCatalogItem> entries = new HashMap<>();
	private static final Long USER_ID = 1L;

	@BeforeEach
	void stubCatalog() {
		when(catalog.getCatalogItemsByNames(any())).thenAnswer(call -> {
			List<String> names = call.getArgument(0);
			return names.stream().filter(entries::containsKey).map(entries::get).toList();
		});
		when(catalog.findCatalogItemByName(any())).thenAnswer(call ->
				Optional.ofNullable(entries.get(call.getArgument(0))));
	}

	@Test
	void 같은_OCR_출력에서_판매처와_구매일과_품목을_읽는다() {
		byte[] image = {1, 2, 3};
		entries.put("우유", new IngredientCatalogItem(1L, 2L, "우유", IngredientUnit.PACK, 7, false,
				"/images/ingredients/milk.webp"));

		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.DAIRY_EGG, "유제품·달걀", null, StorageLocation.FRIDGE, 6));
		var service = new ReceiptImageAnalysisService((input, timeout) -> {
			assertThat(input).isSameAs(image);
			assertThat(timeout).isEqualTo(Duration.ofSeconds(30));
			return """
					상호: 테스트 마트
					판매일 26-11-16
					품목명 수량 금액
					우유 2개 5,000
					수세미 1개 2,000
					""";
		}, events, CLOCK, catalog, categories, (userId, key) -> false);

		var result = service.analyze(USER_ID, image);
		assertThat(result.header().storeName()).isEqualTo("테스트 마트");
		assertThat(result.header().purchasedOn()).isEqualTo(LocalDate.of(2026, 11, 16));
		assertThat(result.items()).singleElement().satisfies(item -> {
			assertThat(item.source().name()).isEqualTo("우유");
			assertThat(item.source().totalPrice()).isEqualTo(5000);
			assertThat(item.unit()).isEqualTo(IngredientUnit.PACK);
			// 맞춘 사전 재료의 이미지(등록 후 냉장고에 보일 그림)
			assertThat(item.imageUrl()).isEqualTo("/images/ingredients/milk.webp");
		});
		verify(events).track(eq(EventName.RECEIPT_SCAN_SUCCEEDED), eq(Screen.RECEIPT_SCAN),
				argThat(properties -> properties.keySet().equals(Set.of("item_count", "food_item_count", "duration_ms"))
						&& properties.get("item_count").equals(2)
						&& properties.get("food_item_count").equals(1)
						&& (long) properties.get("duration_ms") >= 0),
				eq(EventTrackCommand.ofUser(USER_ID)));
		verifyNoMoreInteractions(events);
		verify(catalog).getCatalogItemsByNames(List.of("우유", "수세미"));
		verifyNoMoreInteractions(catalog);
	}

	@ParameterizedTest
	@CsvSource({"2026-11-16, 2026-11-22", ", 2026-11-26"})
	void 소비기한은_구매일이_없어도_KST_오늘과_카테고리_보관기간으로_추정한다(String purchasedOn,
			LocalDate expectedExpiration) {
		entries.put("우유", new IngredientCatalogItem(1L, 2L, "우유", IngredientUnit.PACK, 99, false));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.DAIRY_EGG, "유제품·달걀", null, StorageLocation.FRIDGE, 6));
		// UTC로는 전날인 시각에도 KST 날짜(11/20)를 쓴다.
		Clock boundary = Clock.fixed(Instant.parse("2026-11-19T15:30:00Z"), ZoneId.of("Asia/Seoul"));
		var service = new ReceiptImageAnalysisService((image, timeout) ->
				"상호: 테스트마트\n" + (purchasedOn == null ? "" : "구매일: " + purchasedOn + "\n")
						+ "품목명 수량 금액\n우유 1개 3,000\n",
				events, boundary, catalog, categories, (userId, key) -> false);

		var result = service.analyze(USER_ID, new byte[]{1});

		assertThat(result.header().purchasedOn()).isEqualTo(purchasedOn == null ? null : LocalDate.parse(purchasedOn));
		assertThat(result.items()).singleElement()
				.satisfies(item -> assertThat(item.expirationDate()).isEqualTo(expectedExpiration));
	}

	@Test
	void 일괄_조회는_정확한_이름을_별칭보다_우선하고_같은_이름의_품목도_따로_유지한다() {
		entries.put("유정란(봉)", new IngredientCatalogItem(1L, 2L, "유정란(봉)", IngredientUnit.PACK, 7, false));
		entries.put("유정란", new IngredientCatalogItem(2L, 2L, "유정란", IngredientUnit.EA, 7, false));
		entries.put("달걀", new IngredientCatalogItem(3L, 2L, "달걀", IngredientUnit.EA, 7, false));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.DAIRY_EGG, "유제품·달걀", "/images/categories/dairy-egg.png", StorageLocation.FRIDGE, 6));
		var service = new ReceiptImageAnalysisService((image, timeout) -> """
				품목명 수량 금액
				유정란(봉) 1 3,000
				유정란 2 5,000
				유정란 1 4,000
				""", events, CLOCK, catalog, categories, (userId, key) -> false);

		var items = service.analyze(USER_ID, new byte[0]).items();
		assertThat(items).extracting(item -> item.name()).containsExactly("유정란(봉)", "유정란", "유정란");
		assertThat(items).extracting(item -> item.source().totalPrice()).containsExactly(3000L, 5000L, 4000L);
		assertThat(items.get(1).amount()).isEqualByComparingTo("2");
		assertThat(items.get(2).amount()).isEqualByComparingTo("1");
		// 사전 재료에 이미지가 없으면 카테고리 이미지
		assertThat(items).extracting(item -> item.imageUrl()).containsOnly("/images/categories/dairy-egg.png");
		verify(catalog).getCatalogItemsByNames(List.of("유정란(봉)", "유정란", "달걀"));

		entries.remove("유정란(봉)");
		items = service.analyze(USER_ID, new byte[0]).items();
		assertThat(items).extracting(item -> item.name()).containsExactly("유정란", "유정란", "유정란");

		entries.remove("유정란");
		items = service.analyze(USER_ID, new byte[0]).items();
		assertThat(items).extracting(item -> item.name()).containsExactly("달걀", "달걀", "달걀");
	}

	@ParameterizedTest
	@ValueSource(strings = {"사과맛 사탕", "사과(맛) 사탕", "사과-맛 사탕", "사과／맛 사탕"})
	void 미매칭_상품만_분류하고_사전에서_확인된_후보의_원본_수량과_가격을_유지한다(String flavoredCandy) {
		var reader = mock(ReadReceiptTextPort.class);
		byte[] image = {1};
		when(reader.read(image, Duration.ofSeconds(30))).thenReturn("""
				품목명 수량 금액
				동물복지 유정란 15개입 2개 4,500
				감자 깎는 칼 1개 2,000
				우유 2개 5,000
				정체불명상품 1개 700
				매콤한 컵라면 1개 1,400
				우리콩 촌두부 2개 5,800
				두부 물빼기 틀 1개 6,000
				알 수 없는 상품 1개 1,000
				사과향 주방세제 1개 2,000
				얼큰한 칼국수 1개 3,000
				%s 1개 1,500
				""".formatted(flavoredCandy));
		var catalogNames = List.of("달걀", "우유", "라면", "컵라면", "두부", "사과", "칼국수");
		when(catalog.getCatalogNames()).thenReturn(catalogNames);
		when(reader.classifyUnmatched(eq(List.of("동물복지 유정란 15개입", "감자 깎는 칼", "정체불명상품", "매콤한 컵라면",
				"우리콩 촌두부", "두부 물빼기 틀", "알 수 없는 상품", "사과향 주방세제", "얼큰한 칼국수", flavoredCandy)),
				argThat(timeout -> timeout.isPositive() && timeout.compareTo(Duration.ofSeconds(30)) < 0)))
				.thenReturn(Map.of(0, new ClassifiedFood("유정란", null), 1, new ClassifiedFood("우유", null),
						2, new ClassifiedFood("없는재료", "우유"), 3, new ClassifiedFood("라면", null),
						4, new ClassifiedFood("촌두부", null), 5, new ClassifiedFood("두부", null),
						6, new ClassifiedFood("촌두부", null), 7, new ClassifiedFood("사과", null),
						8, new ClassifiedFood("칼국수", null), 9, new ClassifiedFood("사과", null)));
		entries.put("달걀", new IngredientCatalogItem(1L, 2L, "달걀", IngredientUnit.EA, 7, false));
		entries.put("우유", new IngredientCatalogItem(3L, 2L, "우유", IngredientUnit.PACK, 7, false));
		entries.put("컵라면", new IngredientCatalogItem(4L, 2L, "컵라면", IngredientUnit.EA, 7, false));
		entries.put("두부", new IngredientCatalogItem(5L, 2L, "두부", IngredientUnit.EA, 7, false));
		entries.put("사과", new IngredientCatalogItem(6L, 2L, "사과", IngredientUnit.EA, 7, false));
		entries.put("칼국수", new IngredientCatalogItem(7L, 2L, "칼국수", IngredientUnit.EA, 7, false));

		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));

		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories, (userId, key) -> false);

		var items = service.analyze(USER_ID, image).items();

		assertThat(items).extracting(item -> item.name()).containsExactly("달걀", "우유", "컵라면", "두부", "칼국수");
		assertThat(items.getFirst().source().name()).isEqualTo("동물복지 유정란 15개입");
		assertThat(items.getFirst().source().totalPrice()).isEqualTo(4500);
		assertThat(items.getFirst().amount()).isEqualByComparingTo("30");

		doThrow(new BusinessException(ErrorCode.OCR_TIMEOUT)).when(reader).classifyUnmatched(any(), any());
		assertThat(service.analyze(USER_ID, image).items()).extracting(item -> item.name()).containsExactly("우유");
	}

	@ParameterizedTest
	@ValueSource(strings = {"두부 물빼기 틀", "두부 물빼기 틀 대형", "두부 물빼기 틀 2P"})
	void 도구명_뒤_크기나_포장_옵션이_있어도_비식품은_제외한다(String toolName) {
		var reader = mock(ReadReceiptTextPort.class);
		byte[] image = {1};
		when(reader.read(image, Duration.ofSeconds(30))).thenReturn("""
				품목명 수량 금액
				%s 1개 6,000
				우리콩 촌두부 2개 5,800
				얼큰한 칼국수 1개 3,000
				우유 1개 2,000
				""".formatted(toolName));
		var catalogNames = List.of("두부", "칼국수", "우유");
		when(catalog.getCatalogNames()).thenReturn(catalogNames);
		when(reader.classifyUnmatched(eq(List.of(toolName, "우리콩 촌두부", "얼큰한 칼국수")), any()))
				.thenReturn(Map.of(0, new ClassifiedFood("두부", null), 1, new ClassifiedFood("촌두부", null),
						2, new ClassifiedFood("칼국수", null)));
		entries.put("두부", new IngredientCatalogItem(1L, 2L, "두부", IngredientUnit.EA, 7, false));
		entries.put("칼국수", new IngredientCatalogItem(2L, 2L, "칼국수", IngredientUnit.EA, 7, false));
		entries.put("우유", new IngredientCatalogItem(3L, 2L, "우유", IngredientUnit.PACK, 7, false));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));

		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories, (userId, key) -> false);

		assertThat(service.analyze(USER_ID, image).items()).extracting(item -> item.name())
				.containsExactly("두부", "칼국수", "우유");
	}

	@Test
	void 세부명이_사전에_없으면_검증된_기준명을_사용하고_중량_미확정_품목은_확인을_요구한다() {
		var reader = mock(ReadReceiptTextPort.class);
		byte[] image = {1};
		when(reader.read(image, Duration.ofSeconds(30))).thenReturn("""
				품목명 수량 금액
				호주 소고기 등심 1팩 13,340
				냉장 등심 1팩 10,000
				유기농 모둠쌈(300g) 2 4,780
				모둠쌈 1봉 2,390
				""");
		when(reader.classifyUnmatched(eq(List.of("호주 소고기 등심", "냉장 등심", "유기농 모둠쌈(300g)")), any()))
				.thenReturn(Map.of(0, new ClassifiedFood("소고기등심", "소고기"),
						1, new ClassifiedFood("소고기등심", "소고기"),
						2, new ClassifiedFood("모둠쌈", null)));
		entries.put("소고기", new IngredientCatalogItem(1L, 2L, "소고기", IngredientUnit.G, 7, false));
		entries.put("모둠쌈", new IngredientCatalogItem(2L, 2L, "모둠쌈", IngredientUnit.G, 5, false));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));

		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories, (userId, key) -> false);

		var items = service.analyze(USER_ID, image).items();

		assertThat(items).extracting(item -> item.name()).containsExactly("소고기", "모둠쌈", "모둠쌈");
		assertThat(items.getFirst().amount()).isNull();
		assertThat(items.get(1).amount()).isEqualByComparingTo("600");
		assertThat(items.getLast().source().packageUnit()).isEqualTo(IngredientUnit.PACK);
		assertThat(items.getLast().amount()).isNull();
	}

	@Test
	void 읽을_수_있는_품목이_없으면_인식_실패를_반환한다() {
		var service = new ReceiptImageAnalysisService((image, timeout) -> "상호: 테스트 마트", events, CLOCK, catalog, categories, (userId, key) -> false);

		assertThatThrownBy(() -> service.analyze(USER_ID, new byte[0]))
				.isInstanceOfSatisfying(BusinessException.class,
						exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.RECEIPT_NOT_RECOGNIZED));
		verify(events).track(eq(EventName.RECEIPT_SCAN_FAILED), eq(Screen.RECEIPT_SCAN),
				argThat(properties -> properties.keySet().equals(Set.of("error_code", "duration_ms"))
						&& properties.get("error_code").equals("RECEIPT_NOT_RECOGNIZED")
						&& (long) properties.get("duration_ms") >= 0),
				eq(EventTrackCommand.ofUser(USER_ID)));
		verifyNoMoreInteractions(events);
	}
}
