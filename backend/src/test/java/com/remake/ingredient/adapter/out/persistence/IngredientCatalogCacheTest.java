package com.remake.ingredient.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;

import com.remake.ingredient.domain.IngredientCatalogItem;
import com.remake.ingredient.domain.IngredientUnit;

// 재료 사전 캐시(#620): 한 번만 읽고, 조회 방식별 결과가 DB 조회와 같은 규칙을 따른다.
class IngredientCatalogCacheTest {

	private static final IngredientCatalogItem GREEN_ONION = item(1L, 10L, "대파", IngredientUnit.BUNCH);
	private static final IngredientCatalogItem ONION = item(2L, 10L, "양파", IngredientUnit.EA);
	private static final IngredientCatalogItem MILK = item(3L, 20L, "우유", IngredientUnit.PACK);

	private final IngredientCatalogCache cache = new IngredientCatalogCache();
	private final AtomicInteger loads = new AtomicInteger();
	private final Supplier<List<IngredientCatalogItem>> loader = () -> {
		loads.incrementAndGet();
		return List.of(GREEN_ONION, ONION, MILK);
	};

	@Test
	void 처음_한_번만_읽고_이후에는_같은_값을_돌려준다() {
		IngredientCatalogCache.Snapshot first = cache.get(loader);
		IngredientCatalogCache.Snapshot second = cache.get(loader);

		assertThat(second).isSameAs(first);
		assertThat(loads).hasValue(1);
	}

	@Test
	void 비우면_다음_조회에서_다시_읽는다() {
		cache.get(loader);
		cache.clear();
		cache.get(loader);

		assertThat(loads).hasValue(2);
	}

	@Test
	void 동시에_처음_불려도_한_번만_읽는다() throws Exception {
		int threads = 8;
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		try {
			List<Future<IngredientCatalogCache.Snapshot>> results = new ArrayList<>();
			for (int i = 0; i < threads; i++) {
				results.add(pool.submit(() -> {
					start.await();
					return cache.get(loader);
				}));
			}
			start.countDown();
			IngredientCatalogCache.Snapshot first = results.get(0).get(5, TimeUnit.SECONDS);
			for (Future<IngredientCatalogCache.Snapshot> result : results) {
				assertThat(result.get(5, TimeUnit.SECONDS)).isSameAs(first);
			}
		} finally {
			pool.shutdownNow();
		}
		assertThat(loads).hasValue(1);
	}

	@Test
	void 이름_목록은_읽은_순서_그대로다() {
		assertThat(cache.get(loader).names()).containsExactly("대파", "양파", "우유");
	}

	@Test
	void 이름은_정확히_일치할_때만_찾는다() {
		IngredientCatalogCache.Snapshot catalog = cache.get(loader);

		assertThat(catalog.byName("양파")).contains(ONION);
		assertThat(catalog.byName("양파 ")).isEmpty();
		assertThat(catalog.byName("파")).isEmpty();
		assertThat(catalog.byName(null)).isEmpty();
	}

	@Test
	void id와_이름_목록은_없는_값을_빼고_같은_값은_한_번만_돌려준다() {
		IngredientCatalogCache.Snapshot catalog = cache.get(loader);

		assertThat(catalog.byIds(Arrays.asList(3L, -1L, 3L, null, 1L))).containsExactly(MILK, GREEN_ONION);
		assertThat(catalog.byNames(Arrays.asList("우유", "없는재료", "우유", null))).containsExactly(MILK);
		assertThat(catalog.byIds(List.of())).isEmpty();
	}

	@Test
	void 카테고리별_목록은_그_카테고리_항목만_돌려준다() {
		IngredientCatalogCache.Snapshot catalog = cache.get(loader);

		assertThat(catalog.byCategoryId(10L)).containsExactly(GREEN_ONION, ONION);
		assertThat(catalog.byCategoryId(99L)).isEmpty();
		assertThat(catalog.byCategoryId(null)).isEmpty();
	}

	private static IngredientCatalogItem item(Long id, Long categoryId, String name, IngredientUnit unit) {
		return new IngredientCatalogItem(id, categoryId, name, unit, null, false);
	}
}
