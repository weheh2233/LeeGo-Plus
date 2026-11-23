package com.leego.service.impl;

import com.leego.dto.PageQuery;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.exception.BusinessException;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.mapper.ProductMapper;
import com.leego.result.PageResult;
import com.leego.vo.AnalysisHistoryVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnalysisHistoryServiceImplTest {

    @Test
    void pagesByUserAndFillsProductsInOneBatch() {
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        AnalysisHistoryServiceImpl service = new AnalysisHistoryServiceImpl(analysisMapper, productMapper);

        ProductAiAnalysis first = analysis(12L, "q_1");
        ProductAiAnalysis second = analysis(12L, "q_2");
        ProductAiAnalysis third = analysis(99L, "q_3");

        when(analysisMapper.countByUserId(7L)).thenReturn(3);
        when(analysisMapper.selectHistoryPageByUserId(7L, 10, 10))
                .thenReturn(List.of(first, second, third));
        Product product = new Product();
        product.setId(12L);
        product.setName("无线耳机");
        product.setBrand("示例品牌");
        when(productMapper.selectBatchIds(List.of(12L, 99L))).thenReturn(List.of(product));

        PageQuery query = new PageQuery();
        query.setPageNum(2);
        query.setPageSize(10);

        PageResult<AnalysisHistoryVO> result = service.getAnalysisHistoryList(query, 7L);

        assertEquals(3L, result.getTotal());
        assertEquals(3, result.getRecords().size());
        assertEquals("无线耳机", result.getRecords().get(0).getProductName());
        assertEquals("示例品牌", result.getRecords().get(1).getBrand());
        assertNull(result.getRecords().get(2).getProductName());
        verify(productMapper).selectBatchIds(List.of(12L, 99L));
    }

    @Test
    void rejectsAnonymousUserWithoutTouchingMappers() {
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        AnalysisHistoryServiceImpl service = new AnalysisHistoryServiceImpl(analysisMapper, productMapper);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.getAnalysisHistoryList(new PageQuery(), null));

        assertEquals(403, error.getCode());
        verifyNoInteractions(analysisMapper, productMapper);
    }

    @Test
    void returnsEmptyWithoutLoadingProductsWhenUserHasNoAnalyses() {
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductMapper productMapper = mock(ProductMapper.class);
        AnalysisHistoryServiceImpl service = new AnalysisHistoryServiceImpl(analysisMapper, productMapper);

        when(analysisMapper.countByUserId(7L)).thenReturn(0);

        PageResult<AnalysisHistoryVO> result = service.getAnalysisHistoryList(new PageQuery(), 7L);

        assertTrue(result.getRecords().isEmpty());
        assertEquals(0L, result.getTotal());
        verify(analysisMapper, never()).selectHistoryPageByUserId(anyLong(), anyInt(), anyInt());
        verifyNoInteractions(productMapper);
    }

    private ProductAiAnalysis analysis(Long productId, String queryId) {
        ProductAiAnalysis analysis = new ProductAiAnalysis();
        analysis.setProductId(productId);
        analysis.setQueryId(queryId);
        return analysis;
    }
}
