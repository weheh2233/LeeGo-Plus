package com.leego.index;

import com.leego.entity.Product;
import com.leego.entity.ProductIndexState;
import com.leego.exception.IndexSyncAbortedException;
import com.leego.mapper.ProductIndexStateMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Redis 向量库读写：批量 embedding 写入、扫描全部 productId、按 id 删除，并维护 product_index_state。 */
@Slf4j
@Service
public class ProductVectorIndexService {

    private static final int EMBEDDING_BATCH_SIZE = 10;
    private static final int DELETE_CHUNK_SIZE = 500;

    private final VectorStore vectorStore;
    private final JedisPooled jedisPooled;
    private final ProductIndexStateMapper productIndexStateMapper;
    private final ExecutorService productIndexExecutor;
    private final String indexName;
    private final String vectorPrefix;
    private final String indexVersion;
    private final String embeddingModel;
    private final int syncThreads;
    private final long fullSyncTimeoutSeconds;

    public ProductVectorIndexService(
            VectorStore vectorStore,
            JedisPooled jedisPooled,
            ProductIndexStateMapper productIndexStateMapper,
            @Qualifier("productIndexExecutor") ExecutorService productIndexExecutor,
            @Value("${spring.ai.vectorstore.redis.index-name:custom-index}") String indexName,
            @Value("${spring.ai.vectorstore.redis.prefix:custom-prefix}") String vectorPrefix,
            @Value("${leego.rag.index-version}") String indexVersion,
            @Value("${spring.ai.dashscope.embedding.options.model}") String embeddingModel,
            ProductIndexSyncProperties properties
    ) {
        this.vectorStore = vectorStore;
        this.jedisPooled = jedisPooled;
        this.productIndexStateMapper = productIndexStateMapper;
        this.productIndexExecutor = productIndexExecutor;
        this.indexName = indexName;
        this.vectorPrefix = vectorPrefix;
        this.indexVersion = indexVersion;
        this.embeddingModel = embeddingModel;
        this.syncThreads = Math.max(1, properties.getThreads());
        this.fullSyncTimeoutSeconds = Math.max(1L, properties.getFullSyncTimeoutSeconds());
    }

    /** 索引不存在时不重建、不清 Redis，跳过向量同步等重启初始化。 */
    public boolean ensureIndexExists() {
        try {
            List<String> indexes = new ArrayList<>(); // Initialize the list
            indexes.addAll(jedisPooled.ftList()); // Add all index names to the list
            if (indexes != null && indexes.contains(indexName)) {
                return true;
            }
            log.warn("Redis 向量索引 {} 不存在，跳过向量同步；重启应用可触发初始化", indexName);
            return false;
        } catch (Exception ex) {
            log.warn("Redis 向量索引状态检查失败，index={}", indexName, ex);
            return false;
        }
    }

