package com.leego.service.impl;

import com.leego.entity.Product;
import com.leego.exception.IndexSyncAbortedException;
import com.leego.index.IndexSyncLock;
import com.leego.index.ProductIndexContent;
import com.leego.index.ProductIndexSyncProperties;
import com.leego.index.ProductVectorIndexService;
import com.leego.index.SyncResult;
import com.leego.mapper.ProductMapper;
import com.leego.service.EsService;
import com.leego.service.EsService.EsDocState;
import com.leego.service.ProductIndexSyncService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 商品索引同步：写操作推 id 到 Redis 集合，30 秒消费；启动和每小时按哈希 + id 差集对账。 */
@Slf4j
@Service
public class ProductIndexSyncServiceImpl implements ProductIndexSyncService {

    private static final int ID_CHUNK_SIZE = 1_000;

    private final ProductMapper productMapper;
    private final EsService esService;
    private final ProductVectorIndexService vectorIndexService;
    private final IndexSyncLock indexSyncLock;
    private final StringRedisTemplate redisTemplate;
    private final ProductIndexSyncProperties properties;
    private final String indexVersion;
    private final String embeddingModel;
    private final String keywordIndexVersion;

    public ProductIndexSyncServiceImpl(
            ProductMapper productMapper,
            EsService esService,
            ProductVectorIndexService vectorIndexService,
            IndexSyncLock indexSyncLock,
            StringRedisTemplate redisTemplate,
            ProductIndexSyncProperties properties,
            @Value("${leego.rag.index-version}") String indexVersion,
            @Value("${spring.ai.dashscope.embedding.options.model}") String embeddingModel,
            @Value("${leego.rag.keyword-index-version:product-keyword-v1}") String keywordIndexVersion
    ) {
        this.productMapper = productMapper;
        this.esService = esService;
        this.vectorIndexService = vectorIndexService;
        this.indexSyncLock = indexSyncLock;
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.indexVersion = indexVersion;
        this.embeddingModel = embeddingModel;
        this.keywordIndexVersion = keywordIndexVersion;
    }

    @Override
    public void enqueueProductChanged(Long productId) {
        if (!properties.isEnabled() || productId == null) {
            return;
        }
        redisTemplate.opsForSet().add(properties.getPendingKey(), String.valueOf(productId));
    }

    @Override
    public void drainPending() {
        runWithLock("drain", this::drainPendingInternal);
    }

    @Override
    public void reconcile() {
        runWithLock("reconcile", this::reconcileInternal);
    }

    private void runWithLock(String job, Runnable action) {
        if (!properties.isEnabled()) {
            return;
        }
        Duration ttl = Duration.ofSeconds(Math.max(60L, properties.getLockTtlSeconds()));
        String token;
        try {
            token = indexSyncLock.acquire(properties.getLockKey(), ttl);
        } catch (Exception ex) {
            log.error("商品索引同步获取 Redis 锁失败，job={}", job, ex);
            return;
        }
        if (token == null) {
            log.info("商品索引同步跳过：锁已被持有，job={}", job);
            return;
        }

        boolean keepLock = false;
        try {
            action.run();
        } catch (IndexSyncAbortedException ex) {
            keepLock = true;
            log.error("商品索引同步中止，job={}；保留锁至 TTL 过期", job, ex);
        } catch (Exception ex) {
            log.error("商品索引同步失败，job={}", job, ex);
        } finally {
            if (!keepLock) {
                try {
                    indexSyncLock.release(properties.getLockKey(), token);
                } catch (Exception ex) {
                    log.warn("释放商品索引同步锁失败，将在 TTL 后过期，job={}", job, ex);
                }
            }
        }
    }

    private void drainPendingInternal() {
        Set<Long> pending = readPendingIds();
        if (pending.isEmpty()) {
            return;
        }
        List<Long> ids = pending.stream()
                .limit(Math.max(1, properties.getDrainBatchSize()))
                .toList();

        List<Product> products = loadProductsByIds(ids);
        Map<Long, Product> byId = new LinkedHashMap<>();
        products.forEach(product -> byId.put(product.getId(), product));

        Set<Long> missing = new LinkedHashSet<>(ids);
        missing.removeAll(byId.keySet());

        boolean esReady = ensureEsIndex();
        boolean vectorReady = ensureVectorIndex();
        Set<Long> failed = new LinkedHashSet<>();

        List<Product> existing = new ArrayList<>(byId.values());
        if (!existing.isEmpty()) {
            if (vectorReady) {
                failed.addAll(vectorIndexService.indexProducts(existing).failedIds());
            } else {
                failed.addAll(byId.keySet());
            }
            if (esReady) {
                failed.addAll(esService.syncProducts(existing).failedIds());
            } else {
                failed.addAll(byId.keySet());
            }
        }

        if (!missing.isEmpty()) {
            if (vectorReady) {
                vectorIndexService.deleteByIds(missing);
            } else {
                failed.addAll(missing);
            }
            if (esReady) {
                esService.deleteByIds(missing);
            } else {
                failed.addAll(missing);
            }
        }

        Set<Long> succeeded = new LinkedHashSet<>(ids);
        succeeded.removeAll(failed);
        removePending(succeeded);

        log.info("商品索引待同步处理完成 - ids={}, existing={}, missing={}, failed={}",
                ids.size(), existing.size(), missing.size(), failed.size());
    }

