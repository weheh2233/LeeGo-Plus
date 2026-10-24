package com.leego.service.impl;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.AnalysisSnapshotPayload;
import com.leego.analysis.support.AnalysisSnapshotService;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.records.ProductAnalyzeVO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductAnalysisServiceImplTest {

    @Test
    void reusesSemanticCacheHitWithoutPersistingACopy() {
        ProductAnalysisAgentResult.ContextFactory contextFactory = mock(ProductAnalysisAgentResult.ContextFactory.class);
        AnalysisSemanticCacheService semanticCacheService = mock(AnalysisSemanticCacheService.class);
        ProductAnalysisAgentService agentService = mock(ProductAnalysisAgentService.class);
        AnalysisSnapshotService snapshotService = mock(AnalysisSnapshotService.class);
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductAnalysisServiceImpl service = new ProductAnalysisServiceImpl(
                contextFactory, semanticCacheService, agentService, snapshotService, analysisMapper);

        AnalysisContext context = new AnalysisContext(
                40L, 7L, "q_1", "无线耳机", null, mock(Product.class), List.of(), null,
                "商品信息", "缓存内容", "none", "content-v1", "price-v1");
        ProductAiAnalysis cached = new ProductAiAnalysis();
        cached.setAnalysisId("a_cached");
        AnalysisSnapshotPayload payload = new AnalysisSnapshotPayload(
                null, null, "缓存分析", List.of(), List.of(), List.of(), List.of(), List.of(),
                null, null, null);
        AnalysisSnapshotService.Snapshot reused = new AnalysisSnapshotService.Snapshot(
                cached, payload, false, null);

        when(contextFactory.create(40L, 7L, "q_1")).thenReturn(context);
        when(semanticCacheService.find(context)).thenReturn(Optional.of(
                new AnalysisSemanticCacheService.CacheHit(cached, 0.98)));
        when(snapshotService.reuseExisting(cached)).thenReturn(reused);

        ProductAnalyzeVO result = service.analyzeProduct(40L, 7L, "q_1");

        assertEquals("a_cached", result.getAnalysisId());
        verify(snapshotService).reuseExisting(cached);
        verify(snapshotService, never()).saveGenerated(any(), any());
        verify(agentService, never()).analyze(any());
        verify(analysisMapper).selectLatestByProductQueryUser(40L, 7L, "q_1");
        verify(analysisMapper, never()).insert(any());
    }
}
