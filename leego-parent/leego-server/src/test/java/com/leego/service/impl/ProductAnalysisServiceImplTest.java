package com.leego.service.impl;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.AnalysisSnapshotPayload;
import com.leego.analysis.support.AnalysisSnapshotService;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.analysis.scoring.LigouValueCalculator;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.entity.Product;
import com.leego.limit.RateLimitService;
import com.leego.entity.ProductAiAnalysis;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.records.ProductAnalyzeVO;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import com.leego.exception.BusinessException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductAnalysisServiceImplTest {

    @Test
    void historyReadsOnlyOwnedSnapshotWithoutCallingModelOrSearch() {
        ProductAnalysisAgentResult.ContextFactory contextFactory = mock(ProductAnalysisAgentResult.ContextFactory.class);
        AnalysisSemanticCacheService semanticCacheService = mock(AnalysisSemanticCacheService.class);
        ProductAnalysisAgentService agentService = mock(ProductAnalysisAgentService.class);
        AnalysisSnapshotService snapshotService = mock(AnalysisSnapshotService.class);
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        LigouValueCalculator calculator = mock(LigouValueCalculator.class);
        ProductAnalysisServiceImpl service = new ProductAnalysisServiceImpl(
                contextFactory, semanticCacheService, agentService, snapshotService, analysisMapper,
                calculator, mock(RateLimitService.class));
        ProductAiAnalysis existing = new ProductAiAnalysis();
        existing.setAnalysisId("a_existing");
        existing.setBudget(BigDecimal.valueOf(500));
        AnalysisContext context = new AnalysisContext(40L, 7L, "q_1", "", existing.getBudget(),
                mock(Product.class), List.of(), null, "", "", "", "", "");
        AnalysisSnapshotPayload payload = new AnalysisSnapshotPayload(
                new LigouScoreInput(null, null, null),
                new LigouCalculationResult(null, null, null, null, null, 82, "推荐考虑", "FULL"),
                "历史分析", List.of(), List.of(), List.of(), List.of(), List.of(),
                null, null, null);
        when(analysisMapper.selectOwnedByAnalysisId("a_existing", 7L)).thenReturn(existing);
        when(contextFactory.createFromSnapshot(existing)).thenReturn(context);
        when(snapshotService.reuseExisting(existing)).thenReturn(
                new AnalysisSnapshotService.Snapshot(existing, payload, false, null));

        ProductAnalyzeVO result = service.getExistingAnalysis("a_existing", 7L);

        assertEquals("a_existing", result.getAnalysisId());
        assertEquals("历史分析", result.getSummary());
        assertEquals(500.0, result.getBudget());
        assertEquals(82, result.getLigouValue());
        verify(calculator, never()).calculate(any(), any(), any());
        verify(semanticCacheService, never()).find(any());
        verify(agentService, never()).analyze(any());
        assertEquals(404, assertThrows(BusinessException.class,
                () -> service.getExistingAnalysis("a_other", 7L)).getCode());
        verify(snapshotService, never()).saveGenerated(any(), any());
    }

    @Test
    void reusesSemanticCacheHitWithoutPersistingACopy() {
        ProductAnalysisAgentResult.ContextFactory contextFactory = mock(ProductAnalysisAgentResult.ContextFactory.class);
        AnalysisSemanticCacheService semanticCacheService = mock(AnalysisSemanticCacheService.class);
        ProductAnalysisAgentService agentService = mock(ProductAnalysisAgentService.class);
        AnalysisSnapshotService snapshotService = mock(AnalysisSnapshotService.class);
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductAnalysisServiceImpl service = new ProductAnalysisServiceImpl(
                contextFactory, semanticCacheService, agentService, snapshotService, analysisMapper,
                new LigouValueCalculator(), mock(RateLimitService.class));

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

    @Test
    void restoresLatestSnapshotWithItsOwnBudgetWhenBudgetIsOmitted() {
        ProductAnalysisAgentResult.ContextFactory contextFactory = mock(ProductAnalysisAgentResult.ContextFactory.class);
        AnalysisSemanticCacheService semanticCacheService = mock(AnalysisSemanticCacheService.class);
        ProductAnalysisAgentService agentService = mock(ProductAnalysisAgentService.class);
        AnalysisSnapshotService snapshotService = mock(AnalysisSnapshotService.class);
        ProductAiAnalysisMapper analysisMapper = mock(ProductAiAnalysisMapper.class);
        ProductAnalysisServiceImpl service = new ProductAnalysisServiceImpl(
                contextFactory, semanticCacheService, agentService, snapshotService, analysisMapper,
                new LigouValueCalculator(), mock(RateLimitService.class));

        Product product = mock(Product.class);
        // 搜索记录里没有预算，但上次分析是补填 500 后生成的快照
        AnalysisContext searchContext = new AnalysisContext(
                40L, 7L, "q_1", "无线耳机", null, product, List.of(), null,
                "商品信息", "缓存内容", "NO_BUDGET", "content-v1", "price-v1");
        AnalysisContext snapshotContext = new AnalysisContext(
                40L, 7L, "q_1", "无线耳机", BigDecimal.valueOf(500), product, List.of(), null,
                "商品信息", "缓存内容", "301-500", "content-v1", "price-v1");

        ProductAiAnalysis existing = new ProductAiAnalysis();
        existing.setAnalysisId("a_existing");
        existing.setBudget(BigDecimal.valueOf(500));
        AnalysisSnapshotPayload payload = new AnalysisSnapshotPayload(
                null, null, "上次的分析", List.of(), List.of(), List.of(), List.of(), List.of(),
                null, null, null);
        AnalysisSnapshotService.Snapshot reused = new AnalysisSnapshotService.Snapshot(
                existing, payload, false, null);

        when(contextFactory.create(40L, 7L, "q_1")).thenReturn(searchContext);
        when(contextFactory.create(40L, 7L, "q_1", 500.0)).thenReturn(snapshotContext);
        when(analysisMapper.selectLatestByProductQueryUser(40L, 7L, "q_1")).thenReturn(existing);
        when(snapshotService.reuseExisting(existing)).thenReturn(reused);

        ProductAnalyzeVO result = service.analyzeProduct(40L, 7L, "q_1");

        assertEquals("a_existing", result.getAnalysisId());
        assertEquals(500.0, result.getBudget());
        verify(snapshotService).reuseExisting(existing);
        verify(semanticCacheService, never()).find(any());
        verify(agentService, never()).analyze(any());
    }
}
