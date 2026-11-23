package com.leego.index;

import com.leego.entity.Product;
import com.leego.entity.ProductIndexState;
import com.leego.mapper.ProductIndexStateMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.vectorstore.VectorStore;
import redis.clients.jedis.JedisPooled;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductVectorIndexServiceTest {

    private final VectorStore vectorStore = mock(VectorStore.class);
    private final JedisPooled jedisPooled = mock(JedisPooled.class);
    private final ProductIndexStateMapper stateMapper = mock(ProductIndexStateMapper.class);

    @Test
    void marksFailedBatchAsStatusZero() {
        when(jedisPooled.ftList()).thenReturn(Set.of("custom-index"));
        doThrow(new RuntimeException("embedding failed")).when(vectorStore).add(anyList());

        SyncResult result = service().indexProducts(products(10));

        assertEquals(10, result.total());
        assertEquals(0, result.succeeded());
        assertEquals(10, result.failedIds().size());

        List<ProductIndexState> states = capturedStates();
        assertEquals(10, states.size());
        assertTrue(states.stream().allMatch(state -> state.getStatus() == 0));
        assertTrue(states.stream().allMatch(state -> state.getErrorMessage() != null));
    }

    @Test
    void indexesAllProducts() {
        when(jedisPooled.ftList()).thenReturn(Set.of("custom-index"));

        SyncResult result = service().indexProducts(products(25));

        assertEquals(25, result.total());
        assertEquals(25, result.succeeded());
        assertTrue(result.failedIds().isEmpty());

        List<ProductIndexState> states = capturedStates();
        assertEquals(25, states.size());
        assertTrue(states.stream().allMatch(state -> state.getStatus() == 1));
    }

    private ProductVectorIndexService service() {
        return new ProductVectorIndexService(
                vectorStore, jedisPooled, stateMapper, mock(ExecutorService.class),
                "custom-index", "custom-prefix", "product-index-v1", "text-embedding-v4",
                new ProductIndexSyncProperties());
    }

    @SuppressWarnings("unchecked")
    private List<ProductIndexState> capturedStates() {
        ArgumentCaptor<List<ProductIndexState>> captor = ArgumentCaptor.forClass(List.class);
        verify(stateMapper, atLeastOnce()).batchUpsert(captor.capture());
        return captor.getAllValues().stream().flatMap(List::stream).toList();
    }

    private static List<Product> products(int count) {
        List<Product> products = new ArrayList<>(count);
        for (long id = 1; id <= count; id++) {
            Product product = new Product();
            product.setId(id);
            product.setName("商品" + id);
            products.add(product);
        }
        return products;
    }
}
