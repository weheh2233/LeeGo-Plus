package com.leego.service;

/** 商品索引同步：写操作推 id，定时消费，小时级对账。 */
public interface ProductIndexSyncService {

    /** 商品新增/修改/删除后调用，把 id 放进待同步集合。 */
    void enqueueProductChanged(Long productId);

    /** 消费待同步集合。 */
    void drainPending();

    /** 全量/对账：启动时和每小时执行。 */
    void reconcile();
}
