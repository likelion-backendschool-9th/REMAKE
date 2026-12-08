package com.remake.ingredient.application.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.remake.event.application.port.in.EventTrackCommand;
import com.remake.event.application.port.in.EventTracker;
import com.remake.event.domain.EventName;
import com.remake.event.domain.Screen;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.application.port.in.RegisterCartIngredientsUseCase;
import com.remake.ingredient.application.port.in.RegisterIngredientCommand;
import com.remake.ingredient.application.port.in.RegisterIngredientUseCase;
import com.remake.ingredient.application.port.in.ResolveIngredientUnitUseCase;
import com.remake.ingredient.application.port.in.SeedIngredientsUseCase;
import com.remake.ingredient.application.port.out.LoadIngredientCatalogPort;
import com.remake.ingredient.application.port.out.LoadIngredientCategoryPort;
import com.remake.ingredient.application.port.out.SaveIngredientPort;
import com.remake.ingredient.domain.ExpiringIngredient;
import com.remake.ingredient.domain.ExpiryPolicy;
import com.remake.ingredient.domain.Ingredient;
import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientCategory;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.notification.application.port.in.CreateExpirySoonNotificationUseCase;
import com.remake.receipt.application.port.in.RecordManualIngredientExpenseUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 재료 등록. @Transactional은 호출한 쪽의 트랜잭션에 합류하므로(기본 전파 방식), 영수증 확정에서 부르면
 * 영수증 저장과 같은 트랜잭션이 되어 한 건이라도 실패하면 함께 롤백된다.
 * 도메인 규칙을 어긴 IllegalArgumentException은 INVALID_INPUT으로 바꾼다.
 */
