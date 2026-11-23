package com.leego.config;

import com.leego.entity.Product;
import com.leego.mapper.ProductMapper;
import com.leego.service.EsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * @deprecated 关键词索引同步已由 {@link com.leego.index.ProductIndexSyncScheduler}
 * 统一接管（首跑全量 + 5 分钟增量 + 每小时对账）。本类不再注册为 Bean，
 * 仅暂时保留代码便于对照，后续确认无用后删除。
 */
@Deprecated
@Slf4j
public class KeywordIndexInitializer {

    /** 退避时长上限，避免极端情况下等待过久。 */
    private static final long MAX_BACKOFF_MILLIS = 16_000L;

    private final ProductMapper productMapper;
    private final EsService esService;
    private final boolean enabled;
    private final int maxAttempts;
    private final long retryBackoffMillis;

    public KeywordIndexInitializer(
            ProductMapper productMapper,
            EsService esService,
            @Value("${leego.rag.keyword-sync.enabled:true}") boolean enabled,
            @Value("${leego.rag.keyword-sync.max-attempts:6}") int maxAttempts,
            @Value("${leego.rag.keyword-sync.retry-backoff-millis:2000}") long retryBackoffMillis
    ) {
        this.productMapper = productMapper;
        this.esService = esService;
        this.enabled = enabled;
        this.maxAttempts = Math.max(1, maxAttempts);
        this.retryBackoffMillis = Math.max(100L, retryBackoffMillis);
    }

    /**
     * 应用就绪后再同步，并带指数退避重试。ES 容器通常比应用冷启动慢，
     * 一次性的同步失败会让关键词索引长期为空，检索会静默退化到 MySQL。
     */
    public void initialize() {
        if (!enabled) {
            log.info("ES 关键词索引同步已关闭");
            return;
        }
        long delay = retryBackoffMillis;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                List<Product> products = productMapper.selectAll();
                esService.ensureIndexAndSync(products);
                log.info("ES 关键词索引同步完成，count={}，第 {} 次尝试",
                        products.size(), attempt);
                return;
            } catch (Exception ex) {
                // 检索服务有 MySQL 词法兜底，因此同步失败不阻塞应用，但会影响检索质量，需要重试。
                if (attempt == maxAttempts) {
                    log.error("ES 关键词索引同步在 {} 次尝试后仍失败；"
                                    + "关键词检索将持续走 MySQL 兜底，直到应用重启",
                            attempt, ex);
                    return;
                }
                log.warn("ES 关键词索引同步失败，第 {}/{} 次尝试，{}ms 后重试",
                        attempt, maxAttempts, delay, ex);
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    log.error("ES 关键词索引同步被中断；关键词检索将持续走 MySQL 兜底", interrupted);
                    return;
                }
                delay = Math.min(delay * 2, MAX_BACKOFF_MILLIS);
            }
        }
    }
}
