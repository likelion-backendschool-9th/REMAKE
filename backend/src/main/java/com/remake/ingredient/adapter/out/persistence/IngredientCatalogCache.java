package com.remake.ingredient.adapter.out.persistence;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.remake.ingredient.domain.IngredientCatalogItem;

/**
 * 재료 사전 전체를 서버 메모리에 한 번 읽어 두는 캐시(#620).
 * 사전은 마이그레이션으로만 바뀌는 기준 데이터라 만료 시간이 없다. 배포로 서버가 다시 뜨면 처음 쓸 때 새로 읽는다.
 * 서버 메모리만 쓴다({@code AccountBanStatusCache}와 같음). 운영은 서버 1대이고, 블루·그린 전환 중에는 슬롯마다 따로 둔다.
 */
@Component
public class IngredientCatalogCache {

	private volatile Snapshot snapshot;

	/** 캐시한 사전. 없으면 {@code loader}로 전체를 읽어 채운다. 동시에 처음 불려도 한 번만 읽는다. */
	Snapshot get(Supplier<List<IngredientCatalogItem>> loader) {
		Snapshot current = snapshot;
		if (current != null) {
			return current;
		}
		synchronized (this) {
			if (snapshot == null) {
				snapshot = new Snapshot(loader.get());
			}
			return snapshot;
		}
	}

	/** 다음 조회에서 사전을 다시 읽는다. 사전을 직접 바꾸는 통합 테스트용이고, 운영 코드는 부르지 않는다. */
	public void clear() {
		synchronized (this) {
			snapshot = null;
		}
	}

	/** 사전 전체를 조회 방식별로 바꿀 수 없게 묶어 둔 것. */
	static final class Snapshot {

		private final List<String> names;
		private final Map<Long, IngredientCatalogItem> byId;
		private final Map<String, IngredientCatalogItem> byName;
		private final Map<Long, List<IngredientCatalogItem>> byCategoryId;

		/** {@code items}는 DB의 이름 순서(정렬 규칙 포함) 그대로 받는다. 이름 목록이 그 순서를 따른다. */
		Snapshot(List<IngredientCatalogItem> items) {
			this.names = items.stream().map(IngredientCatalogItem::name).toList();
			this.byId = Map.copyOf(index(items, IngredientCatalogItem::id));
			this.byName = Map.copyOf(index(items, IngredientCatalogItem::name));
			this.byCategoryId = Map.copyOf(items.stream().collect(Collectors.groupingBy(
					IngredientCatalogItem::categoryId,
					Collectors.collectingAndThen(Collectors.toList(), List::copyOf))));
		}

		List<String> names() {
			return names;
		}

		/** 없는 id는 빼고, 같은 id는 한 번만 넣는다. */
		List<IngredientCatalogItem> byIds(Collection<Long> ids) {
			return pick(ids, byId);
		}

		Optional<IngredientCatalogItem> byName(String name) {
			return Optional.ofNullable(name == null ? null : byName.get(name));
		}

		/** 없는 이름은 빼고, 같은 이름은 한 번만 넣는다. */
		List<IngredientCatalogItem> byNames(Collection<String> names) {
			return pick(names, byName);
		}

		List<IngredientCatalogItem> byCategoryId(Long categoryId) {
			return categoryId == null ? List.of() : byCategoryId.getOrDefault(categoryId, List.of());
		}

		private static <K> Map<K, IngredientCatalogItem> index(List<IngredientCatalogItem> items,
				Function<IngredientCatalogItem, K> key) {
			Map<K, IngredientCatalogItem> result = new LinkedHashMap<>();
			for (IngredientCatalogItem item : items) {
				result.put(key.apply(item), item);
			}
			return result;
		}

		private static <K> List<IngredientCatalogItem> pick(Collection<K> keys, Map<K, IngredientCatalogItem> index) {
			return new LinkedHashSet<>(keys).stream()
					.filter(key -> key != null)
					.map(index::get)
					.filter(item -> item != null)
					.toList();
		}
	}
}
