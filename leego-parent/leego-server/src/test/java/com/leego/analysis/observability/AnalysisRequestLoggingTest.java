package com.leego.analysis.observability;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.analysis.scoring.LigouValueCalculator;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.AnalysisSnapshotPayload;
import com.leego.analysis.support.AnalysisSnapshotService;
import com.leego.entity.Product;
import com.leego.entity.ProductAiAnalysis;
import com.leego.limit.RateLimitService;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.service.impl.ProductAnalysisServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnalysisRequestLoggingTest {
    private final ProductAnalysisAgentResult.ContextFactory factory = mock(ProductAnalysisAgentResult.ContextFactory.class);
    private final AnalysisSnapshotService snapshots = mock(AnalysisSnapshotService.class);
    private final ProductAiAnalysisMapper mapper = mock(ProductAiAnalysisMapper.class);
    private final ProductAnalysisServiceImpl service = new ProductAnalysisServiceImpl(factory,
            mock(AnalysisSemanticCacheService.class), mock(ProductAnalysisAgentService.class), snapshots,
            mapper, new LigouValueCalculator(), mock(RateLimitService.class));

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void snapshotEarlyReturnStillLogsSuccessfulEndAndRestoresMdc() {
        var context = new AnalysisContext(40L, 7L, "q1", "query", null, mock(Product.class),
                List.of(), null, "content", "cache", "NO_BUDGET", "v1", "v1");
        var entity = new ProductAiAnalysis();
        entity.setAnalysisId("cached");
        var payload = new AnalysisSnapshotPayload(null, null, "analysis", List.of(), List.of(),
                List.of(), List.of(), List.of(), null, null, null);
        when(factory.create(40L, 7L, "q1")).thenReturn(context);
        when(mapper.selectLatestByProductQueryUser(40L, 7L, "q1")).thenReturn(entity);
        when(snapshots.reuseExisting(entity)).thenReturn(new AnalysisSnapshotService.Snapshot(entity, payload, false, null));
        MDC.put("traceId", "http-request");
        try (var logs = new CapturingLogAppender(ProductAnalysisServiceImpl.class)) {
            assertEquals("cached", service.analyzeProduct(40L, 7L, "q1").getAnalysisId());
            var end = logs.list.stream().filter(e -> e.getFormattedMessage().startsWith("event=analysis.request.end"))
                    .findFirst().orElseThrow();
            assertTrue(end.getFormattedMessage().contains("status=success"));
            assertEquals("http-request", end.getMDCPropertyMap().get("traceId"));
            assertEquals("40", end.getMDCPropertyMap().get("productId"));
        }
        assertEquals("http-request", MDC.get("traceId"));
        assertNull(MDC.get("productId"));
    }

    @Test
    void failedRequestLogsEndAndDoesNotContaminateNextRequest() {
        when(factory.create(40L, 7L, "q1")).thenThrow(new SecurityException("denied"));
        try (var logs = new CapturingLogAppender(ProductAnalysisServiceImpl.class)) {
            assertThrows(SecurityException.class, () -> service.analyzeProduct(40L, 7L, "q1"));
            assertNull(MDC.get("traceId"));
            assertThrows(SecurityException.class, () -> service.analyzeProduct(40L, 7L, "q1"));
            var ends = logs.list.stream().filter(e -> e.getFormattedMessage().startsWith("event=analysis.request.end")).toList();
            assertEquals(2, ends.size());
            assertTrue(ends.stream().allMatch(e -> e.getFormattedMessage().contains("status=failed")));
            assertNotEquals(ends.get(0).getMDCPropertyMap().get("traceId"), ends.get(1).getMDCPropertyMap().get("traceId"));
        }
    }
}
