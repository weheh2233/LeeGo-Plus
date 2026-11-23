package com.leego.index;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 商品索引同步的线程池、批次、锁和对账参数。 */
@Data
@Component
@ConfigurationProperties(prefix = "leego.rag.index-sync")
public class ProductIndexSyncProperties {

    private boolean enabled = true;
    private int threads = 4;
    private int queueCapacity = 64;

    private int drainBatchSize = 1_000;
    private int esScanPageSize = 1_000;
    private int redisScanPageSize = 1_000;
    private int reconcileParallelThreshold = 2_000;

    private long fullSyncTimeoutSeconds = 900;
    private int bulkMaxRetries = 2;
    private long bulkRetryBackoffMillis = 500;
    private long lockTtlSeconds = 1_800;

    private String lockKey = "leego:rag:index-sync:lock";
    private String pendingKey = "leego:rag:index-sync:pending";
}
