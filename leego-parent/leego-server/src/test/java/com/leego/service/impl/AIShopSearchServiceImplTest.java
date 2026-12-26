package com.leego.service.impl;

import com.leego.config.SearchCountExecutorConfig;
import com.leego.dto.AISearchRequest;
import com.leego.mapper.ProductMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.ProductInfo;
import com.leego.service.ProductCandidateSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class AIShopSearchServiceImplTest {

    @Test
    void searchReturnsBeforeItsDisplayedProductCountIsCommitted() throws Exception {
        ProductMapper productMapper = mock(ProductMapper.class);
        ProductCandidateSearchService candidates = mock(ProductCandidateSearchService.class);
        when(candidates.normalizeQuery("耳机")).thenReturn("耳机");
        when(candidates.rankCandidateProductIds(eq("耳机"), eq(null), eq(3), anyString()))
                .thenReturn(List.of(7L));
        when(candidates.hydrateProducts(eq(List.of(7L)), eq(null), anyString()))
                .thenReturn(List.of(new ProductInfo(7L, "耳机", null, null, List.of(), List.of())));

        CountDownLatch updateStarted = new CountDownLatch(1);
        CountDownLatch allowUpdate = new CountDownLatch(1);
        doAnswer(invocation -> {
            updateStarted.countDown();
            assertTrue(allowUpdate.await(5, TimeUnit.SECONDS));
            return 1;
        }).when(productMapper).batchIncrementSearchCount(List.of(7L));

        ThreadPoolTaskExecutor executor = new SearchCountExecutorConfig().searchCountExecutor();
        executor.initialize();
        try {
            AIShopSearchServiceImpl service = new AIShopSearchServiceImpl(
                    productMapper, mock(UserSearchRecordMapper.class), candidates, executor);
            AISearchRequest request = new AISearchRequest();
            request.setKeyword("耳机");
            CompletableFuture<com.leego.records.AISearchResult> search =
                    CompletableFuture.supplyAsync(() -> service.search(request, null));

            assertEquals(7L, search.get(2, TimeUnit.SECONDS).list().getFirst().productId());
            assertTrue(updateStarted.await(2, TimeUnit.SECONDS));
            allowUpdate.countDown();
            verify(productMapper, org.mockito.Mockito.timeout(2000)).batchIncrementSearchCount(List.of(7L));
        } finally {
            allowUpdate.countDown();
            executor.shutdown();
        }
    }
}
