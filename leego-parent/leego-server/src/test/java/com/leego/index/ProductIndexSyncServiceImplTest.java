package com.leego.index;

import com.leego.entity.Product;
import com.leego.mapper.ProductMapper;
import com.leego.service.EsService;
import com.leego.service.impl.ProductIndexSyncServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductIndexSyncServiceImplTest {

    private static final String PENDING_KEY = "leego:rag:index-sync:pending";

    private final ProductMapper productMapper = mock(ProductMapper.class);
    private final EsService esService = mock(EsService.class);
    private final ProductVectorIndexService vectorService = mock(ProductVectorIndexService.class);
    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);

    @SuppressWarnings("unchecked")
    private final SetOperations<String, String> setOps = mock(SetOperations.class);

    @Test
    void enqueueAddsIdToPending() {
        when(redisTemplate.opsForSet()).thenReturn(setOps);

        newService(mock(IndexSyncLock.class)).enqueueProductChanged(1L);

        ArgumentCaptor<String[]> captor = ArgumentCaptor.forClass(String[].class);
        verify(setOps).add(eq(PENDING_KEY), captor.capture());
        assertArrayEquals(new String[]{"1"}, captor.getValue());
    }

    @Test
    void skipsDrainWhenLockHeld() {
        IndexSyncLock lock = mock(IndexSyncLock.class);
        when(lock.acquire(any(), any())).thenReturn(null);

        newService(lock).drainPending();

        verify(lock).acquire(any(), any());
        verify(lock, never()).release(any(), any());
        verify(productMapper, never()).selectBatchIds(anyList());
    }

    @Test
    void drainWritesExistingProduct() {
        IndexSyncLock lock = mock(IndexSyncLock.class);
        when(lock.acquire(any(), any())).thenReturn("token");
        when(redisTemplate.opsForSet()).thenReturn(setOps);
        when(setOps.members(PENDING_KEY)).thenReturn(Set.of("1"));
        when(productMapper.selectBatchIds(anyList())).thenReturn(List.of(product(1L)));
        when(vectorService.ensureIndexExists()).thenReturn(true);
        when(vectorService.indexProducts(anyList())).thenReturn(new SyncResult(1, 1, List.of()));
        when(esService.syncProducts(anyList())).thenReturn(new SyncResult(1, 1, List.of()));

        newService(lock).drainPending();

        verify(vectorService).indexProducts(anyList());
        verify(esService).syncProducts(anyList());
        verify(setOps).remove(eq(PENDING_KEY), any(Object[].class));
        verify(lock).release(any(), any());
    }

    @Test
    void drainDeletesMissingProduct() {
        IndexSyncLock lock = mock(IndexSyncLock.class);
        when(lock.acquire(any(), any())).thenReturn("token");
        when(redisTemplate.opsForSet()).thenReturn(setOps);
        when(setOps.members(PENDING_KEY)).thenReturn(Set.of("9"));
        when(productMapper.selectBatchIds(anyList())).thenReturn(List.of());
        when(vectorService.ensureIndexExists()).thenReturn(true);

        newService(lock).drainPending();

        verify(vectorService).deleteByIds(eq(Set.of(9L)));
        verify(esService).deleteByIds(anyCollection());
    }

    @Test
    void reconcileDoesNothingWhenProductTableIsEmpty() {
        IndexSyncLock lock = mock(IndexSyncLock.class);
        when(lock.acquire(any(), any())).thenReturn("token");
        when(productMapper.selectAll()).thenReturn(List.of());

        newService(lock).reconcile();

        verify(vectorService, never()).deleteByIds(anyCollection());
        verify(esService, never()).deleteByIds(anyCollection());
        verify(lock).release(any(), any());
    }

    private ProductIndexSyncServiceImpl newService(IndexSyncLock lock) {
        return new ProductIndexSyncServiceImpl(
                productMapper,
                esService,
                vectorService,
                lock,
                redisTemplate,
                new ProductIndexSyncProperties(),
                "product-index-v1",
                "text-embedding-v4",
                "product-keyword-v1");
    }

    private static Product product(Long id) {
        Product product = new Product();
        product.setId(id);
        product.setName("商品" + id);
        return product;
    }
}