@Service
@RequiredArgsConstructor
public class IngredientRegistrationService implements RegisterIngredientUseCase, RegisterCartIngredientsUseCase,
		SeedIngredientsUseCase {

	/** 등록 경로. SEED는 테스트 계정 냉장고 시드로, 지출을 남기지 않고 이벤트를 is_seed=true로 남긴다. */
	private enum Origin {
		DIRECT, CART, SEED
	}

	private final LoadIngredientCatalogPort loadIngredientCatalogPort;
	private final LoadIngredientCategoryPort loadIngredientCategoryPort;
	private final SaveIngredientPort saveIngredientPort;
	private final RecordManualIngredientExpenseUseCase manualExpenses;
	private final ResolveIngredientUnitUseCase resolveIngredientUnitUseCase;
	private final EventTracker eventTracker;
	private final CreateExpirySoonNotificationUseCase expirySoonNotifications;
	private final ExpirySoonTargets expirySoonTargets;
	private final Clock clock;

	@Override
	@Transactional
	public Long registerIngredient(RegisterIngredientCommand command) {
		Ingredient saved = register(command, LocalDateTime.now(clock), Origin.DIRECT,
				loadImageUrls(Collections.singletonList(command)));
		notifyExpiringSoon(List.of(saved), Origin.DIRECT);
		return saved.id();
	}

	@Override
	@Transactional
	public List<Long> registerIngredients(List<RegisterIngredientCommand> commands) {
		if (commands == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "등록할 재료가 없습니다.");
		}
		LocalDateTime registeredAt = LocalDateTime.now(clock);
		Map<String, String> imageUrls = loadImageUrls(commands);
		return registerAll(commands, registeredAt, Origin.DIRECT, imageUrls);
	}

	@Override
	@Transactional
	public List<Long> registerCartIngredients(List<RegisterIngredientCommand> commands) {
		if (commands == null || commands.stream().anyMatch(c -> c == null || c.unit() == null
				|| c.receiptItemId() != null || c.price() != null)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		LocalDateTime registeredAt = LocalDateTime.now(clock);
		Map<String, String> imageUrls = loadImageUrls(commands);
		return registerAll(commands, registeredAt, Origin.CART, imageUrls);
	}

	@Override
	@Transactional
	public List<Long> seedIngredients(List<RegisterIngredientCommand> commands) {
		if (commands == null || commands.stream().anyMatch(c -> c == null || c.receiptItemId() != null)) {
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}
		LocalDateTime registeredAt = LocalDateTime.now(clock);
		Map<String, String> imageUrls = loadImageUrls(commands);
		return registerAll(commands, registeredAt, Origin.SEED, imageUrls);
	}

	private List<Long> registerAll(List<RegisterIngredientCommand> commands, LocalDateTime registeredAt, Origin origin,
			Map<String, String> imageUrls) {
		List<Ingredient> saved = commands.stream()
				.map(command -> register(command, registeredAt, origin, imageUrls))
				.toList();
		notifyExpiringSoon(saved, origin);
		return saved.stream().map(Ingredient::id).toList();
	}

	/**
	 * 임박(D-3~D-DAY) 재료는 커밋 뒤 오늘 임박 알림을 바로 만든다(#621). 9시 배치 뒤에 넣은 재료도 그날 알림함에 나온다.
	 * 영수증 확정에서 불렸으면 영수증 트랜잭션이 커밋된 뒤에 만든다. 시드는 알림을 만들고 이벤트만 is_seed=true로 남긴다.
	 */
	private void notifyExpiringSoon(List<Ingredient> saved, Origin origin) {
		LocalDate today = LocalDate.now(clock);
		// 묶음(#614)마다 한 건, 재료 id는 묶음 대표 id로 보낸다. 이미 임박 알림이 나간 묶음에 원본이 더 들어와도 다시 만들지 않는다
		List<ExpiringIngredient> soon = expirySoonTargets.of(saved.stream()
				.filter(ingredient -> ExpiryPolicy.isExpiringSoon(ingredient.expirationDate(), today))
				.toList());
		if (!soon.isEmpty()) {
			expirySoonNotifications.notifyExpirySoonAfterCommit(soon, origin == Origin.SEED);
		}
	}

	/**
	 * 등록할 재료명(앞뒤 공백을 뗀 최종 이름)과 정확히 일치하는 사전 항목의 이미지를 한 번에 읽는다(#542).
	 * 사전에 없거나 이미지가 없는 이름은 결과에 없고, 그 재료는 이미지 스냅샷 없이(null) 저장되어 카테고리 이미지를 쓴다.
	 * 부분 일치·유사 일치는 하지 않는다. 이름이 잘못된 명령은 여기서 거르지 않고 register가 기존대로 거절한다.
	 */
	private Map<String, String> loadImageUrls(List<RegisterIngredientCommand> commands) {
		List<String> names = commands.stream()
				.filter(Objects::nonNull)
				.map(RegisterIngredientCommand::name)
				.filter(name -> name != null && !name.isBlank())
				.map(String::strip)
				.distinct()
				.toList();
		Map<String, String> imageUrls = new HashMap<>();
		for (IngredientCatalogItem item : loadIngredientCatalogPort.loadByNames(names)) {
			if (item.imageUrl() != null && !item.imageUrl().isBlank()) {
				imageUrls.put(item.name(), item.imageUrl());
			}
		}
		return imageUrls;
	}

	private Ingredient register(RegisterIngredientCommand command, LocalDateTime registeredAt, Origin origin,
			Map<String, String> imageUrls) {
		if (command == null || command.categoryCode() == null) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, "카테고리는 필수입니다.");
		}
		IngredientCategory category = loadIngredientCategoryPort.loadByCode(command.categoryCode())
				.orElseThrow(() -> new BusinessException(ErrorCode.INGREDIENT_CATEGORY_NOT_FOUND));

		LocalDate expirationDate = command.expirationDate();
		if (expirationDate == null) {
			// 소비기한을 모르면 기준일(영수증은 구매일, 없으면 오늘)에 카테고리 기본 보관 일수를 더해 추정한다.
			LocalDate baseDate = command.expirationBaseDate() != null ? command.expirationBaseDate() : registeredAt.toLocalDate();
			expirationDate = ExpiryPolicy.estimateExpirationDate(baseDate, category.defaultShelfLifeDays());
		}

		// 단위는 서버가 정한다. 호출한 기능이 정해서 넘긴 단위(영수증 PACK 예외 등)가 있으면 그대로 쓴다.
		// 사전에 없어 기본값으로 정한 단위면 화면이 보낸 단위(confirmedUnit)로 저장한다(#642). 사전 단위는 바꿀 수 없다.
		IngredientUnit unit = command.unit() != null ? command.unit()
				: resolveIngredientUnitUseCase.resolve(command.name(), command.categoryCode())
						.unitToSave(command.confirmedUnit());
		IngredientUnitConfirmation.check(command.confirmedUnit(), unit);

		try {
			Ingredient ingredient = Ingredient.register(command.userId(), category.id(), command.receiptItemId(),
					command.name(), command.storage(), expirationDate, command.amount(), unit,
					command.price(), command.name() == null ? null : imageUrls.get(command.name().strip()));
			Ingredient saved = saveIngredientPort.save(ingredient);
			// 영수증 재료는 영수증 삭제 후에도 직접 등록 지출로 취급하지 않는다. 시드 재료는 산 것이 아니라 지출이 없다.
			if (command.receiptItemId() == null && origin != Origin.SEED) {
				manualExpenses.record(saved, registeredAt);
			}
			trackAdded(saved, category, command.receiptItemId() != null, origin);
			return saved;
		} catch (IllegalArgumentException e) {
			throw new BusinessException(ErrorCode.INVALID_INPUT, e.getMessage());
		}
	}

	/**
	 * ingredient_added 이벤트. EventTracker가 커밋 뒤에 보내므로 롤백되면 나가지 않고, 실패해도 등록은 깨지지 않는다.
	 * 개인정보·자유 입력 없이 코드 값과 true/false만 넣는다. 이름은 넣지 않는다.
	 * add_source는 정의서 소문자(manual / receipt / cart). storage는 정의서대로 대문자(FRIDGE 등).
	 * duration_sec(추가 화면에 머문 시간)은 서버가 알 수 없어 보내지 않는다.
	 */
	private void trackAdded(Ingredient ingredient, IngredientCategory category, boolean fromReceipt, Origin origin) {
		boolean fromCart = origin == Origin.CART;
		eventTracker.track(EventName.INGREDIENT_ADDED, fromCart ? Screen.CART_LIST : fromReceipt ? Screen.RECEIPT_RESULT : Screen.INGREDIENT_ADD,
				Map.of("add_source", fromCart ? "cart" : fromReceipt ? "receipt" : "manual",
						"category_code", category.code().name(),
						"storage", ingredient.storage().name(),
						"has_price", ingredient.price() != null),
				origin == Origin.SEED ? EventTrackCommand.ofSeed(ingredient.userId())
						: EventTrackCommand.ofUser(ingredient.userId()));
	}
}
