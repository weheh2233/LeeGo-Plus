package com.leego.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.config.ProductRecallExecutorConfig;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductPriceStats;
import com.leego.mapper.ProductMapper;
import com.leego.service.EsService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;
import static org.mockito.ArgumentMatchers.any;

class ProductCandidateSearchServiceImplTest {

    @Test
    void shortChineseProductPhraseDoesNotForceUnrelatedCandidatesToFillThePage() {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        EsService esService = mock(EsService.class);
        when(esService.query("折叠自行车", 20)).thenReturn(List.of(
                new ProductKeywordHit(7L, 1.0), new ProductKeywordHit(8L, 0.9)));
        when(productMapper.selectBatchIds(List.of(7L, 8L))).thenReturn(List.of(
                product(7L, "折叠手机支架"), product(8L, "可折叠小桌")));
        ProductCandidateSearchServiceImpl service = new ProductCandidateSearchServiceImpl(
                productMapper, priceMapper, null, null, new ObjectMapper(), esService);
        ReflectionTestUtils.setField(service, "retrievalMode", "keyword");

        assertEquals(List.of(), service.rankCandidateProductIds("折叠自行车", null, 3, "coverage-test"));
        verify(priceMapper, never()).selectAvailableStatsByProductIds(anyList(), anyBoolean());
    }

