package com.leego.service.impl;

import cn.hutool.crypto.SecureUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.dto.AISearchRequest;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.AISearchResult;
import com.leego.records.CandidateCacheItem;
import com.leego.records.CandidateCachePayload;
import com.leego.records.ProductInfo;
import com.leego.service.AIShopSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AI商品混合检索服务实现
 *
 * P1改造目标:
 * - 关键词召回(MySQL FULLTEXT) + 向量召回(Redis Vector Store)
 * - RRF融合去重
 * - 业务重排(名称/品牌/预算/报价完整度)
 * - 回查MySQL返回真实productId
 * - 搜索阶段生成模型调用次数 = 0
 */
@Slf4j
@Service
public class AIShopSearchServiceImpl implements AIShopSearchService {

    private final ProductMapper productMapper;
    private final PlatformPriceMapper platformPriceMapper;
    private final UserSearchRecordMapper searchRecordMapper;
    private final VectorStore vectorStore;
    private final EmbeddingModel embeddingModel;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;


    public AIShopSearchServiceImpl(
            ProductMapper productMapper,
            PlatformPriceMapper platformPriceMapper,
            UserSearchRecordMapper searchRecordMapper,
            VectorStore vectorStore,
            @Qualifier("dashscopeEmbeddingModel") EmbeddingModel embeddingModel,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper
    ) {
        this.productMapper = productMapper;
        this.platformPriceMapper = platformPriceMapper;
        this.searchRecordMapper = searchRecordMapper;
        this.vectorStore = vectorStore;
        this.embeddingModel = embeddingModel;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    // ==================== 配置常量 ====================
    private static final int KEYWORD_TOP_K = 20;
    private static final int VECTOR_TOP_K = 20;
    private static final int FINAL_TOP_N = 3;
    /**
     * 采用 topK 召回后交给 RRF 和业务重排处理，避免较高阈值把向量路候选全部过滤掉。
     * 如需收紧召回，可通过 leego.rag.vector-threshold 配置，并保持 0~1 范围。
     */
    @Value("${leego.rag.vector-threshold:0.0}")
    private double vectorThreshold;
    private static final int RRF_K = 60;

    // 版本控制
    @Value("${leego.rag.index-version}")
    private  String INDEX_VERSION ;
    private static final String RANKER_VERSION = "ranker-v1";

    @Value("${leego.rag.search-cache.enabled:true}")
    private boolean searchCacheEnabled;
    @Value("${leego.rag.search-cache.ttl-seconds:300}")
    private long searchCacheTtlSeconds;
    private static final String CANDIDATE_CACHE_PREFIX = "leego:search:candidates:v1";//商品向量索引版本

    private static final String RETRIEVAL_VERSION = "retrieval-v1";//关键词召回、向量召回、RRF 版本
    // 缓存TTL

    @Override
    public AISearchResult search(AISearchRequest request, Long userId) {
        String traceId = UUID.randomUUID().toString().substring(0, 8);
        log.info("[{}] 搜索开始 - keyword: {}, budget: {}, userId: {}",
            traceId, request.getKeyword(), request.getBudget(), userId);

        long startTime = System.currentTimeMillis();

        // 1. 查询规范化：
        String normalizedQuery = normalizeQuery(request.getKeyword());
        if (normalizedQuery.isBlank()) {
            log.warn("[{}] 规范化后查询为空", traceId);
            return new AISearchResult(null, Collections.emptyList());
        }


    //生成key
        String candidateCacheKey = generateCandidateCacheKey(normalizedQuery);
        // 2. 优先读取关键词召回、向量召回和 RRF 融合后的候选缓存。
        // 候选缓存不包含预算，命中后仍然要执行本次请求的业务重排。
        List<ScoredProduct> fusedCandidates = getCachedCandidates(candidateCacheKey, traceId);


            //未命中：走正常流程
            // 3. 双路召回
        if (fusedCandidates == null) {
            long recallStart = System.currentTimeMillis();

            List<ScoredProduct> keywordCandidates = keywordRecall(normalizedQuery, traceId);
            List<ScoredProduct> vectorCandidates = vectorRecall(normalizedQuery, traceId);


            log.info("[{}] 召回完成 - 关键词: {}, 向量: {}, 耗时: {}ms",
                    traceId, keywordCandidates.size(), vectorCandidates.size(),
                    System.currentTimeMillis() - recallStart);

            // 4. RRF 融合
            long fusionStart = System.currentTimeMillis();
            fusedCandidates = rrfFusion(keywordCandidates, vectorCandidates);
            log.info("[{}] RRF融合完成 - 候选数: {}, 耗时: {}ms",
                    traceId, fusedCandidates.size(), System.currentTimeMillis() - fusionStart);
            cacheCandidates(candidateCacheKey, fusedCandidates, traceId);
        }




        // 5. 业务重排：当前业务加分策略只是很浅的很普通的加分策略，后面还要专门修改
        long rerankStart = System.currentTimeMillis();
        List<RankedProduct> rerankedProducts = businessRerank(
            fusedCandidates, normalizedQuery, request.getBudget(), traceId);
        log.info("[{}] 业务重排完成 - 候选数: {}, 耗时: {}ms",
            traceId, rerankedProducts.size(), System.currentTimeMillis() - rerankStart);

        // 6. 取 Top N 并回查 MySQL
        long hydrateStart = System.currentTimeMillis();
        List<Long> topProductIds = rerankedProducts.stream()
            .limit(FINAL_TOP_N)
            .map(RankedProduct::getProductId)
            .collect(Collectors.toList());

        if (topProductIds.isEmpty()) {
            log.warn("[{}] 重排后无结果", traceId);
            return new AISearchResult(null, Collections.emptyList());
        }

        List<ProductInfo> products = hydrateProducts(topProductIds, rerankedProducts);
        log.info("[{}] MySQL回查完成 - 耗时: {}ms", traceId, System.currentTimeMillis() - hydrateStart);

        // 7. 构建响应
        String queryId = "q_" + UUID.randomUUID().toString().replace("-", "");
        AISearchResult result = new AISearchResult(queryId, products);

        // 8. 保存搜索历史(userId可为null,表示未登录搜索)
        if (userId != null) {
            saveSearchHistory(userId, queryId, normalizedQuery, request.getBudget(), topProductIds);
        }

        long totalTime = System.currentTimeMillis() - startTime;
        log.info("[{}] 搜索完成 - 返回 {} 个结果，总耗时: {}ms", traceId, products.size(), totalTime);

        return result;
    }

    /**
     * 查询规范化
     * - 去除多余空白、标点
     * - 同义词映射
     * - budget/gender 不进入向量文本
     */
    private String normalizeQuery(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return "";
        }

        // 去除多余空白和标点
        String normalized = keyword.trim()
            .replaceAll("[\\s\\p{Punct}]+", " ")
            .toLowerCase();

        // 同义词映射(可扩展为配置文件)
        normalized = normalized
            .replace("跑步鞋", "跑鞋")
            .replace("降噪耳机", "主动降噪耳机");

        return normalized.trim();
    }

//    /**
//     * 预算分桶(避免每个具体预算值产生不同缓存)
//     */
//    private String getBudgetBucket(Double budget) {
//        if (budget == null) return "any";
//        if (budget <= 500) return "500";
//        if (budget <= 1000) return "1000";
//        if (budget <= 2000) return "2000";
//        if (budget <= 5000) return "5000";
//        return "5000+";
//    }

