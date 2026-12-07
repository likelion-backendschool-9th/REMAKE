package com.remake.ingredient.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 냉장고 재료의 도메인 규칙. Spring·JPA 어노테이션을 붙이지 않는다.
 * 규칙을 어기면 IllegalArgumentException을 던지고, Service가 BusinessException(INVALID_INPUT)으로 바꾼다.
 * 현재 시각은 읽지 않는다. 필요한 날짜는 인수로 받는다.
 */
public class Ingredient {

	public static final int NAME_MAX_LENGTH = 50;
	/** numeric(10,3): 정수 7자리, 소수 3자리 */
	public static final int AMOUNT_MAX_INTEGER_DIGITS = 7;
	public static final int AMOUNT_MAX_SCALE = 3;

	private final Long id;
	private final Long userId;
	private final Long receiptItemId;

	private Long categoryId;
	private String name;
	private IngredientUnit unit;
	private StorageLocation storage;
	private LocalDate expirationDate;
	private BigDecimal amount;
	private BigDecimal initialAmount;
	private Long price;
	// 등록 또는 이름 수정 때 선택한 사전 이미지. null이면 카테고리 이미지를 쓴다.
	private String imageUrl;

	private Ingredient(Long id, Long userId, Long categoryId, Long receiptItemId, String name, StorageLocation storage,
			LocalDate expirationDate, BigDecimal amount, BigDecimal initialAmount, IngredientUnit unit,
			Long price, String imageUrl) {
		this.id = id;
		this.userId = userId;
		this.categoryId = categoryId;
		this.receiptItemId = receiptItemId;
		this.name = name;
		this.storage = storage;
		this.expirationDate = expirationDate;
		this.amount = amount;
		this.initialAmount = initialAmount;
		this.unit = unit;
		this.price = price;
		this.imageUrl = imageUrl;
	}

	/**
	 * 새 재료를 등록한다. 남은 양과 처음 양은 같다.
	 */
	public static Ingredient register(Long userId, Long categoryId, Long receiptItemId, String name,
			StorageLocation storage, LocalDate expirationDate, BigDecimal amount, IngredientUnit unit,
			Long price) {
		return register(userId, categoryId, receiptItemId, name, storage, expirationDate, amount, unit, price, null);
	}

	/** imageUrl은 등록 시점에 사전에서 찾은 이미지 스냅샷이다. 없으면 null(카테고리 이미지). */
	public static Ingredient register(Long userId, Long categoryId, Long receiptItemId, String name,
			StorageLocation storage, LocalDate expirationDate, BigDecimal amount, IngredientUnit unit,
			Long price, String imageUrl) {
		requireNonNull(userId, "사용자");
		requireNonNull(categoryId, "카테고리");
		requireNonNull(storage, "보관 위치");
		requireNonNull(expirationDate, "소비기한");
		requireNonNull(unit, "단위");
		String normalizedName = normalizeName(name);
		validateAmount(amount);
		validatePrice(price);
		return new Ingredient(null, userId, categoryId, receiptItemId, normalizedName, storage, expirationDate,
				amount, amount, unit, price, imageUrl == null || imageUrl.isBlank() ? null : imageUrl);
	}

	/** 저장된 값으로 되살린다. 저장소 어댑터만 쓴다. 이미 저장된 값이라 규칙을 다시 확인하지 않는다. */
	public static Ingredient restore(Long id, Long userId, Long categoryId, Long receiptItemId, String name,
			StorageLocation storage, LocalDate expirationDate, BigDecimal amount, BigDecimal initialAmount,
			IngredientUnit unit, Long price, String imageUrl) {
		return new Ingredient(id, userId, categoryId, receiptItemId, name, storage, expirationDate,
				amount, initialAmount, unit, price, imageUrl);
	}

	public void changeName(String newName) {
		this.name = normalizeName(newName);
	}

	/**
	 * 단위를 바꾼다. 재료명이나 카테고리를 바꿨을 때 서버가 다시 정한 단위를 넣는다. 사용자가 직접 고르는 값이 아니다.
	 * 수량 숫자는 그대로 두므로 단위만 바뀐다(대파 1단 → 양파 1개).
	 */
	public void changeUnit(IngredientUnit newUnit) {
		requireNonNull(newUnit, "단위");
		this.unit = newUnit;
	}

	public void changeCategory(Long newCategoryId) {
		requireNonNull(newCategoryId, "카테고리");
		this.categoryId = newCategoryId;
	}

	/**
	 * 수량을 고친다. 입력을 잘못 넣은 것을 바로잡는 용도라 남은 양과 처음 양을 함께 바꾼다.
	 * 이미 쓰거나 버린 기록이 있는지는 기록 테이블을 봐야 알 수 있어서 Service가 먼저 확인한다
	 * (기록이 있으면 처음 양을 바꾸면 안 되므로 이 메서드를 부르지 않는다).
	 */
	public void changeAmount(BigDecimal newAmount) {
		validateAmount(newAmount);
		this.amount = newAmount;
		this.initialAmount = newAmount;
	}

