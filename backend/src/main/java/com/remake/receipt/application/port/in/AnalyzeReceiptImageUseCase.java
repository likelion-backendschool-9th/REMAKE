package com.remake.receipt.application.port.in;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.remake.receipt.domain.OcrReceiptHeader;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.IngredientUnitSource;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.domain.OcrReceiptItemParser.Item;

public interface AnalyzeReceiptImageUseCase {

	Result analyze(Long userId, byte[] image);

	record Result(OcrReceiptHeader header, List<ScannedItem> items) {
	}
	/** imageUrl은 맞춘 사전 재료의 이미지, 없으면 카테고리 이미지다(등록 후 냉장고에 보일 그림과 같다). */
	record ScannedItem(Item source, String name, IngredientCategoryCode categoryCode, String imageUrl,
			StorageLocation storage, LocalDate expirationDate, BigDecimal amount, IngredientUnit unit,
			IngredientUnitSource unitSource) {
	}
}
