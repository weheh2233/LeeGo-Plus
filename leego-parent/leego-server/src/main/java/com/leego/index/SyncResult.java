package com.leego.index;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** 索引写入结果：总数、成功数、失败 id；失败 id 由调用方写入重试队列。 */
public record SyncResult(int total, int succeeded, List<Long> failedIds) {

    /** 没有商品需要处理。 */
    public static SyncResult empty() {
        return new SyncResult(0, 0, List.of());
    }

    /** 索引不可用或整批失败。 */
    public static SyncResult failed(Collection<Long> productIds) {
        List<Long> ids = new ArrayList<>(productIds);
        return new SyncResult(ids.size(), 0, ids);
    }

    /** 没有失败 id 即视为成功。 */
    public boolean success() {
        return failedIds.isEmpty();
    }
}