	/**
	 * 사용·폐기 기록이 있는 재료의 남은 양만 줄인다(#609). 처음 등록량은 그대로라 사용·폐기 기록 합이 처음 등록량을 넘지 않는다.
	 * 지금 남은 양보다 크면 IllegalArgumentException이다(늘리는 보정은 하지 않는다). 0 이하·소수 셋째 자리 초과도 같다.
	 */
	public void reduceRemaining(BigDecimal newAmount) {
		validateAmount(newAmount);
		if (newAmount.compareTo(amount) > 0) {
			throw new IllegalArgumentException("남은 양은 지금보다 줄이는 것만 할 수 있습니다.");
		}
		this.amount = newAmount;
	}

	/**
	 * 재료를 쓰거나 버려서 남은 양을 뺀다. 남은 양이 0이 되면 호출한 쪽이 재료 행을 지운다(isEmpty).
	 * 남은 양보다 많으면 InsufficientAmountException을 던지고, 그 밖의 잘못된 수량(0 이하, 소수 셋째 자리 초과)은
	 * IllegalArgumentException이다.
	 */
	public void consume(BigDecimal consumedAmount) {
		validateAmount(consumedAmount);
		if (consumedAmount.compareTo(amount) > 0) {
			throw new InsufficientAmountException(amount);
		}
		this.amount = amount.subtract(consumedAmount);
	}

	/**
	 * 뺄 양의 형식(0보다 크고 소수 셋째 자리까지, 정수 7자리까지)만 확인한다. 여러 원본에 나눠 빼기 전에 한 번 확인할 때 쓴다(#614).
	 * 어기면 IllegalArgumentException이다.
	 */
	public static void requireValidAmount(BigDecimal amount) {
		validateAmount(amount);
	}

	/** 남은 양이 0이면 다 쓴 것이라 재료 행을 지운다 */
	public boolean isEmpty() {
		return amount.signum() == 0;
	}

	/**
	 * 버린 양에 해당하는 금액(원). 가격 × 버린 양 ÷ 처음 양을 원 단위로 반올림한다. 가격이 없으면 null이다.
	 * 처음 양 기준이라 여러 번에 나눠 버려도 합이 가격을 넘지 않는다(반올림 오차는 있을 수 있다).
	 */
	public Long proportionalCost(BigDecimal consumedAmount) {
		if (price == null) {
			return null;
		}
		return BigDecimal.valueOf(price).multiply(consumedAmount)
				.divide(initialAmount, 0, java.math.RoundingMode.HALF_UP).longValueExact();
	}

	/** 소비기한을 사용자가 직접 고친다. */
	public void changeExpirationDate(LocalDate newExpirationDate) {
		requireNonNull(newExpirationDate, "소비기한");
		this.expirationDate = newExpirationDate;
	}

	public void changeStorage(StorageLocation newStorage) {
		requireNonNull(newStorage, "보관 위치");
		this.storage = newStorage;
	}

	/** 가격을 고친다. null이면 가격을 지운다. */
	public void changePrice(Long newPrice) {
		validatePrice(newPrice);
		this.price = newPrice;
	}

	private static String normalizeName(String name) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("재료 이름은 비워 둘 수 없습니다.");
		}
		String trimmed = name.strip();
		if (trimmed.length() > NAME_MAX_LENGTH) {
			throw new IllegalArgumentException("재료 이름은 " + NAME_MAX_LENGTH + "자 이내여야 합니다.");
		}
		return trimmed;
	}

	/** 0보다 크고, 소수 셋째 자리까지, 정수 7자리까지(DB의 numeric(10,3)에 들어가는 범위) */
	private static void validateAmount(BigDecimal amount) {
		if (amount == null || amount.signum() <= 0) {
			throw new IllegalArgumentException("수량은 0보다 커야 합니다.");
		}
		BigDecimal stripped = amount.stripTrailingZeros();
		if (stripped.scale() > AMOUNT_MAX_SCALE) {
			throw new IllegalArgumentException("수량은 소수 셋째 자리까지 입력할 수 있습니다.");
		}
		if (stripped.precision() - stripped.scale() > AMOUNT_MAX_INTEGER_DIGITS) {
			throw new IllegalArgumentException("수량이 너무 큽니다.");
		}
	}

	private static void validatePrice(Long price) {
		if (price != null && price < 0) {
			throw new IllegalArgumentException("가격은 0원 이상이어야 합니다.");
		}
	}

	private static void requireNonNull(Object value, String label) {
		if (value == null) {
			throw new IllegalArgumentException(label + "은(는) 필수입니다.");
		}
	}

	public Long id() {
		return id;
	}

	public Long userId() {
		return userId;
	}

	public Long categoryId() {
		return categoryId;
	}

	public Long receiptItemId() {
		return receiptItemId;
	}

	public String name() {
		return name;
	}

	public StorageLocation storage() {
		return storage;
	}

	public LocalDate expirationDate() {
		return expirationDate;
	}

	public BigDecimal amount() {
		return amount;
	}

	public BigDecimal initialAmount() {
		return initialAmount;
	}

	public IngredientUnit unit() {
		return unit;
	}

	public Long price() {
		return price;
	}

	/** 저장된 이미지 주소를 변경한다. null이거나 공백이면 개별 이미지 주소를 지운다. */
	public void changeImageUrl(String imageUrl) {
		this.imageUrl = imageUrl == null || imageUrl.isBlank() ? null : imageUrl;
	}

	public String imageUrl() {
		return imageUrl;
	}

}
