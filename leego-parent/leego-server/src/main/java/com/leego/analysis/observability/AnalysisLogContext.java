package com.leego.analysis.observability;

import org.slf4j.MDC;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** 分析日志作用域：退出时恢复线程原有 MDC，异步任务使用提交时的快照。 */
public final class AnalysisLogContext implements AutoCloseable {

    private final Map<String, String> previous;

    private AnalysisLogContext(Map<String, String> context) {
        previous = MDC.getCopyOfContextMap();
        restore(context);
    }

    public static AnalysisLogContext open(Long productId) {
        Map<String, String> context = MDC.getCopyOfContextMap();
        context = context == null ? new HashMap<>() : new HashMap<>(context);
        if (context.get("traceId") == null || context.get("traceId").isBlank()) {
            context.put("traceId", UUID.randomUUID().toString().replace("-", ""));
        }
        if (productId != null) {
            context.put("productId", productId.toString());
        }
        return new AnalysisLogContext(context);
    }

    public static Snapshot capture() {
        Map<String, String> context = MDC.getCopyOfContextMap();
        return new Snapshot(context == null ? Map.of() : Map.copyOf(context));
    }

    public static Runnable wrap(Runnable task) {
        Snapshot snapshot = capture();
        return () -> {
            try (AnalysisLogContext ignored = snapshot.open()) {
                task.run();
            }
        };
    }

    public static <T> Consumer<T> wrap(Consumer<T> task) {
        Snapshot snapshot = capture();
        return value -> {
            try (AnalysisLogContext ignored = snapshot.open()) {
                task.accept(value);
            }
        };
    }

    @Override
    public void close() {
        restore(previous);
    }

    private static void restore(Map<String, String> context) {
        if (context == null || context.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }

    public record Snapshot(Map<String, String> context) {
        public Snapshot {
            context = Map.copyOf(context);
        }

        public AnalysisLogContext open() {
            return new AnalysisLogContext(context);
        }
    }
}