    @Test
    void disabledParallelRecallRunsBothBranchesInOrder() {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        EsService esService = mock(EsService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        when(esService.query("耳机", 20)).thenReturn(List.of(new ProductKeywordHit(7L, 1.0)));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(productMapper.selectBatchIds(List.of(7L))).thenReturn(List.of(product(7L, "耳机")));
        when(priceMapper.selectAvailableStatsByProductIds(List.of(7L), false))
                .thenReturn(List.of(stats(7L, null, 1)));

        ProductCandidateSearchServiceImpl service = new ProductCandidateSearchServiceImpl(
                productMapper, priceMapper, vectorStore, null, new ObjectMapper(),
                esService, task -> { throw new AssertionError("parallel executor should not be used"); });
        ReflectionTestUtils.setField(service, "retrievalMode", "hybrid");
        ReflectionTestUtils.setField(service, "parallelRecallEnabled", false);

        assertEquals(List.of(7L), service.rankCandidateProductIds("耳机", null, 1, "serial-test"));
        var calls = inOrder(esService, vectorStore);
        calls.verify(esService).query("耳机", 20);
        calls.verify(vectorStore).similaritySearch(any(SearchRequest.class));
    }

    @Test
    void rejectedParallelRecallFallsBackToKeywordBeforeVector() {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        EsService esService = mock(EsService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        when(esService.query("耳机", 20)).thenReturn(List.of(new ProductKeywordHit(7L, 1.0)));
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(productMapper.selectBatchIds(List.of(7L))).thenReturn(List.of(product(7L, "耳机")));
        when(priceMapper.selectAvailableStatsByProductIds(List.of(7L), false))
                .thenReturn(List.of(stats(7L, null, 1)));

        ProductCandidateSearchServiceImpl service = new ProductCandidateSearchServiceImpl(
                productMapper, priceMapper, vectorStore, null, new ObjectMapper(),
                esService, task -> { throw new RejectedExecutionException("pool full"); });
        ReflectionTestUtils.setField(service, "retrievalMode", "hybrid");
        ReflectionTestUtils.setField(service, "parallelRecallEnabled", true);

        assertEquals(List.of(7L), service.rankCandidateProductIds("耳机", null, 1, "fallback-test"));
        var calls = inOrder(esService, vectorStore);
        calls.verify(esService).query("耳机", 20);
        calls.verify(vectorStore).similaritySearch(any(SearchRequest.class));
    }

    @Test
    void uncachedHybridRecallRunsKeywordAndVectorBranchesConcurrently() throws Exception {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        EsService esService = mock(EsService.class);
        VectorStore vectorStore = mock(VectorStore.class);
        CountDownLatch keywordStarted = new CountDownLatch(1);
        CountDownLatch vectorStarted = new CountDownLatch(1);
        when(esService.query("耳机", 20)).thenAnswer(invocation -> {
            keywordStarted.countDown();
            assertTrue(vectorStarted.await(2, TimeUnit.SECONDS));
            return List.of(new ProductKeywordHit(7L, 1.0));
        });
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenAnswer(invocation -> {
            vectorStarted.countDown();
            assertTrue(keywordStarted.await(2, TimeUnit.SECONDS));
            return List.of();
        });
        when(productMapper.selectBatchIds(List.of(7L)))
                .thenReturn(List.of(product(7L, "耳机")));
        when(priceMapper.selectAvailableStatsByProductIds(List.of(7L), false))
                .thenReturn(List.of(stats(7L, null, 1)));

        ThreadPoolTaskExecutor executor = new ProductRecallExecutorConfig().productRecallExecutor();
        executor.initialize();
        try {
            ProductCandidateSearchServiceImpl service = new ProductCandidateSearchServiceImpl(
                    productMapper, priceMapper, vectorStore, null, new ObjectMapper(),
                    esService, executor);
            ReflectionTestUtils.setField(service, "retrievalMode", "hybrid");
            ReflectionTestUtils.setField(service, "parallelRecallEnabled", true);

            assertEquals(List.of(7L), service.rankCandidateProductIds("耳机", null, 1, "parallel-test"));
            verify(esService).query("耳机", 20);
            verify(vectorStore).similaritySearch(any(SearchRequest.class));
        } finally {
            executor.shutdown();
        }
    }

    @Test
    void normalizesQueryUsingTheExistingSearchRules() {
        ProductCandidateSearchServiceImpl service = service(mock(ProductMapper.class),
                mock(PlatformPriceMapper.class));

        assertEquals("主动降噪耳机", service.normalizeQuery("  降噪耳机!!! "));
        assertEquals("跑鞋", service.normalizeQuery("跑步鞋"));
        assertEquals("", service.normalizeQuery("   "));
    }

    @Test
    void hydratingCandidatesDoesNotIncrementProductSearchCounts() {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        Product first = product(7L, "测试耳机");
        Product second = product(8L, "另一款耳机");
        when(productMapper.selectBatchIds(List.of(8L, 7L))).thenReturn(List.of(first, second));
        PlatformPrice lower = price(8L, 100);
        PlatformPrice higher = price(8L, 120);
        higher.setPlatformId(2);
        when(priceMapper.selectAvailableByProductIds(List.of(8L, 7L)))
                .thenReturn(List.of(lower, higher));

        ProductCandidateSearchServiceImpl service = service(productMapper, priceMapper);

        var results = service.hydrateProducts(List.of(8L, 7L), 110.0, "test");
        assertEquals(List.of(8L, 7L), results.stream().map(result -> result.productId()).toList());
        assertEquals(List.of(100.0, 120.0),
                results.get(0).platforms().stream().map(platform -> platform.price()).toList());
        assertEquals("预算内选择", results.get(0).tag());
        assertTrue(results.get(1).platforms().isEmpty());
        assertTrue(service.hydrateProducts(List.of(), null, "test").isEmpty());
        verify(priceMapper, times(1)).selectAvailableByProductIds(List.of(8L, 7L));
        verify(priceMapper, never()).selectByProductId(8L);
        verify(productMapper, never()).batchIncrementSearchCount(anyList());
    }

    @Test
    void rankingUsesOnePriceAggregateAndPreservesBudgetOrdering() {
        ProductMapper productMapper = mock(ProductMapper.class);
        PlatformPriceMapper priceMapper = mock(PlatformPriceMapper.class);
        EsService esService = mock(EsService.class);
        when(esService.query("耳机", 20)).thenReturn(List.of(
                new ProductKeywordHit(7L, 1.0), new ProductKeywordHit(8L, 0.9)));
        when(productMapper.selectBatchIds(List.of(7L, 8L)))
                .thenReturn(List.of(product(7L, "耳机 A"), product(8L, "耳机 B")));
        when(priceMapper.selectAvailableStatsByProductIds(List.of(7L, 8L), true))
                .thenReturn(List.of(stats(7L, 100.0, 1), stats(8L, 200.0, 2)));
        when(priceMapper.selectAvailableStatsByProductIds(List.of(7L, 8L), false))
                .thenReturn(List.of(stats(7L, null, 1), stats(8L, null, 2)));

        ProductCandidateSearchServiceImpl service = new ProductCandidateSearchServiceImpl(
                productMapper, priceMapper, null, null, new ObjectMapper(), esService);
        ReflectionTestUtils.setField(service, "retrievalMode", "keyword");

        assertEquals(List.of(7L, 8L), service.rankCandidateProductIds("耳机", null, 2, "test"));
        assertEquals(List.of(8L, 7L), service.rankCandidateProductIds("耳机", 200.0, 2, "test"));
        verify(priceMapper).selectAvailableStatsByProductIds(List.of(7L, 8L), false);
        verify(priceMapper).selectAvailableStatsByProductIds(List.of(7L, 8L), true);
        verify(priceMapper, never()).selectMinPriceByProductId(7L);
        verify(priceMapper, never()).countByProductId(7L);
    }

    private Product product(Long id, String name) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setMainImage("image");
        return product;
    }

    private PlatformPrice price(Long productId, int amount) {
        PlatformPrice price = new PlatformPrice();
        price.setProductId(productId);
        price.setPlatformId(1);
        price.setPrice(BigDecimal.valueOf(amount));
        return price;
    }

    private ProductPriceStats stats(Long productId, Double minPrice, int count) {
        ProductPriceStats stats = new ProductPriceStats();
        stats.setProductId(productId);
        stats.setMinPrice(minPrice);
        stats.setAvailableCount(count);
        return stats;
    }

    private ProductCandidateSearchServiceImpl service(
            ProductMapper productMapper,
            PlatformPriceMapper priceMapper
    ) {
        return new ProductCandidateSearchServiceImpl(
                productMapper,
                priceMapper,
                null,
                null,
                new ObjectMapper()
        );
    }
}
