package com.leego.service.impl;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.FieldValue;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch.core.bulk.BulkResponseItem;
import co.elastic.clients.elasticsearch.core.search.Hit;
import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.exception.IndexSyncAbortedException;
import com.leego.index.ProductIndexContent;
import com.leego.index.ProductIndexSyncProperties;
import com.leego.index.SyncResult;
import com.leego.service.EsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** 基于 Elasticsearch Java Client 的关键词索引实现；文档保存 contentHash 供增量比对。 */
@Slf4j
@Service
public class EsServiceImpl implements EsService {

    /** 单次 bulk 的商品条数上限。 */
    private static final int SYNC_BATCH_SIZE = 1000;

    private final ElasticsearchClient client;
    private final ExecutorService productIndexExecutor;
    private final int syncThreads;
    private final long fullSyncTimeoutSeconds;
    private final int bulkMaxRetries;
    private final long bulkRetryBackoffMillis;
    private final String readAlias;
    private final String writeIndexName;
    private final String indexVersion;

    public EsServiceImpl(
            ElasticsearchClient client,
            @Qualifier("productIndexExecutor") ExecutorService productIndexExecutor,
            ProductIndexSyncProperties properties,
            @Value("${leego.rag.keyword-read-alias:product-keyword-read}") String readAlias,
            @Value("${leego.rag.keyword-index-name:product-keyword-v1}") String writeIndexName,
            @Value("${leego.rag.keyword-index-version:product-keyword-v1}") String indexVersion
    ) {
        this.client = client;
        this.productIndexExecutor = productIndexExecutor;
        this.syncThreads = Math.max(1, properties.getThreads());
        this.fullSyncTimeoutSeconds = Math.max(1L, properties.getFullSyncTimeoutSeconds());
        this.bulkMaxRetries = Math.max(0, properties.getBulkMaxRetries());
        this.bulkRetryBackoffMillis = Math.max(100L, properties.getBulkRetryBackoffMillis());
        this.readAlias = readAlias;
        this.writeIndexName = writeIndexName;
        this.indexVersion = indexVersion;
    }

    /** 关键词检索；ES 异常时返回空，由上层降级 MySQL。 */
    @Override
    public List<ProductKeywordHit> query(String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        try {
            SearchResponse<ProductKeywordDocument> response = client.search(request -> request
                            .index(readAlias)
                            .size(Math.max(1, Math.min(limit, 100)))
                            .query(query -> query.multiMatch(match -> match
                                    .query(keyword)
                                    .fields("name^5", "brand^4", "category^3",
                                            "description^1.5", "specification^0.5")
                                    .type(TextQueryType.BestFields))),
                    ProductKeywordDocument.class);
            return response.hits().hits().stream()
                    .map(hit -> hit.source() == null || hit.source().productId() == null
                            ? null
                            : new ProductKeywordHit(hit.source().productId(),
                            hit.score() == null ? 0.0 : hit.score()))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            log.warn("ES 关键词检索失败，query={}，已返回空结果", keyword, ex);
            return List.of();
        }
    }

    /** 索引不存在时创建索引和读别名。 */
    @Override
    public void ensureIndexExists() {
        try {
            if (!client.indices().exists(request -> request.index(writeIndexName)).value()) {
                client.indices().create(request -> request
                        .index(writeIndexName)
                        .withJson(new StringReader(INDEX_DEFINITION)));
                log.info("已创建 ES 关键词索引与别名：{}", writeIndexName);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("ES 关键词索引初始化失败", ex);
        }
    }

    /** 串行 bulk，供增量使用；失败 id 交给调用方重试。 */
    @Override
    public SyncResult syncProducts(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return SyncResult.empty();
        }
        int total = 0;
        Set<Long> failedIds = new LinkedHashSet<>();
        for (int start = 0; start < products.size(); start += SYNC_BATCH_SIZE) {
            int end = Math.min(start + SYNC_BATCH_SIZE, products.size());
            BatchResult result = syncBatchWithRetry(products.subList(start, end));
            total += result.total();
            failedIds.addAll(result.failedIds());
        }
        if (!failedIds.isEmpty()) {
            log.warn("ES 商品增量同步完成但存在失败，count={}，失败条目={}", total, failedIds.size());
        } else {
            log.info("ES 商品增量同步完成，count={}", total);
        }
        return new SyncResult(total, total - failedIds.size(), new ArrayList<>(failedIds));
    }

