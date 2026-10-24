package com.leego.service.impl;

import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.service.EsService;
import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import co.elastic.clients.elasticsearch._types.query_dsl.TextQueryType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.StringReader;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class EsServiceImpl implements EsService {
    /** 单次 bulk 的商品条数上限，避免全量商品压进一个请求导致超时。 */
    private static final int SYNC_BATCH_SIZE = 1000;

    private final ElasticsearchClient client;
    private final String readAlias;
    private final String writeIndexName;
    private final String indexVersion;

    public EsServiceImpl(
            ElasticsearchClient client,
            @Value("${leego.rag.keyword-read-alias:product-keyword-read}") String readAlias,
            @Value("${leego.rag.keyword-index-name:product-keyword-v1}") String writeIndexName,
            @Value("${leego.rag.keyword-index-version:product-keyword-v1}") String indexVersion
    ) {
        this.client = client;
        this.readAlias = readAlias;
        this.writeIndexName = writeIndexName;
        this.indexVersion = indexVersion;
    }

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

    @Override
    public void syncProducts(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return;
        }
        int total = products.size();
        boolean hasErrors = false;
        int batchCount = 0;
        for (int start = 0; start < total; start += SYNC_BATCH_SIZE) {
            int end = Math.min(start + SYNC_BATCH_SIZE, total);
            List<Product> batch = products.subList(start, end);
            BulkRequest.Builder request = new BulkRequest.Builder();
            for (Product product : batch) {
                ProductKeywordDocument document = ProductKeywordDocument.from(product, indexVersion);
                request.operations(operation -> operation.index(index -> index
                        .index(writeIndexName)
                        .id(String.valueOf(product.getId()))
                        .document(document)));
            }
            try {
                var response = client.bulk(request.build());
                batchCount++;
                if (response.errors()) {
                    hasErrors = true;
                    log.warn("ES 商品批量同步批次 {}-{} 存在失败条目", start + 1, end);
                } else {
                    log.debug("ES 商品批量同步批次 {}-{} 完成", start + 1, end);
                }
            } catch (Exception ex) {
                throw new IllegalStateException(
                        "ES 商品批量同步失败，批次 " + (start + 1) + "-" + end, ex);
            }
        }
        if (hasErrors) {
            log.warn("ES 商品批量同步完成，但存在失败条目，count={}，批次数={}", total, batchCount);
        } else {
            log.info("ES 商品批量同步完成，count={}，批次数={}", total, batchCount);
        }
    }

    @Override
    public void ensureIndexAndSync(List<Product> products) {
        try {
            if (!client.indices().exists(request -> request.index(writeIndexName)).value()) {
                client.indices().create(request -> request
                        .index(writeIndexName)
                        .withJson(new StringReader(INDEX_DEFINITION)));
                log.info("已创建 ES 关键词索引与别名：{}", writeIndexName);
            }
            syncProducts(products);
        } catch (Exception ex) {
            throw new IllegalStateException("ES 关键词索引初始化失败", ex);
        }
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
        static ProductKeywordDocument from(Product product, String indexVersion) {
            return new ProductKeywordDocument(
                    product.getId(), product.getProductCode(), product.getName(), product.getBrand(),
                    product.getCategory(), product.getDescription(), product.getSpecification(),
                    product.getUpdatedAt() == null ? null : product.getUpdatedAt().toString(),
                    null, indexVersion);
        }
    }
}