    /**
     * 关键词召回(MySQL FULLTEXT)
     */
    private List<ScoredProduct> keywordRecall(String normalizedQuery, String traceId) {
        if (normalizedQuery.isBlank()) {
            return Collections.emptyList();
        }


        try {
            String keywordQuery = expandKeywordQuery(normalizedQuery);
            List<ProductKeywordHit> products = productMapper.fullTextSearch(keywordQuery, KEYWORD_TOP_K);
            return products.stream()
                .map(hit -> new ScoredProduct(hit.getProductId(), hit.getRelevance(), "keyword"))
                .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("[{}] 关键词召回失败", traceId, e);
            return Collections.emptyList();
        }
    }

    /**
     * 只扩展关键词召回，不改变向量查询和后续业务匹配使用的规范化查询。
     */
    private String expandKeywordQuery(String normalizedQuery) {
        List<String> terms = new ArrayList<>();
        terms.add(normalizedQuery);

        if (normalizedQuery.contains("iphone")) {
            terms.add("苹果手机");
        }
        if (normalizedQuery.contains("apple")) {
            terms.add("苹果");
        }
        if (normalizedQuery.contains("跑鞋")) {
            terms.add("跑步鞋");
        }
        if (normalizedQuery.contains("主动降噪耳机")) {
            terms.add("降噪耳机");
        }

        return String.join(" ", terms);
    }

