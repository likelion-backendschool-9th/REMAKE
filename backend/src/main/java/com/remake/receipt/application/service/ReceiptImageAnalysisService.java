package com.remake.receipt.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.GetIngredientCatalogUseCase;
import com.remake.ingredient.application.port.in.GetIngredientCategoriesUseCase;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientUnitSource;
import com.remake.receipt.application.port.in.AnalyzeReceiptImageUseCase;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.Volume;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase.VolumeScope;
import com.remake.receipt.application.port.out.FindDuplicateReceiptPort;
import com.remake.receipt.application.port.out.ReadReceiptTextPort;
import com.remake.receipt.application.port.out.ReadReceiptTextPort.ClassifiedFood;
import com.remake.receipt.domain.OcrReceiptHeader;
import com.remake.receipt.domain.OcrReceiptItemParser;
import com.remake.receipt.domain.OcrReceiptItemParser.Item;
import com.remake.receipt.domain.ReceiptIngredientAliases;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ReceiptImageAnalysisService implements AnalyzeReceiptImageUseCase {

	private static final Duration OCR_TIMEOUT = Duration.ofSeconds(30);
	// 식품명이 용도를 꾸미더라도 판매품 자체가 명백한 도구·생활용품인 경우를 제외한다.
	// 도구명 뒤의 크기·포장 옵션(대형, 2P 등)이 있어도 같은 비식품으로 본다.
	private static final Pattern NON_FOOD_PRODUCT = Pattern.compile(
			"(?:세제|세정제|섬유유연제|비누|샴푸|바디워시|수세미|세척솔|면봉|국자|계량컵|볶음스푼|조리스푼|"
					+ "깎는칼|절단기|(?:물빼기|성형|베이킹)틀|보관(?:용기|트레이)|모형|사료|(?:반려견|반려묘)간식)"
					+ "(?:(?:\\([^()]*\\))|대형|특대|중형|소형|[0-9]+[pP]|[0-9]+(?:개입|입|개|매|ml|g))*$",
			Pattern.CASE_INSENSITIVE);
	private final ReadReceiptTextPort receiptText;
	private final EventTracker eventTracker;
	private final Clock clock;
	private final GetIngredientCatalogUseCase catalog;
	private final GetIngredientCategoriesUseCase categories;
	private final FindDuplicateReceiptPort duplicateReceipts;
	private final OcrReceiptItemParser itemParser = new OcrReceiptItemParser();

	@Override
	public Result analyze(Long userId, byte[] image) {
		long started = System.nanoTime();
		Scan scan;
		try {
			scan = readReceipt(userId, image, started);
		}
		catch (BusinessException e) {
			eventTracker.track(EventName.RECEIPT_SCAN_FAILED, Screen.RECEIPT_SCAN,
					Map.of("error_code", e.getErrorCode().name(), "duration_ms", elapsedMillis(started)),
					EventTrackCommand.ofUser(userId));
			throw e;
		}
		eventTracker.track(EventName.RECEIPT_SCAN_SUCCEEDED, Screen.RECEIPT_SCAN,
				Map.of("item_count", scan.candidateCount(), "food_item_count", scan.result().items().size(),
						"duration_ms", elapsedMillis(started)),
				EventTrackCommand.ofUser(userId));
		return scan.result();
	}

	private Scan readReceipt(Long userId, byte[] image, long started) {
		String text = receiptText.read(image, OCR_TIMEOUT);
		var header = OcrReceiptHeader.parse(text);
		checkPurchasedOn(header);
		var candidates = itemParser.parse(text);
		if (candidates.isEmpty()) {
			throw new BusinessException(ErrorCode.RECEIPT_NOT_RECOGNIZED);
		}
		var foodItems = matchFood(candidates, header, started);
		if (foodItems.isEmpty()) {
			throw new BusinessException(ErrorCode.RECEIPT_NO_FOOD_ITEMS);
		}
		var key = new FindDuplicateReceiptPort.Key(header.storeName(), header.purchasedOn(), header.purchasedTime(),
				header.receiptNumber(), foodItems.stream().map(ScannedItem::name).toList());
		if (key.hasRequiredFields() && duplicateReceipts.exists(userId, key)) {
			throw new BusinessException(ErrorCode.RECEIPT_DUPLICATE);
		}
		return new Scan(new Result(header, List.copyOf(foodItems)), candidates.size());
	}

	private void checkPurchasedOn(OcrReceiptHeader header) {
		if (header.purchasedOn() != null && header.purchasedOn().isBefore(LocalDate.now(clock).minusMonths(6))) {
			throw new BusinessException(ErrorCode.RECEIPT_TOO_OLD);
		}
	}

	private List<ScannedItem> matchFood(List<Item> items, OcrReceiptHeader header, long started) {
		var candidatesByItem = items.stream().map(ReceiptImageAnalysisService::catalogCandidates).toList();
		var lookupNames = candidatesByItem.stream().flatMap(List::stream).distinct().toList();
		var catalogEntriesByName = catalog.getCatalogItemsByNames(lookupNames).stream()
				.collect(Collectors.toMap(IngredientCatalogItem::name, Function.identity()));
		var matched = new HashMap<Integer, IngredientCatalogItem>();
		var unmatched = new ArrayList<Integer>();
		for (int index = 0; index < items.size(); index++) {
			var entry = candidatesByItem.get(index).stream()
					.filter(catalogEntriesByName::containsKey).map(catalogEntriesByName::get).findFirst();
			if (entry.isPresent()) {
				matched.put(index, entry.get());
			} else {
				unmatched.add(index);
			}
		}
		if (!unmatched.isEmpty()) {
			try {
				Duration remaining = OCR_TIMEOUT.minusNanos(System.nanoTime() - started);
				if (remaining.isNegative() || remaining.isZero()) {
					throw new BusinessException(ErrorCode.OCR_TIMEOUT);
				}
				var names = unmatched.stream().map(index -> items.get(index).name()).toList();
				var suggestions = receiptText.classifyUnmatched(names, remaining);
				var catalogNames = suggestions.isEmpty() ? List.<String>of() : catalog.getCatalogNames();
				for (int position = 0; position < unmatched.size(); position++) {
					var suggestion = suggestions.get(position);
					if (suggestion != null) {
						int index = unmatched.get(position);
						findClassifiedCatalogItem(items.get(index).name(), suggestion, catalogNames)
								.ifPresent(entry -> matched.put(index, entry));
					}
				}
			} catch (BusinessException failure) {
				if (matched.isEmpty() || (failure.getErrorCode() != ErrorCode.OCR_TIMEOUT
						&& failure.getErrorCode() != ErrorCode.OCR_UPSTREAM_ERROR)) {
					throw failure;
				}
			}
		}
		var foodItems = new ArrayList<ScannedItem>();
		for (int index = 0; index < items.size(); index++) {
			var entry = matched.get(index);
			if (entry != null) {
				foodItems.add(toScannedItem(items.get(index), entry, header));
			}
		}
		return foodItems;
	}

	private Optional<IngredientCatalogItem> findClassifiedCatalogItem(String productName, ClassifiedFood suggestion,
			List<String> catalogNames) {
		if (NON_FOOD_PRODUCT.matcher(compactName(productName)).find()) {
			return Optional.empty();
		}
		return findSuggestedCatalogItem(productName, suggestion.name(), catalogNames)
				.or(() -> findSuggestedCatalogItem(productName, suggestion.baseName(), catalogNames));
	}

	private Optional<IngredientCatalogItem> findSuggestedCatalogItem(String productName, String suggestedName,
			List<String> catalogNames) {
		if (suggestedName == null) {
			return Optional.empty();
		}
		String compactSuggestion = compactName(suggestedName);
		boolean hasSourceEvidence = compactSuggestion.length() > 1
				? Pattern.compile(Pattern.quote(compactSuggestion) + "(?![\\p{P}\\p{S}]*(?:향|맛|모양|용))")
						.matcher(compactName(productName)).find()
				: List.of(productName.split("[^\\p{L}]+")).contains(compactSuggestion);
		if (!hasSourceEvidence) {
			return Optional.empty();
		}
		String preferred = preferSpecificName(productName, suggestedName, catalogNames);
		var exact = catalog.findCatalogItemByName(preferred);
		if (exact.isPresent()) {
			return exact;
		}
		String alias = ReceiptIngredientAliases.resolve(suggestedName);
		if (alias != null) {
			return catalog.findCatalogItemByName(alias);
		}

		// 상품명에서 확인한 세부 식품명 안의 사전 기준명으로 되돌린다.
		String best = null;
		int bestLength = 0;
		boolean ambiguous = false;
		for (String candidate : catalogNames) {
			String compact = compactName(candidate);
			if (compact.length() < 2 || !compactSuggestion.endsWith(compact)) {
				continue;
			}
			if (compact.length() > bestLength) {
				best = candidate;
				bestLength = compact.length();
				ambiguous = false;
			} else if (compact.length() == bestLength) {
				ambiguous = true;
			}
		}
		return best == null || ambiguous ? Optional.empty() : catalog.findCatalogItemByName(best);
	}

	private static String compactName(String name) {
		return name.replaceAll("\\s+", "");
	}

	private String preferSpecificName(String productName, String suggestedName, List<String> catalogNames) {
		String compactProduct = compactName(productName);
		String compactSuggestion = compactName(suggestedName);
		String best = suggestedName;
		int bestLength = compactSuggestion.length();
		boolean ambiguous = false;
		for (String candidate : catalogNames) {
			String compactCandidate = compactName(candidate);
			int length = compactCandidate.length();
			if (length <= compactSuggestion.length() || !compactCandidate.endsWith(compactSuggestion)
					|| !compactProduct.contains(compactCandidate)) {
				continue;
			}
			if (length > bestLength) {
				best = candidate;
				bestLength = length;
				ambiguous = false;
			} else if (length == bestLength) {
				ambiguous = true;
			}
		}
		return ambiguous ? suggestedName : best;
	}

	private static List<String> catalogCandidates(Item item) {
		String name = item.name();
		String baseName = item.nameWithoutPackageVolume();
		var names = new ArrayList<String>(3);
		names.add(name.strip());
		if (!baseName.equals(name)) {
			names.add(baseName.strip());
		}
		String alias = ReceiptIngredientAliases.resolve(baseName);
		if (alias != null) {
			names.add(alias);
		}
		return names;
	}

	private ScannedItem toScannedItem(Item item, IngredientCatalogItem entry, OcrReceiptHeader header) {
		var category = categories.getIngredientCategory(entry.categoryId());
		// 구매일을 못 읽어도 소비기한은 추정한다. 구매일 자체는 비워 두어 등록 전에 입력받는다.
		var baseDate = header.purchasedOn() == null ? LocalDate.now(clock) : header.purchasedOn();
		var expirationDate = baseDate.plusDays(category.defaultShelfLifeDays());
		// 이미 이름이 일치한 사전 행이므로 단위 조회를 다시 하지 않는다.
		var unit = entry.unit();
		var parsedVolume = item.volume();
		var volume = parsedVolume == null ? null : new Volume(parsedVolume.amount(), parsedVolume.unit(),
				VolumeScope.valueOf(parsedVolume.scope().name()));
		var quantity = ReceiptQuantity.calculate(unit, item.purchaseQuantity(), volume,
				item.packageUnit() != null, item.unitsPerPackage());
		var amount = ReceiptQuantity.isValid(quantity) ? quantity.stripTrailingZeros() : null;
		var imageUrl = entry.imageUrl() == null || entry.imageUrl().isBlank() ? category.imageUrl() : entry.imageUrl();
		return new ScannedItem(item, entry.name(), category.code(), imageUrl, category.defaultStorage(),
				expirationDate, amount, unit, IngredientUnitSource.CATALOG);
	}

	private record Scan(Result result, int candidateCount) {
	}

	private static long elapsedMillis(long started) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
	}
}
