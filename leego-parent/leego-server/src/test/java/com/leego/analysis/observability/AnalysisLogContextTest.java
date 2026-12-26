package com.leego.analysis.observability;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class AnalysisLogContextTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void nestedScopeReusesTraceAndRestoresEveryPreviousField() {
        MDC.put("unrelated", "keep");
        try (var outer = AnalysisLogContext.open(40L)) {
            String trace = MDC.get("traceId");
            assertTrue(trace.matches("[0-9a-f]{32}"));
            try (var inner = AnalysisLogContext.open(41L)) {
                assertEquals(trace, MDC.get("traceId"));
                assertEquals("41", MDC.get("productId"));
                MDC.put("temporary", "remove");
            }
            assertEquals("40", MDC.get("productId"));
            assertNull(MDC.get("temporary"));
        }
        assertEquals(Map.of("unrelated", "keep"), MDC.getCopyOfContextMap());
    }

    @Test
    void reusedWorkerGetsSubmissionContextAndRestoresItEvenOnFailure() throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            executor.submit(() -> MDC.put("worker", "original")).get(5, TimeUnit.SECONDS);
            for (long productId : new long[]{40L, 41L}) {
                Runnable task;
                try (var scope = AnalysisLogContext.open(productId)) {
                    String trace = MDC.get("traceId");
                    task = AnalysisLogContext.wrap(() -> {
                        assertEquals(trace, MDC.get("traceId"));
                        assertEquals(Long.toString(productId), MDC.get("productId"));
                        assertNull(MDC.get("worker"));
                        throw new IllegalStateException("expected");
                    });
                }
                assertNull(MDC.get("traceId"));
                var failure = assertThrows(java.util.concurrent.ExecutionException.class,
                        () -> executor.submit(task).get(5, TimeUnit.SECONDS));
                assertInstanceOf(IllegalStateException.class, failure.getCause());
                assertEquals(Map.of("worker", "original"),
                        executor.submit(MDC::getCopyOfContextMap).get(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void callbackUsesCapturedTraceAndRestoresCallingThread() {
        Consumer<Throwable> callback;
        try (var scope = AnalysisLogContext.open(40L)) {
            callback = AnalysisLogContext.wrap(error -> {
                assertEquals("40", MDC.get("productId"));
                assertNotNull(MDC.get("traceId"));
                throw new IllegalStateException("expected", error);
            });
        }
        MDC.put("traceId", "different-request");
        assertThrows(IllegalStateException.class, () -> callback.accept(new RuntimeException()));
        assertEquals(Map.of("traceId", "different-request"), MDC.getCopyOfContextMap());
    }

    @Test
    void preservesUpstreamTraceAndClearsNewContextAfterFailure() {
        MDC.put("traceId", "upstream-trace");
        try (var scope = AnalysisLogContext.open(40L)) {
            assertEquals("upstream-trace", MDC.get("traceId"));
        }
        MDC.clear();
        assertThrows(IllegalArgumentException.class, () -> {
            try (var scope = AnalysisLogContext.open(40L)) {
                throw new IllegalArgumentException("expected");
            }
        });
        assertTrue(MDC.getCopyOfContextMap() == null || MDC.getCopyOfContextMap().isEmpty());
    }
}