    /**
     * 向量召回(Embedding + Redis Vector Store)
     */
    private List<ScoredProduct> vectorRecall(String normalizedQuery, String traceId) {
        if (normalizedQuery.isBlank()) {
            return Collections.emptyList();
        }

        try {
            SearchRequest searchRequest = SearchRequest.builder()
                .query(normalizedQuery)
                .topK(VECTOR_TOP_K)
                .similarityThreshold(vectorThreshold)
                .build();
            // 用户问题向量化由 Spring AI 的 RedisVectorStore 在 similaritySearch() 内部完成。
            List<Document> docs = vectorStore.similaritySearch(searchRequest);

            return docs.stream()
                .filter(doc -> doc.getMetadata().containsKey("productId"))
                .map(doc -> {
                    Long productId = Long.parseLong(doc.getMetadata().get("productId").toString());
                    Double score = doc.getScore() != null ? doc.getScore() : 0.0;
                    return new ScoredProduct(productId, score, "vector");
                })
                .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("[{}] 向量召回失败", traceId, e);
            return Collections.emptyList();
        }
    }

    /**
     * RRF融合(Reciprocal Rank Fusion)
     * rrfScore = Σ 1/(k + rank)
     */
    private List<ScoredProduct> rrfFusion(List<ScoredProduct> keywordCandidates,
                                          List<ScoredProduct> vectorCandidates) {
        Map<Long, Double> rrfScores = new HashMap<>();

        // 关键词路排名得分
        for (int i = 0; i < keywordCandidates.size(); i++) {
            Long productId = keywordCandidates.get(i).getProductId();
            double rrfScore = 1.0 / (RRF_K + i + 1);
            rrfScores.merge(productId, rrfScore, Double::sum);
        }

        // 向量路排名得分
        for (int i = 0; i < vectorCandidates.size(); i++) {
            Long productId = vectorCandidates.get(i).getProductId();
            double rrfScore = 1.0 / (RRF_K + i + 1);
            rrfScores.merge(productId, rrfScore, Double::sum);
        }

        // 按RRF分数降序
        return rrfScores.entrySet().stream()
            .map(e -> new ScoredProduct(e.getKey(), e.getValue(), "rrf"))
            .sorted(Comparator.comparingDouble(ScoredProduct::getScore).reversed())
            .collect(Collectors.toList());
    }

