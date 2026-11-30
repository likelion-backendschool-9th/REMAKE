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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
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
	private final ResolveIngredientUnitUseCase ingredientUnits = mock(ResolveIngredientUnitUseCase.class);
	private static final Long USER_ID = 1L;
	@Test
	void 같은_OCR_출력에서_판매처와_구매일과_품목을_읽는다() {
		byte[] image = {1, 2, 3};
		when(catalog.findCatalogItemByName("우유")).thenReturn(Optional.of(
				new IngredientCatalogItem(1L, 2L, "우유", IngredientUnit.EA, 7, false)));
		when(ingredientUnits.resolveUnit("우유", IngredientCategoryCode.DAIRY_EGG)).thenReturn(IngredientUnit.PACK);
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
		}, events, CLOCK, catalog, categories, ingredientUnits, (userId, key) -> false);

		var result = service.analyze(USER_ID, image);
		assertThat(result.header().storeName()).isEqualTo("테스트 마트");
		assertThat(result.header().purchasedOn()).isEqualTo(LocalDate.of(2026, 11, 16));
		assertThat(result.items()).singleElement().satisfies(item -> {
			assertThat(item.source().name()).isEqualTo("우유");
			assertThat(item.source().totalPrice()).isEqualTo(5000);
			assertThat(item.unit()).isEqualTo(IngredientUnit.PACK);
		});
		verify(events).track(eq(EventName.RECEIPT_SCAN_SUCCEEDED), eq(Screen.RECEIPT_SCAN),
				argThat(properties -> properties.keySet().equals(Set.of("item_count", "food_item_count", "duration_ms"))
						&& properties.get("item_count").equals(2)
						&& properties.get("food_item_count").equals(1)
						&& (long) properties.get("duration_ms") >= 0),
				eq(EventTrackCommand.ofUser(USER_ID)));
		verifyNoMoreInteractions(events);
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
		when(catalog.findCatalogItemByName("달걀")).thenReturn(Optional.of(
				new IngredientCatalogItem(1L, 2L, "달걀", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("우유")).thenReturn(Optional.of(
				new IngredientCatalogItem(3L, 2L, "우유", IngredientUnit.PACK, 7, false)));
		when(catalog.findCatalogItemByName("컵라면")).thenReturn(Optional.of(
				new IngredientCatalogItem(4L, 2L, "컵라면", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("두부")).thenReturn(Optional.of(
				new IngredientCatalogItem(5L, 2L, "두부", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("사과")).thenReturn(Optional.of(
				new IngredientCatalogItem(6L, 2L, "사과", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("칼국수")).thenReturn(Optional.of(
				new IngredientCatalogItem(7L, 2L, "칼국수", IngredientUnit.EA, 7, false)));
		when(ingredientUnits.resolveUnit("칼국수", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(ingredientUnits.resolveUnit("두부", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(ingredientUnits.resolveUnit("컵라면", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));
		when(ingredientUnits.resolveUnit("달걀", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(ingredientUnits.resolveUnit("우유", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.PACK);
		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories,
				ingredientUnits, (userId, key) -> false);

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
		when(catalog.findCatalogItemByName("두부")).thenReturn(Optional.of(
				new IngredientCatalogItem(1L, 2L, "두부", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("칼국수")).thenReturn(Optional.of(
				new IngredientCatalogItem(2L, 2L, "칼국수", IngredientUnit.EA, 7, false)));
		when(catalog.findCatalogItemByName("우유")).thenReturn(Optional.of(
				new IngredientCatalogItem(3L, 2L, "우유", IngredientUnit.PACK, 7, false)));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));
		when(ingredientUnits.resolveUnit("두부", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(ingredientUnits.resolveUnit("칼국수", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.EA);
		when(ingredientUnits.resolveUnit("우유", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.PACK);
		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories,
				ingredientUnits, (userId, key) -> false);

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
		when(catalog.findCatalogItemByName("소고기")).thenReturn(Optional.of(
				new IngredientCatalogItem(1L, 2L, "소고기", IngredientUnit.G, 7, false)));
		when(catalog.findCatalogItemByName("모둠쌈")).thenReturn(Optional.of(
				new IngredientCatalogItem(2L, 2L, "모둠쌈", IngredientUnit.G, 5, false)));
		when(categories.getIngredientCategory(2L)).thenReturn(new IngredientCategory(2L,
				IngredientCategoryCode.ETC, "기타", null, StorageLocation.FRIDGE, 6));
		when(ingredientUnits.resolveUnit("소고기", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.G);
		when(ingredientUnits.resolveUnit("모둠쌈", IngredientCategoryCode.ETC)).thenReturn(IngredientUnit.G);
		var service = new ReceiptImageAnalysisService(reader, events, CLOCK, catalog, categories,
				ingredientUnits, (userId, key) -> false);

		var items = service.analyze(USER_ID, image).items();

		assertThat(items).extracting(item -> item.name()).containsExactly("소고기", "모둠쌈", "모둠쌈");
		assertThat(items.getFirst().amount()).isNull();
		assertThat(items.get(1).amount()).isEqualByComparingTo("600");
		assertThat(items.getLast().source().packageUnit()).isEqualTo(IngredientUnit.PACK);
		assertThat(items.getLast().amount()).isNull();
	}

	@Test
	void 읽을_수_있는_품목이_없으면_인식_실패를_반환한다() {
		var service = new ReceiptImageAnalysisService((image, timeout) -> "상호: 테스트 마트", events, CLOCK, catalog, categories, ingredientUnits, (userId, key) -> false);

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