    /** 串行写入，供 5 分钟增量使用。 */
    public SyncResult indexProducts(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return SyncResult.empty();
        }
        if (!ensureIndexExists()) {
            return SyncResult.failed(idsOf(products));
        }
        return indexProductsInternal(products);
    }

    /** 分片并行写入，供首次全量/重建使用。 */
    public SyncResult indexProductsParallel(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return SyncResult.empty();
        }
        if (!ensureIndexExists()) {
            return SyncResult.failed(idsOf(products));
        }

        int batchCount = (products.size() + EMBEDDING_BATCH_SIZE - 1) / EMBEDDING_BATCH_SIZE;
        int parts = Math.min(batchCount, syncThreads);
        List<Callable<SyncResult>> tasks = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            int from = i * products.size() / parts;
            int to = (i + 1) * products.size() / parts;
            List<Product> slice = List.copyOf(products.subList(from, to));
            tasks.add(() -> indexProductsInternal(slice));
        }

        List<Future<SyncResult>> futures;
        try {
            futures = productIndexExecutor.invokeAll(tasks, fullSyncTimeoutSeconds, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IndexSyncAbortedException("向量全量同步被中断", ex);
        }

        int total = 0;
        int succeeded = 0;
        List<Long> failedIds = new ArrayList<>();
        for (Future<SyncResult> future : futures) {
            if (future.isCancelled()) {
                throw new IndexSyncAbortedException("向量全量同步超时，仍有分片未完成");
            }
            try {
                SyncResult result = future.get();
                total += result.total();
                succeeded += result.succeeded();
                failedIds.addAll(result.failedIds());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IndexSyncAbortedException("向量全量同步被中断", ex);
            } catch (ExecutionException ex) {
                throw new IndexSyncAbortedException("向量全量同步分片失败", ex.getCause());
            }
        }

        if (failedIds.isEmpty()) {
            log.info("向量全量同步完成，count={}，分片数={}", total, parts);
        } else {
            log.warn("向量全量同步完成但存在失败，count={}，失败条目={}，分片数={}",
                    total, failedIds.size(), parts);
        }
        return new SyncResult(total, succeeded, failedIds);
    }

    // 单个分片内部按 10 条一批写，某批失败不影响后续批次。
    private SyncResult indexProductsInternal(List<Product> products) {
        int succeeded = 0;
        List<Long> failedIds = new ArrayList<>();
        for (int start = 0; start < products.size(); start += EMBEDDING_BATCH_SIZE) {
            int end = Math.min(start + EMBEDDING_BATCH_SIZE, products.size());
            List<Product> batch = products.subList(start, end);
            if (indexBatch(batch)) {
                succeeded += batch.size();
            } else {
                batch.forEach(product -> failedIds.add(product.getId()));
            }
        }
        return new SyncResult(products.size(), succeeded, failedIds);
    }

    // 单批 embedding 写 Redis，成功后更新状态表。
    private boolean indexBatch(List<Product> batch) {
        Map<Long, String> contentHashes = new LinkedHashMap<>(batch.size());
        List<Document> documents = new ArrayList<>(batch.size());
        for (Product product : batch) {
            contentHashes.put(product.getId(), ProductIndexContent.semanticHash(product));
            documents.add(buildDocument(product));
        }
        try {
            vectorStore.add(documents);
            upsertState(batch, contentHashes, 1, null);
            return true;
        } catch (Exception ex) {
            log.error("向量索引批次写入失败，count={}", batch.size(), ex);
            upsertState(batch, contentHashes, 0, errorMessage(ex));
            return false;
        }
    }

    // 状态表记录成功/失败，失败的行下一轮会被重新捞取。
    private void upsertState(List<Product> products,
                             Map<Long, String> contentHashes,
                             int status,
                             String errorMessage) {
        LocalDateTime now = LocalDateTime.now();
        List<ProductIndexState> states = new ArrayList<>(products.size());
        for (Product product : products) {
            states.add(ProductIndexState.builder()
                    .productId(product.getId())
                    .contentHash(contentHashes.get(product.getId()))
                    .indexVersion(indexVersion)
                    .embeddingModel(embeddingModel)
                    .indexedAt(now)
                    .status(status)
                    .errorMessage(errorMessage)
                    .build());
        }
        try {
            productIndexStateMapper.batchUpsert(states);
        } catch (Exception ex) {
            // 商品可能在同步期间被删除，外键会拒绝写入；对账会清理对应的派生文档。
            log.error("更新商品索引状态失败，count={}", states.size(), ex);
        }
    }

    /**
     * 扫描全部向量文档的 productId。
     * <p>用 SCAN 而不是 FT.SEARCH 深分页：Redis Stack 的 MAXSEARCHRESULTS 默认 10000，
     * 商品超过 1 万时 LIMIT offset 会直接返回空页，导致尾部商品每轮都被当成缺失。</p>
     */
    public Set<Long> findAllProductIds(int pageSize) {
        if (!ensureIndexExists()) {
            throw new IllegalStateException("Redis 向量索引不可用，无法扫描");
        }
        Set<Long> result = new LinkedHashSet<>();
        String cursor = "0";
        ScanParams params = new ScanParams()
                .match(vectorPrefix + "*")
                .count(Math.max(1, pageSize));
        do {
            ScanResult<String> page;
            try {
                page = jedisPooled.scan(cursor, params);
            } catch (Exception ex) {
                throw new IllegalStateException("Redis 向量索引扫描失败", ex);
            }
            for (String key : page.getResult()) {
                if (key.length() <= vectorPrefix.length()) {
                    continue;
                }
                Long productId = parseProductId(key.substring(vectorPrefix.length()));
                if (productId != null) {
                    result.add(productId);
                }
            }
            cursor = page.getCursor();
        } while (!"0".equals(cursor));
        return result;
    }

    /** 按商品 id 删除向量文档；只删传入的 id，不做任何全量清除。 */
    public int deleteByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return 0;
        }
        if (!ensureIndexExists()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>(productIds);
        int deleted = 0;
        for (int start = 0; start < ids.size(); start += DELETE_CHUNK_SIZE) {
            List<Long> chunk = ids.subList(start, Math.min(start + DELETE_CHUNK_SIZE, ids.size()));
            try {
                vectorStore.delete(chunk.stream().map(String::valueOf).toList());
                deleted += chunk.size();
            } catch (Exception ex) {
                log.warn("向量文档批量删除失败，chunk 起始={}", start, ex);
            }
        }
        return deleted;
    }

    // 向量文本只包含名称/品牌/分类/描述。
    private Document buildDocument(Product product) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("productId", product.getId());
        metadata.put("brand", ProductIndexContent.nullToEmpty(product.getBrand()));
        metadata.put("category", ProductIndexContent.nullToEmpty(product.getCategory()));
        metadata.put("indexVersion", indexVersion);

        return Document.builder()
                .id(String.valueOf(product.getId()))
                .metadata(metadata)
                .text(ProductIndexContent.semanticText(product))
                .build();
    }

    // 提取商品 id，便于失败结果复用。
    private static List<Long> idsOf(List<Product> products) {
        List<Long> ids = new ArrayList<>(products.size());
        products.forEach(product -> ids.add(product.getId()));
        return ids;
    }

    // 失败原因落库，便于排查。
    private static String errorMessage(Exception ex) {
        return ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
    }

    // 数值字段可能返回 "123" 或 "123.0"，统一用 BigDecimal 解析。
    private static Long parseProductId(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.toString().trim()).longValue();
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