    /**
     * 业务重排
     * 特征:
     * - 名称/品牌/分类精确命中
     * - 预算适配(预算内优先,超预算比例)
     * - 报价完整度(几个平台有价格)
     */
    private List<RankedProduct> businessRerank(List<ScoredProduct> candidates,
                                               String normalizedQuery,
                                               Double budget,
                                               String traceId) {
        if (candidates.isEmpty()) {
            return Collections.emptyList();
        }

        // 批量查询商品基本信息
        List<Long> productIds = candidates.stream()
            .map(ScoredProduct::getProductId)
            .collect(Collectors.toList());

        List<Product> products = productMapper.selectBatchIds(productIds);
        Map<Long, Product> productMap = products.stream()
            .collect(Collectors.toMap(Product::getId, p -> p));

        // 批量查询最低价
        Map<Long, Double> lowestPrices = new HashMap<>();
        for (Long productId : productIds) {
            Double minPrice = platformPriceMapper.selectMinPriceByProductId(productId);
            if (minPrice != null) {
                lowestPrices.put(productId, minPrice);
            }
        }

        List<RankedProduct> rankedProducts = new ArrayList<>();

        for (ScoredProduct candidate : candidates) {
            Product product = productMap.get(candidate.getProductId());
            if (product == null) continue;

            double finalScore = candidate.getScore(); // RRF基础分
            List<String> matchReasons = new ArrayList<>();

            // 特征1: 名称精确匹配
            if (product.getName().toLowerCase().contains(normalizedQuery)) {
                finalScore += 3.0;
                matchReasons.add("商品名称匹配");
            }

            // 特征2: 品牌匹配
            if (product.getBrand() != null && normalizedQuery.contains(product.getBrand().toLowerCase())) {
                finalScore += 1.5;
                matchReasons.add("品牌匹配");
            }

            // 特征3: 分类匹配
            if (product.getCategory() != null && normalizedQuery.contains(product.getCategory().toLowerCase())) {
                finalScore += 1.0;
                matchReasons.add("分类匹配");
            }

            // 特征4: 预算适配
            Double lowestPrice = lowestPrices.get(product.getId());
            if (budget != null && lowestPrice != null) {
                if (lowestPrice <= budget) {
                    finalScore += 3.0;
                    matchReasons.add("最低价在预算内");
                } else {
                    double overBudgetRatio = (lowestPrice - budget) / budget;
                    if (overBudgetRatio <= 0.2) {
                        finalScore += 1.0;
                        matchReasons.add("略超预算");
                    } else {
                        finalScore -= 2.0;
                    }
                }
            }

            // 特征5: 报价完整度(有几个平台)
            int platformCount = platformPriceMapper.countByProductId(product.getId());
            finalScore += platformCount * 0.5;

            rankedProducts.add(RankedProduct.builder()
                .productId(product.getId())
                .finalScore(finalScore)
                .matchReasons(matchReasons)
                .build());
        }

        // 按最终分数降序
        rankedProducts.sort(Comparator.comparingDouble(RankedProduct::getFinalScore).reversed());

        return rankedProducts;
    }