    private void reconcileInternal() {
        List<Product> all = productMapper.selectAll();
        if (all.isEmpty()) {
            log.warn("商品表为空，跳过索引对账，避免误删索引数据");
            return;
        }
        Set<Long> active = idsOf(all);

        boolean esReady = ensureEsIndex();
        boolean vectorReady = ensureVectorIndex();
        int esWritten = 0;
        int vectorWritten = 0;

        if (esReady) {
            try {
                Map<Long, EsDocState> docs = esService.scanAllDocStates(properties.getEsScanPageSize());
                Set<Long> ghosts = new LinkedHashSet<>(docs.keySet());
                ghosts.removeAll(active);
                if (!ghosts.isEmpty()) {
                    esService.deleteByIds(ghosts);
                    log.info("ES 对账删除幽灵文档 {}", ghosts.size());
                }

                List<Product> changed = new ArrayList<>();
                for (Product product : all) {
                    EsDocState doc = docs.get(product.getId());
                    if (doc == null
                            || !ProductIndexContent.keywordHash(product).equals(doc.contentHash())
                            || !keywordIndexVersion.equals(doc.indexVersion())) {
                        changed.add(product);
                    }
                }
                if (!changed.isEmpty()) {
                    SyncResult result = changed.size() > properties.getReconcileParallelThreshold()
                            ? esService.syncProductsParallel(changed)
                            : esService.syncProducts(changed);
                    esWritten = result.succeeded();
                    addPending(result.failedIds());
                }
            } catch (IndexSyncAbortedException ex) {
                throw ex;
            } catch (Exception ex) {
                log.error("ES 对账失败，本轮跳过 ES 部分", ex);
            }
        }

        if (vectorReady) {
            try {
                Set<Long> vecIds = vectorIndexService.findAllProductIds(properties.getRedisScanPageSize());
                Set<Long> ghosts = new LinkedHashSet<>(vecIds);
                ghosts.removeAll(active);
                if (!ghosts.isEmpty()) {
                    vectorIndexService.deleteByIds(ghosts);
                    log.info("向量对账删除幽灵文档 {}", ghosts.size());
                }

                List<Product> changed = productMapper.selectNeedReindex(indexVersion, embeddingModel);
                Set<Long> missing = new LinkedHashSet<>(active);
                missing.removeAll(vecIds);
                List<Product> toIndex = mergeById(changed,
                        missing.isEmpty() ? List.of() : loadProductsByIds(missing));
                if (!toIndex.isEmpty()) {
                    SyncResult result = toIndex.size() > properties.getReconcileParallelThreshold()
                            ? vectorIndexService.indexProductsParallel(toIndex)
                            : vectorIndexService.indexProducts(toIndex);
                    vectorWritten = result.succeeded();
                    addPending(result.failedIds());
                }
            } catch (IndexSyncAbortedException ex) {
                throw ex;
            } catch (Exception ex) {
                log.error("向量对账失败，本轮跳过向量部分", ex);
            }
        }

        Set<Long> stalePending = readPendingIds();
        stalePending.removeAll(active);
        removePending(stalePending);

        log.info("商品索引对账完成 - active={}, esWritten={}, vectorWritten={}",
                active.size(), esWritten, vectorWritten);
    }

    private boolean ensureEsIndex() {
        try {
            esService.ensureIndexExists();
            return true;
        } catch (Exception ex) {
            log.error("ES 索引不可用，跳过本轮 ES 同步", ex);
            return false;
        }
    }

    private boolean ensureVectorIndex() {
        return vectorIndexService.ensureIndexExists();
    }

    private List<Product> loadProductsByIds(Collection<Long> ids) {
        List<Product> result = new ArrayList<>();
        List<Long> list = new ArrayList<>(ids);
        for (int start = 0; start < list.size(); start += ID_CHUNK_SIZE) {
            List<Long> chunk = list.subList(start, Math.min(start + ID_CHUNK_SIZE, list.size()));
            if (!chunk.isEmpty()) {
                result.addAll(productMapper.selectBatchIds(chunk));
            }
        }
        return result;
    }

    private List<Product> mergeById(List<Product> first, List<Product> second) {
        Map<Long, Product> merged = new LinkedHashMap<>();
        first.forEach(product -> merged.put(product.getId(), product));
        second.forEach(product -> merged.putIfAbsent(product.getId(), product));
        return new ArrayList<>(merged.values());
    }

    private Set<Long> idsOf(List<Product> products) {
        Set<Long> ids = new LinkedHashSet<>();
        products.forEach(product -> ids.add(product.getId()));
        return ids;
    }

    // ES/Redis 写失败的 id 留在集合里，下一轮继续重试。
    private Set<Long> readPendingIds() {
        Set<String> members = redisTemplate.opsForSet().members(properties.getPendingKey());
        if (members == null || members.isEmpty()) {
            return new LinkedHashSet<>();
        }
        Set<Long> ids = new LinkedHashSet<>();
        Set<String> invalid = new LinkedHashSet<>();
        for (String member : members) {
            try {
                ids.add(Long.valueOf(member));
            } catch (NumberFormatException ex) {
                invalid.add(member);
            }
        }
        if (!invalid.isEmpty()) {
            redisTemplate.opsForSet().remove(properties.getPendingKey(), invalid.toArray());
        }
        return ids;
    }

    private void addPending(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        redisTemplate.opsForSet().add(properties.getPendingKey(),
                ids.stream().map(String::valueOf).toArray(String[]::new));
    }

    private void removePending(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        redisTemplate.opsForSet().remove(properties.getPendingKey(),
                ids.stream().map(String::valueOf).toArray());
    }
}
