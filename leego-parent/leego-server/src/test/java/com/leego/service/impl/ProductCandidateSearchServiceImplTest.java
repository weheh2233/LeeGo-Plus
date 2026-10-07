package com.leego.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.entity.Product;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductCandidateSearchServiceImplTest {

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
        Product product = new Product();
        product.setId(7L);
        product.setName("测试耳机");
        product.setMainImage("image");
        when(productMapper.selectBatchIds(List.of(7L))).thenReturn(List.of(product));
        when(priceMapper.selectByProductId(7L)).thenReturn(List.of());

        ProductCandidateSearchServiceImpl service = service(productMapper, priceMapper);

        assertEquals(1, service.hydrateProducts(List.of(7L), null).size());
        assertTrue(service.hydrateProducts(List.of(), null).isEmpty());
        verify(productMapper, never()).batchIncrementSearchCount(org.mockito.ArgumentMatchers.anyList());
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