    /**
     * 回查MySQL,构建完整返回对象
     */
    private List<ProductInfo> hydrateProducts(List<Long> productIds,
                                              List<RankedProduct> rankedProducts) {
        if (productIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, List<String>> matchReasonsMap = rankedProducts.stream()
            .collect(Collectors.toMap(
                RankedProduct::getProductId,
                RankedProduct::getMatchReasons,
                (a, b) -> a
            ));
        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
            .collect(Collectors.toMap(Product::getId, p -> p));

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        return productIds.stream()
            .map(productId -> {
                Product product = productMap.get(productId);
                if (product == null) return null;

                // 查询平台报价
                List<PlatformPrice> prices = platformPriceMapper.selectByProductId(productId);
                List<ProductInfo.PlatformInfo> platforms = prices.stream()
                    .map(pp -> new ProductInfo.PlatformInfo(
                        getPlatformName(pp.getPlatformId()),
                        pp.getShopName(),
                        pp.getPrice().doubleValue(),
                        pp.getUpdatedAt() != null ? pp.getUpdatedAt().format(formatter) : null
                    ))
                    .collect(Collectors.toList());

                // 设置标签(根据预算和价格)
                String tag = "推荐考虑";
                List<String> reasons = matchReasonsMap.getOrDefault(productId, Collections.emptyList());
                if (reasons.contains("最低价在预算内")) {
                    tag = "预算内选择";
                } else if (reasons.contains("略超预算")) {
                    tag = "略超预算";
                }

                return new ProductInfo(
                    productId,
                    product.getName(),
                    product.getMainImage(),
                    tag,
                    reasons,
                    platforms
                );
            })
            .filter(Objects::nonNull)
            .collect(Collectors.toList());
    }

    /**
     * 获取平台名称(简化处理,实际应查platform表)
     */
    private String getPlatformName(Integer platformId) {
        // 简化映射,实际应注入PlatformMapper查询
        Map<Integer, String> platformNames = Map.of(
            1, "京东",
            2, "天猫",
            3, "拼多多",
            4, "抖音"
        );
        return platformNames.getOrDefault(platformId, "未知平台");
    }

    /**
     * 保存搜索历史
     */
    private void saveSearchHistory(Long userId, String queryId, String normalizedQuery,
                                   Double budget, List<Long> resultProductIds) {
        try {
            UserSearchRecord record = new UserSearchRecord();
            record.setUserId(userId);
            record.setQueryId(queryId);
            record.setKeyword(normalizedQuery);
            record.setBudget(budget);
            record.setResultCount(resultProductIds.size());
            record.setResultProductIds(resultProductIds.stream()
                .map(String::valueOf)
                .collect(Collectors.joining(",")));
            record.setIndexVersion(INDEX_VERSION);
            record.setRankerVersion(RANKER_VERSION);
            record.setCreatedAt(LocalDateTime.now());

            searchRecordMapper.insert(record);
        } catch (Exception e) {
            log.error("保存搜索历史失败 - userId: {}, queryId: {}", userId, queryId, e);
        }
    }

    // ==================== 缓存相关 ====================

   private String generateCandidateCacheKey(String normalizedQuery) {
        String queryHash= SecureUtil.md5(normalizedQuery);
        return String.format(
                "%s:%s:%s:%s",
                CANDIDATE_CACHE_PREFIX,
                INDEX_VERSION,
                RETRIEVAL_VERSION,  //关键词召回、向量召回、RRF 版本
                queryHash          //规范化查询的 MD5
        );
   }

   //获取缓存结果
    private List<ScoredProduct> getCachedCandidates(
            String key,
            String traceId
    ) {
        if (!searchCacheEnabled) {
            return null;
        }

        try {
            String json = redisTemplate.opsForValue().get(key);

            if (json == null || json.isBlank()) {
                return null;
            }

            CandidateCachePayload payload =
                    objectMapper.readValue(
                            json,
                            CandidateCachePayload.class
                    );

            if (payload.schemaVersion() != 1
                    || payload.candidates() == null
                    || payload.candidates().isEmpty()) {
                redisTemplate.delete(key);
                return null;
            }

            log.info("[{}] 命中搜索候选缓存，候选数: {}",
                    traceId,
                    payload.candidates().size());

            return payload.candidates().stream()
                    .map(item -> new ScoredProduct(
                            item.productId(),
                            item.score(),
                            "rrf-cache"
                    ))
                    .toList();

        } catch (Exception e) {
            log.warn("[{}] 搜索候选缓存读取失败，按未命中处理",
                    traceId, e);

            return null;
        }
    }

//写入缓存
    private void cacheCandidates(
            String key,
            List<ScoredProduct> candidates,
            String traceId
    ) {
        if (!searchCacheEnabled
                || candidates == null
                || candidates.isEmpty()) {
            return;
        }

        try {
            List<CandidateCacheItem> items = candidates.stream()
                    .map(candidate -> new CandidateCacheItem(
                            candidate.getProductId(),
                            candidate.getScore()
                    ))
                    .toList();

            CandidateCachePayload payload =
                    new CandidateCachePayload(1, items);

            String json = objectMapper.writeValueAsString(payload);

            redisTemplate.opsForValue().set(
                    key,
                    json,
                    searchCacheTtlSeconds,
                    TimeUnit.SECONDS
            );

            log.info("[{}] 搜索候选缓存写入成功，候选数: {}",
                    traceId, items.size());

        } catch (Exception e) {
            log.warn("[{}] 搜索候选缓存写入失败，不影响本次搜索",
                    traceId, e);
        }
    }
    @Override
    public void rebuildVectorIndex() {
        log.info("触发向量索引重建");
        throw new UnsupportedOperationException("向量索引重建由InitVectorDatabaseConfig实现");
    }

    // ==================== 内部数据类 ====================

    @lombok.Data
    @lombok.AllArgsConstructor
    private static class ScoredProduct {
        private Long productId;
        private Double score;
        private String source; // "keyword" | "vector" | "rrf"
    }

    @lombok.Data
    @lombok.Builder
    private static class RankedProduct {
        private Long productId;
        private Double finalScore;
        private List<String> matchReasons;
    }





}
