package com.leego.index;

import com.leego.service.ProductIndexSyncService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定时消费待同步 id 和对账；锁与异常处理都在 service 内。 */
@Component
public class ProductIndexSyncScheduler {

    private final ProductIndexSyncService syncService;

    public ProductIndexSyncScheduler(ProductIndexSyncService syncService) {
        this.syncService = syncService;
    }

    /** 每 30 秒处理一次待同步 id。 */
    @Scheduled(
            initialDelayString = "${leego.rag.index-sync.drain-initial-delay-ms:10000}",
            fixedDelayString = "${leego.rag.index-sync.drain-interval-ms:30000}")
    public void drainTick() {
        syncService.drainPending();
    }

    /** 启动后跑一次，之后每小时对账。 */
    @Scheduled(
            initialDelayString = "${leego.rag.index-sync.reconcile-initial-delay-ms:30000}",
            fixedDelayString = "${leego.rag.index-sync.reconcile-interval-ms:3600000}")
    public void reconcileTick() {
        syncService.reconcile();
    }
}
