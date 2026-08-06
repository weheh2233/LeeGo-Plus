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
    private static final int DEFAULT_PAGE_SIZE = 3;
    private static final int MAX_PAGE_SIZE = 10;
    private static final int PLATFORM_PRICE_COUNT = 4;
    @Value("${leego.rag.rerank.no-lexical-relative-threshold:0.90}")
    private double noLexicalRelativeThreshold;
    /**
     * 采用 topK 召回后交给 RRF 和业务重排处理。
     * 向量召回必须设置最低相似度，避免“篮球鞋”召回到保健品这类完全无关商品。
     */
    @Value("${leego.rag.vector-threshold:0.68}")
    private double vectorThreshold;
    private static final int RRF_K = 60;
    // RRF 原始值通常只有 0.01 左右，这里统一换算到 0~100，方便和重排的其他分数加权。
    private static final double RRF_SCORE_SCALE = (RRF_K + 1) * 50.0;

    // 版本控制
    @Value("${leego.rag.index-version}")
    private  String INDEX_VERSION ;
    private static final String RANKER_VERSION = "ranker-v2";

    @Value("${leego.rag.search-cache.enabled:true}")
    private boolean searchCacheEnabled;
    @Value("${leego.rag.search-cache.ttl-seconds:300}")
    private long searchCacheTtlSeconds;
    private static final String CANDIDATE_CACHE_PREFIX = "leego:search:candidates:v1";//商品向量索引版本

    private static final String RETRIEVAL_VERSION = "retrieval-v5";//关键词召回、向量召回、RRF 版本
    // 缓存TTL

    @Override
    public AISearchResult search(AISearchRequest request, Long userId) {
        String traceId = UUID.randomUUID().toString().substring(0, 8);
        int pageNum = request.getPageNum() == null || request.getPageNum() < 1 ? 1 : request.getPageNum();
        int pageSize = request.getPageSize() == null ? DEFAULT_PAGE_SIZE : request.getPageSize();
        pageSize = Math.max(1, Math.min(pageSize, MAX_PAGE_SIZE));
        String requestedQueryId = normalizeQueryId(request.getQueryId());
        log.info("[{}] 搜索开始 - keyword: {}, budget: {}, pageNum: {}, pageSize: {}, userId: {}",
            traceId, request.getKeyword(), request.getBudget(), pageNum, pageSize, userId);

        long startTime = System.currentTimeMillis();

        // 1. 查询规范化：
        String normalizedQuery = normalizeQuery(request.getKeyword());
        if (normalizedQuery.isBlank()) {
            log.warn("[{}] 规范化后查询为空", traceId);
            return new AISearchResult(requestedQueryId, Collections.emptyList(),
                    pageNum, pageSize, 0, false);
        }

        UserSearchRecord searchRecord = validateSearchSession(
                requestedQueryId, normalizedQuery, request.getBudget(), userId);
        String queryId = requestedQueryId != null
                ? requestedQueryId
                : generateQueryId();

        // 换一批沿用首次搜索时保存的完整排序列表，只做分页和回查，不重新召回或重排。
        if (searchRecord != null) {
            List<Long> rankedProductIds = parseResultProductIds(searchRecord.getResultProductIds());
            AISearchResult result = buildPagedSearchResult(
                    queryId, rankedProductIds, pageNum, pageSize, request.getBudget(), traceId);
            long totalTime = System.currentTimeMillis() - startTime;
            log.info("[{}] 换一批完成 - 返回 {} 个结果，pageNum: {}, total: {}, hasMore: {}, 总耗时: {}ms",
                    traceId, result.list().size(), pageNum, result.total(), result.hasMore(), totalTime);
            return result;
        }

    //生成key
        String candidateCacheKey = generateCandidateCacheKey(normalizedQuery);
        // 2. 优先读取关键词召回、向量召回和 RRF 融合后的候选缓存。
        // 候选缓存不包含预算，命中后仍然要执行本次请求的业务重排。
        List<ScoredProduct> fusedCandidates = getCachedCandidates(candidateCacheKey, traceId);


            //未命中：走正常流程
            // 3. 双路召回
        if (fusedCandidates == null) {
            long recallStart = System.nanoTime();

            List<ScoredProduct> keywordCandidates = keywordRecall(normalizedQuery, traceId);
            List<ScoredProduct> vectorCandidates = vectorRecall(normalizedQuery, traceId);


            log.info("[{}] 召回完成 - 关键词: {}, 向量: {}, 耗时: {}ms",
                    traceId, keywordCandidates.size(), vectorCandidates.size(),
                    elapsedMillis(recallStart));

            // 4. RRF 融合
            long fusionStart = System.nanoTime();
            fusedCandidates = rrfFusion(keywordCandidates, vectorCandidates);
            log.info("[{}] RRF融合完成 - 候选数: {}, 耗时: {}ms",
                    traceId, fusedCandidates.size(), elapsedMillis(fusionStart));
            log.info("[{}] RRF stats - keywordCount={}, vectorCount={}, overlapCount={}, fusedCount={}",
                    traceId,
                    keywordCandidates.size(),
                    vectorCandidates.size(),
                    countOverlap(keywordCandidates, vectorCandidates),
                    fusedCandidates.size());
            log.info("[{}] RRF timing - {} us", traceId, elapsedMicros(fusionStart));
            cacheCandidates(candidateCacheKey, fusedCandidates, traceId);
        } else {
            log.info("[{}] RRF skipped - candidate cache hit, fusedCount={}",
                    traceId, fusedCandidates.size());
        }




        // 5. 业务重排:
        long rerankStart = System.currentTimeMillis();

        List<RankedProduct> rerankedProducts = businessRerank(
            fusedCandidates, normalizedQuery, request.getBudget(), pageSize);

        log.info("[{}] 业务重排完成 - 候选数: {}, 耗时: {}ms",
            traceId, rerankedProducts.size(), System.currentTimeMillis() - rerankStart);

        List<Long> rankedProductIds = rerankedProducts.stream()
                .map(RankedProduct::getProductId)
                .collect(Collectors.toList());

        // 8. 仅首次创建搜索会话时保存历史；换一批沿用同一个 queryId，不新增也不修改历史。
        if (userId != null && requestedQueryId == null) {
            saveSearchHistory(userId, queryId, normalizedQuery, request.getBudget(), rankedProductIds);
        }

        AISearchResult result = buildPagedSearchResult(
                queryId, rankedProductIds, pageNum, pageSize, request.getBudget(), traceId);

        long totalTime = System.currentTimeMillis() - startTime;
        log.info("[{}] 搜索完成 - 返回 {} 个结果，pageNum: {}, total: {}, hasMore: {}, 总耗时: {}ms",
                traceId, result.list().size(), pageNum, result.total(), result.hasMore(), totalTime);

        return result;
    }

    /** 生成一次搜索会话使用的 queryId，供分页和后续商品分析关联上下文。 */
    private String generateQueryId() {
        return "q_" + UUID.randomUUID().toString().replace("-", "");
    }

    private String normalizeQueryId(String queryId) {
        if (queryId == null || queryId.isBlank()) {
            return null;
        }
        return queryId.trim();
    }

    /**
     * 校验分页请求是否仍属于当前用户的原始搜索会话。
     * 换一批只能复用相同关键词和预算，避免串用其他搜索结果。
     */
    private UserSearchRecord validateSearchSession(String queryId,
                                                   String normalizedQuery,
                                                   Double budget,
                                                   Long userId) {
        if (queryId == null || userId == null) {
            return null;
        }

        UserSearchRecord record = searchRecordMapper.selectByQueryIdAndUserId(queryId, userId);
        if (record == null) {
            throw new IllegalArgumentException("搜索会话不存在或无权访问");
        }
        if (!Objects.equals(record.getKeyword(), normalizedQuery)
                || !Objects.equals(record.getBudget(), budget)) {
            throw new IllegalArgumentException("换一批时关键词和预算必须与首次搜索一致");
        }
        return record;
    }

    private void incrementProductSearchCounts(List<Long> productIds, String traceId) {
        if (productIds == null || productIds.isEmpty()) {
            return;
        }
        try {
            productMapper.batchIncrementSearchCount(productIds);
        } catch (Exception e) {
            log.warn("[{}] 商品搜索次数更新失败，不影响搜索结果返回", traceId, e);
        }
    }

    /**
     * 根据已经确定的商品排序列表构建分页结果。
     * 首次搜索和换一批都走这里，确保换一批只切页，不重新影响排序。
     */
    private AISearchResult buildPagedSearchResult(String queryId,
                                                  List<Long> rankedProductIds,
                                                  int pageNum,
                                                  int pageSize,
                                                  Double budget,
                                                  String traceId) {
        long hydrateStart = System.currentTimeMillis();
        int total = rankedProductIds.size();
        long offset = (long) (pageNum - 1) * pageSize;
        int fromIndex = offset >= total ? total : (int) offset;
        int toIndex = Math.min(fromIndex + pageSize, total);
        List<Long> pageProductIds = rankedProductIds.subList(fromIndex, toIndex);

        if (pageProductIds.isEmpty()) {
            log.info("[{}] 当前页无结果 - pageNum: {}, total: {}", traceId, pageNum, total);
            return new AISearchResult(queryId, Collections.emptyList(),
                    pageNum, pageSize, total, false);
        }

        List<ProductInfo> products = hydrateProducts(pageProductIds, budget);
        log.info("[{}] MySQL回查完成 - 耗时: {}ms", traceId, System.currentTimeMillis() - hydrateStart);

        // 商品真正出现在当前搜索结果页时计数；隐藏候选和深度分析不计入。
        List<Long> visibleProductIds = products.stream()
                .map(ProductInfo::productId)
                .collect(Collectors.toList());
        incrementProductSearchCounts(visibleProductIds, traceId);

        boolean hasMore = toIndex < total;
        return new AISearchResult(queryId, products, pageNum, pageSize, total, hasMore);
    }

    /**
     * 解析首次搜索保存的完整排序商品 ID。
     * 历史里存的是逗号分隔字符串，解析失败的脏数据直接跳过，避免影响换一批返回。
     */
    private List<Long> parseResultProductIds(String resultProductIds) {
        if (resultProductIds == null || resultProductIds.isBlank()) {
            return Collections.emptyList();
        }
        return Arrays.stream(resultProductIds.split(","))
                .map(String::trim)
                .filter(id -> !id.isBlank())
                .map(id -> {
                    try {
                        return Long.valueOf(id);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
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
            if (products.isEmpty() && isSingleChineseTerm(normalizedQuery)) {
                products = productMapper.shortKeywordSearch(normalizedQuery, KEYWORD_TOP_K);
                log.debug("[{}] 短词关键词兜底完成 - query: {}, 结果数: {}",
                        traceId, normalizedQuery, products.size());
            }
            log.debug("[{}] 关键词召回完成 - query: {}, 结果数: {}",
                    traceId, normalizedQuery, products.size());
            log.debug("[{}] 关键词召回明细 - {}", traceId,
                    products.stream()
                            .map(hit -> hit.getProductId() + ":" + hit.getRelevance())
                            .collect(Collectors.joining(" | ")));
            return products.stream()
                .map(hit -> new ScoredProduct(hit.getProductId(), hit.getRelevance(), "keyword"))
                .collect(Collectors.toList());
        } catch (Exception e) {
            log.info("[{}] 关键词召回失败", traceId, e);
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

    private boolean isSingleChineseTerm(String query) {
        if (query == null || query.isBlank() || query.codePointCount(0, query.length()) != 1) {
            return false;
        }
        int codePoint = query.codePointAt(0);
        return (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
                || (codePoint >= 0x3400 && codePoint <= 0x4DBF);
    }

    /**
     * 向量召回(Embedding + Redis Vector Store)
     */
    private List<ScoredProduct> vectorRecall(String normalizedQuery, String traceId) {
        if (normalizedQuery.isBlank()) {
            return Collections.emptyList();
        }

        long vectorStart = System.nanoTime();
        try {
            SearchRequest searchRequest = SearchRequest.builder()
                .query(normalizedQuery)
                .topK(VECTOR_TOP_K)
                .similarityThreshold(vectorThreshold)
                .build();
            // 用户问题向量化由 Spring AI 的 RedisVectorStore 在 similaritySearch() 内部完成。
            List<Document> docs = vectorStore.similaritySearch(searchRequest);

            List<ScoredProduct> candidates = docs.stream()
                .filter(doc -> doc.getMetadata().containsKey("productId"))
                .map(doc -> {
                    Long productId = Long.parseLong(doc.getMetadata().get("productId").toString());
                    Double score = doc.getScore() != null ? doc.getScore() : 0.0;
                    return new ScoredProduct(productId, score, "vector");
                })
                .collect(Collectors.toList());

            Map<Long, String> productNames = productMapper.selectBatchIds(
                            candidates.stream()
                                    .map(ScoredProduct::getProductId)
                                    .distinct()
                                    .collect(Collectors.toList()))
                    .stream()
                    .collect(Collectors.toMap(Product::getId, Product::getName, (left, right) -> left));
            for (int rank = 0; rank < candidates.size(); rank++) {
                ScoredProduct candidate = candidates.get(rank);
                log.info("[{}] 向量召回候选 - query={}, rank={}, productId={}, name={}, score={}",
                        traceId,
                        normalizedQuery,
                        rank + 1,
                        candidate.getProductId(),
                        productNames.getOrDefault(candidate.getProductId(), "<商品不存在>"),
                        String.format(Locale.ROOT, "%.6f",
                                candidate.getScore() == null ? 0.0 : candidate.getScore()));
            }
            log.info("[{}] vector recall complete - query={}, docs={}, candidates={}, elapsedMs={}",
                    traceId, normalizedQuery, docs.size(), candidates.size(), elapsedMillis(vectorStart));
            return candidates;
        } catch (Exception e) {
            log.error("[{}] vector recall failed - query={}, exceptionType={}, message={}, elapsedMs={}",
                    traceId,
                    normalizedQuery,
                    e.getClass().getName(),
                    e.getMessage(),
                    elapsedMillis(vectorStart),
                    e);
            log.info("[{}] 向量召回失败", traceId, e);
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

        // 理论最高分是两路第一名同时命中，换算后为 100 分；缩放不会改变 RRF 原有排序。
        return rrfScores.entrySet().stream()
            .map(e -> new ScoredProduct(e.getKey(), e.getValue() * RRF_SCORE_SCALE, "rrf"))
            .sorted(Comparator.comparingDouble(ScoredProduct::getScore).reversed())
            .collect(Collectors.toList());
    }

    private int countOverlap(List<ScoredProduct> first, List<ScoredProduct> second) {
        Set<Long> firstIds = first.stream()
                .map(ScoredProduct::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return (int) second.stream()
                .map(ScoredProduct::getProductId)
                .filter(Objects::nonNull)
                .filter(firstIds::contains)
                .distinct()
                .count();
    }

    private double elapsedMillis(long startNanos) {
        return Math.round((System.nanoTime() - startNanos) / 1000.0) / 1000.0;
    }

    private long elapsedMicros(long startNanos) {
        return Math.max(1L, (System.nanoTime() - startNanos) / 1_000L);
    }

    /**
     * 业务重排
     * 特征:
     * - RRF融合相关性
     * - 预算适配(预算内优先,超预算比例)
     * - 报价完整度(几个平台有价格)
     */
    private List<RankedProduct> businessRerank(List<ScoredProduct> candidates,
                                               String normalizedQuery,
                                               Double budget,
                                               int pageSize) {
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

        // RRF 是候选融合，不是相关性过滤。对于“瑜伽垫”这类明确商品词，
        // 向量 topK 中的泛相似商品不能直接进入结果页，否则会把篮球鞋、椅子等无关商品带出来。
        // 泛需求没有任何词法命中时保留向量候选，避免误伤纯语义搜索。
        Set<Long> lexicalMatchIds = products.stream()
                .filter(product -> matchesQuery(product, normalizedQuery))
                .map(Product::getId)
                .collect(Collectors.toSet());
        List<ScoredProduct> filteredCandidates = candidates;
        if (lexicalMatchIds.isEmpty()) {

            double topRrfScore = candidates.stream()
                    .map(ScoredProduct::getScore)
                    .filter(Objects::nonNull)
                    .max(Double::compareTo)
                    .orElse(0.0);
            double relevanceFloor = topRrfScore * noLexicalRelativeThreshold;
            List<ScoredProduct> thresholdedCandidates = candidates.stream()
                    .filter(candidate -> candidate.getScore() != null
                            && candidate.getScore() >= relevanceFloor)
                    .collect(Collectors.toList());

            int minimumCandidates = Math.min(pageSize, candidates.size());
            if (thresholdedCandidates.size() < minimumCandidates) {
                thresholdedCandidates = candidates.stream()
                        .limit(minimumCandidates)
                        .collect(Collectors.toList());
            }
            filteredCandidates = thresholdedCandidates;
            log.info("[{}] relative relevance filter - query={}, candidates={}, topRrfScore={}, floor={}, kept={}, minimum={}",
                    normalizedQuery,
                    candidates.size(),
                    String.format(Locale.ROOT, "%.4f", topRrfScore),
                    String.format(Locale.ROOT, "%.4f", relevanceFloor),
                    filteredCandidates.size(),
                    minimumCandidates);
        }

        if (!lexicalMatchIds.isEmpty()) {
            filteredCandidates = candidates.stream()
                    .filter(candidate -> lexicalMatchIds.contains(candidate.getProductId()))
                    .collect(Collectors.toList());
            log.info("词法相关性过滤: query={}, candidates={}, lexicalMatches={}, kept={}",
                    normalizedQuery, candidates.size(), lexicalMatchIds.size(), filteredCandidates.size());
        }

        // 批量查询最低价
        Map<Long, Double> lowestPrices = new HashMap<>();
        for (Long productId : productIds) {
            Double minPrice = platformPriceMapper.selectMinPriceByProductId(productId);
            if (minPrice != null) {
                lowestPrices.put(productId, minPrice);
            }
        }

        List<RankedProduct> rankedProducts = new ArrayList<>();

        int maxSearchCount = productMap.values().stream()//搜索次数最大，用于计算搜索热度分
                .map(Product::getSearchCount)
                .filter(Objects::nonNull)
                .filter(count -> count > 0)
                .max(Integer::compareTo)
                .orElse(0);

        for (ScoredProduct candidate : filteredCandidates) {
            Product product = productMap.get(candidate.getProductId());
            if (product == null) continue;

            // RRF 已经完成两路召回的相关性融合，业务重排不再重复做文本意图判断。
            List<String> matchReasons = new ArrayList<>();
            double relevanceScore = calculateRelevanceScore(candidate);
            double dataCompletenessScore = calculateDataCompletenessScore(product);
            double popularityScore = calculatePopularityScore(product, maxSearchCount);
            double rankerScore;

            if(budget != null && budget > 0){
                // 有预算时：相关性保证准确，为业务排序因素。
                // 相关性 85% + 预算适配 5% + 信息完整度 5% + 搜索热度 2%。

                //预算适配度分
                double budgetFitScore = calculateBudgetFitScore(product, budget, lowestPrices);
                Double lowestPrice = lowestPrices.get(product.getId());
                if (lowestPrice != null) {
                    if (lowestPrice <= budget) {
                        matchReasons.add("最低价在预算内");
                    } else if ((lowestPrice - budget) / budget <= 0.2) {
                        matchReasons.add("略超预算");
                    }
                }


                rankerScore = 0.85 * relevanceScore
                        + 0.05 * budgetFitScore
                        + 0.05 * dataCompletenessScore
                        + 0.02 * popularityScore;

            }else{
                // 没有预算时：相关性仍然是第一因素，完整度和热度只做轻量排序。
                // 相关性 93% + 信息完整度 5% + 搜索热度 2%。
                rankerScore = 0.93 * relevanceScore
                        + 0.05 * dataCompletenessScore
                        + 0.02 * popularityScore;

            }
            rankedProducts.add(RankedProduct.builder()
                .productId(product.getId())
                .rankScore(rankerScore)
                .matchReasons(matchReasons)
                .build());

        }

        // 按最终分数降序
        // 分数相同的商品按 productId 排序，保证换批时页边界稳定且不会随机漂移。
        rankedProducts.sort(Comparator
                .comparingDouble(RankedProduct::getRankScore)
                .reversed()
                .thenComparing(RankedProduct::getProductId));

        return rankedProducts;
    }

    /**
     * 回查MySQL,构建完整返回对象
     */
    private List<ProductInfo> hydrateProducts(List<Long> productIds, Double budget) {
        if (productIds.isEmpty()) {
            return Collections.emptyList();
        }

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
                List<String> reasons = buildBudgetReasons(prices, budget);
                if (reasons.contains("最低价在预算内")) {
                    tag = "预算内选择";
                } else if (reasons.contains("略超预算")) {
                    tag = "略超预算";
                } else if (reasons.contains("超出预算较多")) {
                    tag = "超出预算较多";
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
     * 商品展示原因只根据当前预算和最低报价生成，不参与重排。
     */
    private List<String> buildBudgetReasons(List<PlatformPrice> prices, Double budget) {
        if (budget == null || budget <= 0 || prices == null || prices.isEmpty()) {
            return Collections.emptyList();
        }

        OptionalDouble minPrice = prices.stream()
                .filter(price -> price.getPrice() != null)
                .mapToDouble(price -> price.getPrice().doubleValue())
                .min();
        if (minPrice.isEmpty()) {
            return Collections.emptyList();
        }

        double lowestPrice = minPrice.getAsDouble();
        if (lowestPrice <= budget) {
            return List.of("最低价在预算内");
        }

        double overBudgetRatio = (lowestPrice - budget) / budget;
        if (overBudgetRatio <= 0.2) {
            return List.of("略超预算");
        }
        return List.of("超出预算较多");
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
        private Double rankScore;
        private List<String> matchReasons;
    }

    //------------------------
    //重排用到的各部分分数计算函数
    private double calculateRelevanceScore(ScoredProduct candidate) {
        // RRF 分数已经包含关键词、向量以及两路同时命中的累加结果，这里不再二次加分。
        if (candidate.getScore() == null) {
            return 0;
        }
        // 保留 RRF 的小数精度，避免相邻名次被过早四舍五入成相同分数。
        return Math.max(0, Math.min(100, candidate.getScore()));
    }

    private double calculateBudgetFitScore(Product product, Double budget, Map<Long, Double> lowestPrices) {
        // 预算适配度分：预算内越贴近预算越高，超预算按超出比例扣分。
        // 预算内：70-100
        //略超预算 0%-20%：80-100
        //明显超预算 20%-100%：0-80
        //严重超预算 100%以上：0
        Double lowestPrice = lowestPrices.get(product.getId());
        if (lowestPrice == null || budget == null || budget <= 0) {
            return 0;
        }

        double budgetFitScore;
        if (lowestPrice <= budget) {
            budgetFitScore = 100 - (budget - lowestPrice) / budget * 30;
        } else {
            budgetFitScore = Math.max(0, 100 - (lowestPrice - budget) / budget * 100);
        }

        return clampScore(budgetFitScore);
    }

    private double calculateDataCompletenessScore(Product product) {
        // 信息完整度分：字段有内容就给分，和关键词是否命中无关。
        // 商品名称25 + 品牌15 + 分类15 + 平台价格数量20 + 商品描述15 + 规格参数10 = 100。
        double dataCompletenessScore = 0;
        if (hasText(product.getName())) {
            dataCompletenessScore += 25.0;
        }
        if (hasText(product.getBrand())) {
            dataCompletenessScore += 15.0;
        }
        if (hasText(product.getCategory())) {
            dataCompletenessScore += 15.0;
        }
        int platformPriceCount = platformPriceMapper.countByProductId(product.getId());
        if (platformPriceCount > 0) {
            // 平台报价最多按 PLATFORM_PRICE_COUNT 个计满，避免报价平台过多导致完整度超过 100。
            int cappedPlatformPriceCount = Math.min(platformPriceCount, PLATFORM_PRICE_COUNT);
            dataCompletenessScore += cappedPlatformPriceCount * (20.0 / PLATFORM_PRICE_COUNT);
        }
        if (hasText(product.getDescription())) {
            dataCompletenessScore += 15.0;
        }
        if (hasText(product.getSpecification())) {
            dataCompletenessScore += 10.0;
        }
        return clampScore(dataCompletenessScore);
    }

    private double calculatePopularityScore(Product product, int maxSearchCount) {
        // 搜索热度分：用 log1p 压缩 search_count，避免热门商品过度碾压相关性。
        if (product.getSearchCount() != null && product.getSearchCount() > 0 && maxSearchCount > 0) {
            return clampScore(Math.log1p(product.getSearchCount()) / Math.log1p(maxSearchCount) * 100);
        }
        return 0;
    }

    private int clampScore(double score) {
        return (int) Math.max(0, Math.min(100, Math.round(score)));
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * 判断商品的可检索文本是否命中当前查询。
     * 查询可能包含空格（例如品牌 + 品类），因此同时支持整句和逐词命中。
     */
    private boolean matchesQuery(Product product, String normalizedQuery) {
        if (product == null || normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }

        String searchableText = String.join(" ",
                Optional.ofNullable(product.getName()).orElse(""),
                Optional.ofNullable(product.getBrand()).orElse(""),
                Optional.ofNullable(product.getCategory()).orElse("")
        ).toLowerCase(Locale.ROOT);
        String compactQuery = normalizedQuery.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        String compactText = searchableText.replaceAll("\\s+", "");
        if (compactText.contains(compactQuery)) {
            return true;
        }

        String[] terms = normalizedQuery.toLowerCase(Locale.ROOT).split("\\s+");
        return terms.length > 1
                && Arrays.stream(terms)
                .filter(term -> term.length() >= 2)
                .allMatch(searchableText::contains);
    }

}
