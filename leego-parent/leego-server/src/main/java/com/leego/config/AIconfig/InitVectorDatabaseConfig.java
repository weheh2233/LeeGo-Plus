package com.leego.config.AIconfig;

import cn.hutool.crypto.SecureUtil;
import com.leego.entity.Product;
import com.leego.entity.ProductIndexState;
import com.leego.mapper.ProductIndexStateMapper;
import com.leego.mapper.ProductMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @deprecated 向量索引同步已由 {@link com.leego.index.ProductIndexSyncScheduler}
 * 统一接管（首跑全量 + 5 分钟增量 + 每小时对账）。本类不再注册为 Bean，
 * 仅暂时保留代码便于对照，后续确认无用后删除。
 */
@Deprecated
@Slf4j
public class InitVectorDatabaseConfig {

    private static final int MAX_EMBEDDING_BATCH_SIZE = 10;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private ProductIndexStateMapper productIndexStateMapper;

    @Value("${leego.rag.index-version}")
    private String indexVersion;

    @Value("${spring.ai.dashscope.embedding.options.model}")
    private String embeddingModel;

    public void init() {
        List<Product> needReindex = productMapper.selectNeedReindex(indexVersion, embeddingModel);
        int totalProductCount = productMapper.count();
        if (needReindex.isEmpty()) {
            log.info("所有商品向量索引已是最新，总商品数: {}", totalProductCount);
            return;
        }

        List<Document> documents = new ArrayList<>(needReindex.size());
        Map<Long, String> contentHashes = new HashMap<>(needReindex.size());
        for (Product product : needReindex) {
            contentHashes.put(product.getId(), computeContentHash(product));
            documents.add(buildDocument(product));
        }

        for (int start = 0; start < documents.size(); start += MAX_EMBEDDING_BATCH_SIZE) {
            int end = Math.min(start + MAX_EMBEDDING_BATCH_SIZE, documents.size());
            List<Document> documentBatch = documents.subList(start, end);
            List<Product> productBatch = needReindex.subList(start, end);

            try {
                vectorStore.add(documentBatch);
                markIndexSucceeded(productBatch, contentHashes);
                log.info("向量索引批次 {}-{} 写入成功", start + 1, end);
            } catch (Exception e) {
                log.error("向量索引批次 {}-{} 写入失败", start + 1, end, e);
                markIndexFailed(productBatch, contentHashes, e);
                return;
            }
        }

        log.info("向量索引初始化完成，重建商品数: {}, 总商品数: {}", needReindex.size(), totalProductCount);
    }

    private Document buildDocument(Product product) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("productId", product.getId());
        metadata.put("brand", nullToEmpty(product.getBrand()));
        metadata.put("category", nullToEmpty(product.getCategory()));
        metadata.put("indexVersion", indexVersion);

        return Document.builder()
                .id(String.valueOf(product.getId()))
                .metadata(metadata)
                .text(buildSemanticText(product))
                .build();
    }

    private void markIndexSucceeded(List<Product> products, Map<Long, String> contentHashes) {
        for (Product product : products) {
            upsertState(product, contentHashes.get(product.getId()), 1, null);
        }
    }

    private void markIndexFailed(
            List<Product> products,
            Map<Long, String> contentHashes,
            Exception cause
    ) {
        String errorMessage = cause.getMessage() != null
                ? cause.getMessage()
                : cause.getClass().getSimpleName();

        for (Product product : products) {
            upsertState(product, contentHashes.get(product.getId()), 0, errorMessage);
        }
    }

    private void upsertState(Product product, String contentHash, int status, String errorMessage) {
        ProductIndexState state = ProductIndexState.builder()
                .productId(product.getId())
                .contentHash(contentHash)
                .indexVersion(indexVersion)
                .embeddingModel(embeddingModel)
                .indexedAt(LocalDateTime.now())
                .status(status)
                .errorMessage(errorMessage)
                .build();

        try {
            productIndexStateMapper.upsert(state);
        } catch (Exception e) {
            log.error("更新商品索引状态失败，productId={}", product.getId(), e);
        }
    }

    private String buildSemanticText(Product product) {
        // 规格参数通常包含大量型号和数字，容易干扰商品语义；描述保留用于补充用途和场景信息。
        return String.join("\n",
                "商品名称: " + nullToEmpty(product.getName()),
                "品牌: " + nullToEmpty(product.getBrand()),
                "分类: " + nullToEmpty(product.getCategory()),
                "商品描述: " + nullToEmpty(product.getDescription())
        );
    }

    private String computeContentHash(Product product) {
        return SecureUtil.md5(buildSemanticText(product));
    }

    private String nullToEmpty(String value) {
        return value != null ? value : "";
    }
}
