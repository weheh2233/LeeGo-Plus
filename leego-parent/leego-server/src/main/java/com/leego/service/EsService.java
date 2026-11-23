package com.leego.service;

import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.index.SyncResult;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** ES 关键词索引：检索、索引初始化、增量/全量写入、文档状态扫描和删除。 */
public interface EsService {

    /** 关键词检索；ES 异常时返回空列表，由上层降级 MySQL。 */
    List<ProductKeywordHit> query(String keyword, int limit);

    /** 确保关键词索引与别名存在；索引缺失时创建。 */
    void ensureIndexExists();

    /** 串行 bulk 写入，供 5 分钟增量使用。 */
    SyncResult syncProducts(List<Product> products);

    /** 分片并行 bulk 写入，供首次全量/重建使用。 */
    SyncResult syncProductsParallel(List<Product> products);

    /** 兼容旧入口：确保索引存在后全量并行写入。 */
    void ensureIndexAndSync(List<Product> products);

    /** search_after 扫描全部文档状态，供每小时对账使用。 */
    Map<Long, EsDocState> scanAllDocStates(int pageSize);

    /** 按 id 批量删除，404 视为成功。 */
    int deleteByIds(Collection<Long> productIds);

    /** 索引文档数，用于判断是否需要全量重建。 */
    long countAll();

    /** ES 文档里用于增量比对的状态字段。 */
    record EsDocState(Long productId, String contentHash, String indexVersion) {
    }
}