    /** 分片并行 bulk，供首跑全量和重建使用。 */
    @Override
    public SyncResult syncProductsParallel(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return SyncResult.empty();
        }
        int parts = Math.min(
                Math.max(1, (products.size() + SYNC_BATCH_SIZE - 1) / SYNC_BATCH_SIZE),
                syncThreads);
        List<Callable<BatchResult>> tasks = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            int from = i * products.size() / parts;
            int to = (i + 1) * products.size() / parts;
            List<Product> slice = List.copyOf(products.subList(from, to));
            tasks.add(() -> syncSlice(slice));
        }

        List<Future<BatchResult>> futures;
        try {
            futures = productIndexExecutor.invokeAll(tasks, fullSyncTimeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IndexSyncAbortedException("ES 全量同步被中断", ex);
        }

        int total = 0;
        Set<Long> failedIds = new LinkedHashSet<>();
        for (Future<BatchResult> future : futures) {
            if (future.isCancelled()) {
                throw new IndexSyncAbortedException("ES 全量同步超时，仍有分片未完成");
            }
            try {
                BatchResult result = future.get();
                total += result.total();
                failedIds.addAll(result.failedIds());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IndexSyncAbortedException("ES 全量同步被中断", ex);
            } catch (ExecutionException ex) {
                throw new IndexSyncAbortedException("ES 全量同步分片失败", ex.getCause());
            }
        }

        if (!failedIds.isEmpty()) {
            log.warn("ES 全量同步完成但存在失败，count={}，失败条目={}，分片数={}",
                    total, failedIds.size(), parts);
        } else {
            log.info("ES 全量同步完成，count={}，分片数={}", total, parts);
        }
        return new SyncResult(total, total - failedIds.size(), new ArrayList<>(failedIds));
    }

    /** 兼容旧入口：建索引后全量并行写入。 */
    @Override
    public void ensureIndexAndSync(List<Product> products) {
        ensureIndexExists();
        syncProductsParallel(products);
    }

    /** search_after 分页拉全量文档状态，供对账使用。 */
    @Override
    public Map<Long, EsDocState> scanAllDocStates(int pageSize) {
        int size = Math.max(1, pageSize);
        Map<Long, EsDocState> result = new LinkedHashMap<>();
        List<FieldValue> searchAfter = null;
        while (true) {
            final List<FieldValue> after = searchAfter;
            SearchResponse<ProductKeywordDocument> response;
            try {
                response = client.search(request -> {
                    request.index(writeIndexName)
                            .size(size)
                            .query(query -> query.matchAll(matchAll -> matchAll))
                            .sort(sort -> sort.field(field -> field
                                    .field("productId")
                                    .order(SortOrder.Asc)))
                            .source(source -> source.filter(filter -> filter
                                    .includes("productId", "contentHash", "indexVersion")));
                    if (after != null) {
                        request.searchAfter(after);
                    }
                    return request;
                }, ProductKeywordDocument.class);
            } catch (Exception ex) {
                throw new IllegalStateException("ES 全量文档扫描失败", ex);
            }

            List<Hit<ProductKeywordDocument>> hits = response.hits().hits();
            if (hits.isEmpty()) {
                break;
            }
            for (Hit<ProductKeywordDocument> hit : hits) {
                ProductKeywordDocument document = hit.source();
                if (document == null || document.productId() == null) {
                    continue;
                }
                result.put(document.productId(), new EsDocState(
                        document.productId(), document.contentHash(), document.indexVersion()));
            }
            if (hits.size() < size) {
                break;
            }
            searchAfter = hits.get(hits.size() - 1).sort();
            if (searchAfter == null || searchAfter.isEmpty()) {
                break;
            }
        }
        return result;
    }

    /** 按 id 批量删除，404 视为成功。 */
    @Override
    public int deleteByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>(productIds);
        int deleted = 0;
        for (int start = 0; start < ids.size(); start += SYNC_BATCH_SIZE) {
            List<Long> chunk = ids.subList(start, Math.min(start + SYNC_BATCH_SIZE, ids.size()));
            try {
                BulkResponse response = client.bulk(request -> {
                    for (Long id : chunk) {
                        request.operations(operation -> operation.delete(delete -> delete
                                .index(writeIndexName)
                                .id(String.valueOf(id))));
                    }
                    return request;
                });
                for (BulkResponseItem item : response.items()) {
                    if (item.status() == 404) {
                        deleted++;
                    } else if (item.error() != null) {
                        log.warn("ES 文档删除失败，id={}，status={}，error={}",
                                item.id(), item.status(), item.error().reason());
                    } else {
                        deleted++;
                    }
                }
            } catch (Exception ex) {
                log.warn("ES 文档批量删除失败，chunk 起始={}", start, ex);
            }
        }
        return deleted;
    }

    /** 索引文档数，用于判断是否需要全量重建。 */
    @Override
    public long countAll() {
        try {
            return client.count(request -> request.index(writeIndexName)).count();
        } catch (Exception ex) {
            log.warn("ES 文档数量统计失败", ex);
            return 0L;
        }
    }

    // 一个分片内部按 1000 条一批写。
    private BatchResult syncSlice(List<Product> products) {
        int total = 0;
        Set<Long> failedIds = new LinkedHashSet<>();
        for (int start = 0; start < products.size(); start += SYNC_BATCH_SIZE) {
            int end = Math.min(start + SYNC_BATCH_SIZE, products.size());
            BatchResult result = syncBatchWithRetry(products.subList(start, end));
            total += result.total();
            failedIds.addAll(result.failedIds());
        }
        return new BatchResult(total, new ArrayList<>(failedIds));
    }

    /**
     * 单批 bulk，按 item 处理失败。429/503 是 ES 限流或节点压力，退避后只重试失败项；
     * 400 等映射错误不重试，避免把坏数据反复打进去。
     */
    private BatchResult syncBatchWithRetry(List<Product> batch) {
        List<Product> pending = new ArrayList<>(batch);
        Set<Long> failedIds = new LinkedHashSet<>();

        for (int attempt = 0; attempt <= bulkMaxRetries && !pending.isEmpty(); attempt++) {
            if (attempt > 0) {
                sleepQuietly(bulkRetryBackoffMillis * (1L << (attempt - 1)));
            }
            List<Product> retry = new ArrayList<>();
            try {
                BulkResponse response = client.bulk(buildBulkRequest(pending));
                if (response.errors()) {
                    Map<Long, Product> byId = new HashMap<>(pending.size());
                    pending.forEach(product -> byId.put(product.getId(), product));
                    for (BulkResponseItem item : response.items()) {
                        if (item.error() == null) {
                            continue;
                        }
                        Long id = parseId(item.id());
                        if (id == null) {
                            continue;
                        }
                        Product product = byId.get(id);
                        if (product != null && attempt < bulkMaxRetries && isRetryableStatus(item.status())) {
                            retry.add(product);
                        } else {
                            failedIds.add(id);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("ES bulk 请求失败，attempt={}，batchSize={}", attempt, pending.size(), ex);
                if (attempt < bulkMaxRetries) {
                    retry.addAll(pending);
                } else {
                    pending.forEach(product -> failedIds.add(product.getId()));
                }
            }
            pending = retry;
        }
        if (!pending.isEmpty()) {
            pending.forEach(product -> failedIds.add(product.getId()));
        }

        int total = batch.size();
        if (!failedIds.isEmpty()) {
            log.warn("ES 商品批量同步批次存在失败，批次大小={}，失败条目={}", total, failedIds.size());
        }
        return new BatchResult(total, new ArrayList<>(failedIds));
    }

    // 文档 id 用 productId，重复写是幂等的。
    private BulkRequest buildBulkRequest(List<Product> batch) {
        BulkRequest.Builder builder = new BulkRequest.Builder();
        for (Product product : batch) {
            ProductKeywordDocument document = ProductKeywordDocument.from(product, indexVersion);
            builder.operations(operation -> operation.index(index -> index
                    .index(writeIndexName)
                    .id(String.valueOf(product.getId()))
                    .document(document)));
        }
        return builder.build();
    }

    // 429/503 是限流或节点压力，可以退避重试。
    private static boolean isRetryableStatus(int status) {
        return status == 429 || status == 503;
    }

    // item.id() 是字符串，解析失败时忽略该条。
    private static Long parseId(String id) {
        if (id == null) {
            return null;
        }
        try {
            return Long.valueOf(id);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // 退避等待，保留中断标记。
    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(Math.max(0L, millis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** 单个 bulk 批次的结果。 */
    private record BatchResult(int total, List<Long> failedIds) {
    }

    private static final String INDEX_DEFINITION = """
            {
              "settings": {
                "number_of_shards": 1,
                "number_of_replicas": 0
              },
              "mappings": {
                "dynamic": "strict",
                "properties": {
                  "productId": {"type": "long"},
                  "productCode": {"type": "keyword"},
                  "name": {"type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart", "fields": {"keyword": {"type": "keyword"}}},
                  "brand": {"type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart", "fields": {"keyword": {"type": "keyword"}}},
                  "category": {"type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart", "fields": {"keyword": {"type": "keyword"}}},
                  "description": {"type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart"},
                  "specification": {"type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart"},
                  "updatedAt": {"type": "date"},
                  "contentHash": {"type": "keyword"},
                  "indexVersion": {"type": "keyword"}
                }
              },
              "aliases": {"product-keyword-read": {}}
            }
            """;

    /** ES 关键词文档结构；contentHash 用于判断内容是否变化。 */
    public record ProductKeywordDocument(
            Long productId,
            String productCode,
            String name,
            String brand,
            String category,
            String description,
            String specification,
            String updatedAt,
            String contentHash,
            String indexVersion
    ) {
        // 写入时计算关键词哈希，供下一轮比对。
        static ProductKeywordDocument from(Product product, String indexVersion) {
            return new ProductKeywordDocument(
                    product.getId(), product.getProductCode(), product.getName(), product.getBrand(),
                    product.getCategory(), product.getDescription(), product.getSpecification(),
                    product.getUpdatedAt() == null ? null : product.getUpdatedAt().toString(),
                    ProductIndexContent.keywordHash(product), indexVersion);
        }
    }
}
