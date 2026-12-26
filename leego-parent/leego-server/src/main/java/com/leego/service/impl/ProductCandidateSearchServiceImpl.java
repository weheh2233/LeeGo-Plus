package com.leego.service.impl;

import cn.hutool.crypto.SecureUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.entity.PlatformPrice;
import com.leego.entity.Product;
import com.leego.index.ProductRerankService;
import com.leego.mapper.PlatformPriceMapper;
import com.leego.mapper.ProductPriceStats;
import com.leego.mapper.ProductMapper;
import com.leego.records.CandidateCacheItem;
import com.leego.records.CandidateCachePayload;
import com.leego.records.ProductInfo;
import com.leego.service.ProductCandidateSearchService;
import com.leego.service.EsService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 商品候选召回、融合、重排和事实回查实现。
 *
 * <p>候选服务只处理“哪些商品值得进入候选集”，不创建 queryId、不保存用户搜索
 * 历史，也不增加商品搜索次数。这样首页搜索和 VIP 推荐 Tool 可以复用同一套
 * 检索能力，而不会因为被 Tool 调用产生首页搜索的副作用。</p>
 *
 * <p>整体链路是：关键词召回(Elasticsearch BM25) + 向量召回(Redis Vector Store)，
 * 再用 RRF 融合去重，最后结合相关性、预算、报价完整度和搜索热度进行业务重排，
 * 并从 MySQL 回查真实商品和平台报价。</p>
 */
@Slf4j
@Service
public class ProductCandidateSearchServiceImpl implements ProductCandidateSearchService {

    // 关键词和向量都先取 topK，再交给 RRF 和业务重排处理。
    private static final int KEYWORD_TOP_K = 20;
    private static final int VECTOR_TOP_K = 20;
    // 平台报价最多按 4 个计入信息完整度，避免报价平台过多导致完整度超过 100。
    private static final int PLATFORM_PRICE_COUNT = 4;
    // RRF 的 k 参数用于降低名次差异过大带来的影响。
    private static final int RRF_K = 60;
    // RRF 原始值通常只有 0.01 左右，这里统一换算到 0~100，方便和重排的其他分数加权。
    private static final double RRF_SCORE_SCALE = (RRF_K + 1) * 50.0;
    // 版本写入搜索历史，便于后续解释当时使用的重排规则。
    private static final String RANKER_VERSION = "ranker-v2";
    // 候选缓存前缀；索引版本和召回版本会继续拼入 key，避免新旧结果串用。
    private static final String CANDIDATE_CACHE_PREFIX = "leego:search:candidates:v1";
    // 关键词召回、向量召回和 RRF 的版本；算法调整后应递增或修改该值使缓存自然失效。
    private static final String RETRIEVAL_VERSION = "retrieval-es-bm25-v1";

    private final ProductMapper productMapper;
    private final PlatformPriceMapper platformPriceMapper;
    private final EsService esService;
    private final VectorStore vectorStore;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final Executor productRecallExecutor;

    /** 没有任何词法命中时，候选相对最高 RRF 分数的最低保留比例。 */
    @Value("${leego.rag.rerank.no-lexical-relative-threshold:0.90}")
    private double noLexicalRelativeThreshold;

    /** 词法命中候选不足时的排序加分；避免为凑数把强替代品全部过滤掉。 */
    @Value("${leego.rag.rerank.lexical-match-boost:10}")
    private double lexicalMatchBoost;

    /** 是否对业务重排后的窗口调用 cross-encoder rerank。 */
    @Value("${leego.rag.rerank.enabled:false}")
    private boolean rerankEnabled;

    /** 进入 rerank 的候选窗口大小；窗口外候选保留原顺序垫底。 */
    @Value("${leego.rag.rerank.window:30}")
    private int rerankWindow;

    /** rerank 分在融合排序中的权重；1 表示完全采用 rerank 顺序。 */
    @Value("${leego.rag.rerank.weight:0.3}")
    private double rerankWeight;

    /** 仅对词法没有命中的查询 rerank，保护 category/exact 查询的原排序。 */
    @Value("${leego.rag.rerank.only-without-lexical-match:true}")
    private boolean rerankOnlyWithoutLexicalMatch;

    private ProductRerankService productRerankService;

    /**
     * 采用 topK 召回后交给 RRF 和业务重排处理。
     * 向量召回必须设置最低相似度，避免“篮球鞋”召回到保健品这类完全无关商品。
     */
    @Value("${leego.rag.vector-threshold:0.68}")
    private double vectorThreshold;

    /** 商品事实和向量索引的版本号，进入缓存 key 以避免新旧索引结果混用。 */
    @Value("${leego.rag.index-version}")
    private String indexVersion;

    /** 是否启用关键词召回、向量召回和 RRF 融合结果的 Redis 缓存。 */
    @Value("${leego.rag.search-cache.enabled:true}")
    private boolean searchCacheEnabled;

    /** 候选缓存 TTL，当前默认 300 秒；缓存只用于性能优化，失效后可重新召回。 */
    @Value("${leego.rag.search-cache.ttl-seconds:300}")
    private long searchCacheTtlSeconds;

    /**
     * 检索模式：hybrid（默认，双路 + RRF）、keyword（仅关键词）、vector（仅向量）。
     * 只用于消融实验和故障排查，生产默认保持 hybrid。
     */
    @Value("${leego.rag.retrieval.mode:hybrid}")
    private String retrievalMode;

    /** 可关闭并行召回做同环境对照或临时回退。 */
    @Value("${leego.rag.retrieval.parallel-enabled:true}")
    private boolean parallelRecallEnabled;

    @Autowired
    public ProductCandidateSearchServiceImpl(
            ProductMapper productMapper,
            PlatformPriceMapper platformPriceMapper,
            VectorStore vectorStore,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            EsService esService,
            @Qualifier("productRecallExecutor") Executor productRecallExecutor
    ) {
        this.productMapper = productMapper;
        this.platformPriceMapper = platformPriceMapper;
        this.esService = esService;
        this.vectorStore = vectorStore;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.productRecallExecutor = productRecallExecutor;
    }

    /** Compatibility constructor for focused unit tests. */
    public ProductCandidateSearchServiceImpl(
            ProductMapper productMapper,
            PlatformPriceMapper platformPriceMapper,
            VectorStore vectorStore,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            EsService esService
    ) {
        this(productMapper, platformPriceMapper, vectorStore, redisTemplate,
                objectMapper, esService, Runnable::run);
    }

    /** Compatibility constructor for focused unit tests that do not exercise retrieval. */
    public ProductCandidateSearchServiceImpl(
            ProductMapper productMapper,
            PlatformPriceMapper platformPriceMapper,
            VectorStore vectorStore,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper
    ) {
        this(productMapper, platformPriceMapper, vectorStore, redisTemplate, objectMapper, null);
    }

    @Autowired(required = false)
    public void setProductRerankService(ProductRerankService productRerankService) {
        this.productRerankService = productRerankService;
    }

    @Override
    public String normalizeQuery(String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        // 去除多余空白和标点，统一大小写；budget/gender 等结构化条件不进入向量文本。
        String normalized = query.trim()
                .replaceAll("[\\s\\p{Punct}]+", " ")
                .toLowerCase(Locale.ROOT)
                .replace("跑步鞋", "跑鞋")
                .replace("降噪耳机", "主动降噪耳机");
        return normalized.trim();
    }

//搜索里最核心的函数  👇
    @Override
    public List<Long> rankCandidateProductIds(
            String normalizedQuery,
            Double budget,
            int minimumCandidates,
            String traceId
    ) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return List.of();
        }
        String actualTraceId = traceId == null || traceId.isBlank()
                ? UUID.randomUUID().toString().substring(0, 8)
                : traceId;
        int minimum = Math.max(1, minimumCandidates);
        String candidateCacheKey = generateCandidateCacheKey(normalizedQuery);

        // 候选缓存只包含不依赖预算的召回/RRF结果；命中后仍然要执行本次请求的业务重排。
        // 因此不同预算可以共享召回缓存，但不会共享错误的预算排序结果。
        List<ScoredProduct> fusedCandidates = getCachedCandidates(candidateCacheKey, actualTraceId);
        if (fusedCandidates == null) {
            String mode = normalizedRetrievalMode();
            long recallStart = System.nanoTime();
            log.info("[{}] 检索模式: {}", actualTraceId, mode);
            List<ScoredProduct> keywordCandidates;
            List<ScoredProduct> vectorCandidates;
            if ("hybrid".equals(mode) && parallelRecallEnabled) {
                CompletableFuture<List<ScoredProduct>> keywordFuture;
                long submittedAt = System.nanoTime();
                try {
                    keywordFuture = CompletableFuture.supplyAsync(
                            () -> {
                                log.info("[{}] 关键词召回任务开始 - queueMs={}",
                                        actualTraceId, elapsedMillis(submittedAt));
                                return esRecall(normalizedQuery, actualTraceId);
                            }, productRecallExecutor);
                } catch (RejectedExecutionException ex) {
                    log.warn("[{}] 关键词召回任务提交失败，改为请求线程执行 - waitMs={}, reason={}",
                            actualTraceId, elapsedMillis(submittedAt), ex.toString());
                    keywordFuture = CompletableFuture.completedFuture(
                            esRecall(normalizedQuery, actualTraceId));
                }
                vectorCandidates = vectorRecall(normalizedQuery, actualTraceId);
                keywordCandidates = keywordFuture.join();
            } else {
                keywordCandidates = "vector".equals(mode)
                        ? List.of() : esRecall(normalizedQuery, actualTraceId);
                vectorCandidates = "keyword".equals(mode)
                        ? List.of() : vectorRecall(normalizedQuery, actualTraceId);
            }
            log.info("[{}] 召回完成 - 模式: {}, 关键词: {}, 向量: {}, 耗时: {}ms",
                    actualTraceId, mode, keywordCandidates.size(), vectorCandidates.size(),
                    elapsedMillis(recallStart));

            fusedCandidates = rrfFusion(keywordCandidates, vectorCandidates);
            log.info("[{}] RRF融合完成 - 候选数: {}", actualTraceId, fusedCandidates.size());
            log.info("[{}] RRF stats - keywordCount={}, vectorCount={}, overlapCount={}, fusedCount={}",
                    actualTraceId, keywordCandidates.size(), vectorCandidates.size(),
                    countOverlap(keywordCandidates, vectorCandidates), fusedCandidates.size());
            cacheCandidates(candidateCacheKey, fusedCandidates, actualTraceId);
        } else {
            log.info("[{}] RRF skipped - candidate cache hit, fusedCount={}",
                    actualTraceId, fusedCandidates.size());
        }

        // 业务重排会读取商品事实和最低价，但不会修改商品搜索次数。
        List<RankedProduct> rankedProducts = businessRerank(
                fusedCandidates, normalizedQuery, budget, minimum, actualTraceId);
        rankedProducts = applyProductRerank(normalizedQuery, rankedProducts);
        return rankedProducts.stream()
                .map(RankedProduct::getProductId)
                .collect(Collectors.toList());
    }

    /**
     * 对业务重排后的头部窗口做 cross-encoder 重排。
     *
     * <p>rerank 失败时保留原排序；模型可用但所有候选低于 minScore 时返回空列表，
     * 让“库内没有相关商品”的查询不再强行返回 20 条。</p>
     */
    private List<RankedProduct> applyProductRerank(
            String normalizedQuery,
            List<RankedProduct> rankedProducts
    ) {
        if (!rerankEnabled || productRerankService == null || rankedProducts.size() <= 1) {
            return rankedProducts;
        }
        int window = Math.min(Math.max(1, rerankWindow), rankedProducts.size());
        List<RankedProduct> head = rankedProducts.subList(0, window);
        List<Long> headIds = head.stream().map(RankedProduct::getProductId).toList();

        Map<Long, Product> productsById = productMapper.selectBatchIds(headIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product));
        List<Product> orderedProducts = headIds.stream()
                .map(productsById::get)
                .filter(Objects::nonNull)
                .toList();
        if (orderedProducts.isEmpty()) {
            return rankedProducts;
        }
        if (rerankOnlyWithoutLexicalMatch
                && orderedProducts.stream().anyMatch(
                        product -> matchesQuery(product, normalizedQuery))) {
            return rankedProducts;
        }

        Optional<List<ProductRerankService.RerankHit>> reranked = productRerankService.rerank(
                normalizedQuery, orderedProducts);
        if (reranked.isEmpty()) {
            return rankedProducts;
        }
        List<ProductRerankService.RerankHit> hits = reranked.get();
        if (hits.isEmpty()) {
            return List.of();
        }

        Map<Long, Double> rerankScoreById = hits.stream()
                .collect(Collectors.toMap(
                        ProductRerankService.RerankHit::productId,
                        ProductRerankService.RerankHit::score,
                        (left, right) -> left));
        double minBusiness = head.stream()
                .mapToDouble(RankedProduct::getRankScore).min().orElse(0);
        double maxBusiness = head.stream()
                .mapToDouble(RankedProduct::getRankScore).max().orElse(0);
        double minRerank = hits.stream().mapToDouble(ProductRerankService.RerankHit::score)
                .min().orElse(0);
        double maxRerank = hits.stream().mapToDouble(ProductRerankService.RerankHit::score)
                .max().orElse(0);
        double weight = Math.max(0, Math.min(1, rerankWeight));

        Map<Long, Double> blendedScore = new HashMap<>();
        for (RankedProduct ranked : head) {
            double business = normalize(ranked.getRankScore(), minBusiness, maxBusiness);
            double rerank = normalize(
                    rerankScoreById.getOrDefault(ranked.getProductId(), minRerank),
                    minRerank, maxRerank);
            blendedScore.put(ranked.getProductId(),
                    (1 - weight) * business + weight * rerank);
        }

        List<RankedProduct> sortedHead = new ArrayList<>(head);
        sortedHead.sort(Comparator
                .comparingDouble((RankedProduct ranked) ->
                        blendedScore.get(ranked.getProductId()))
                .reversed()
                .thenComparingLong(RankedProduct::getProductId));

        List<RankedProduct> result = new ArrayList<>(rankedProducts.size());
        result.addAll(sortedHead);
        result.addAll(rankedProducts.subList(window, rankedProducts.size()));
        return result;
    }

    private double normalize(double value, double min, double max) {
        return max > min ? (value - min) / (max - min) : 0.5;
    }

    private List<ScoredProduct> esRecall(String normalizedQuery, String traceId) {
        long esStart = System.nanoTime();
        try {
            if (esService == null) {
                return mysqlKeywordFallback(normalizedQuery, traceId);
            }
            List<com.leego.entity.ProductKeywordHit> products = esService.query(normalizedQuery, KEYWORD_TOP_K);
            log.info("[{}] ES关键词召回 - hits={}, elapsedMs={}",
                    traceId, products.size(), elapsedMillis(esStart));
            if (products.isEmpty()) {
                log.info("[{}] ES关键词无命中，降级 MySQL FULLTEXT", traceId);
                return mysqlKeywordFallback(normalizedQuery, traceId);
            }
            return products.stream()
                    .map(hit -> new ScoredProduct(hit.getProductId(), hit.getRelevance(), "keyword"))
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            log.warn("[{}] ES关键词召回失败 - elapsedMs={}",
                    traceId, elapsedMillis(esStart), ex);
            return mysqlKeywordFallback(normalizedQuery, traceId);
        }
    }

    private List<ScoredProduct> mysqlKeywordFallback(String normalizedQuery, String traceId) {
        long start = System.nanoTime();
        try {
            List<com.leego.entity.ProductKeywordHit> products = productMapper.fullTextSearch(
                    expandKeywordQuery(normalizedQuery), KEYWORD_TOP_K);
            if (products.isEmpty() && isSingleChineseTerm(normalizedQuery)) {
                products = productMapper.shortKeywordSearch(normalizedQuery, KEYWORD_TOP_K);
            }
            log.info("[{}] MySQL关键词降级完成 - hits={}, elapsedMs={}",
                    traceId, products.size(), elapsedMillis(start));
            return products.stream()
                    .map(hit -> new ScoredProduct(hit.getProductId(), hit.getRelevance(), "keyword-fallback"))
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            log.warn("[{}] MySQL关键词降级也失败 - elapsedMs={}",
                    traceId, elapsedMillis(start), ex);
            return List.of();
        }
    }

    @Override
    public List<ProductInfo> findCandidates(
            String normalizedQuery,
            Double budget,
            int limit,
            String traceId
    ) {
        // VIP Tool 只拿有限候选窗口，避免把整批商品事实和报价塞进模型上下文。
        int safeLimit = Math.max(1, Math.min(limit, 20));
        List<Long> ids = rankCandidateProductIds(normalizedQuery, budget, safeLimit, traceId);
        if (ids.isEmpty()) {
            return List.of();
        }
        return hydrateProducts(ids.subList(0, Math.min(safeLimit, ids.size())), budget, traceId);
    }

    @Override
    public List<ProductInfo> hydrateProducts(List<Long> productIds, Double budget, String traceId) {
        if (productIds == null || productIds.isEmpty()) {
            return List.of();
        }
        // MySQL 是商品事实源；候选缓存只保存 ID 和分数，展示前必须回查最新商品和报价。
        long productStart = System.nanoTime();
        Map<Long, Product> productMap = productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product));
        double productReadMs = elapsedMillis(productStart);
        if (productMap.isEmpty()) {
            return List.of();
        }
        List<Long> existingIds = productIds.stream().filter(productMap::containsKey).toList();
        long priceStart = System.nanoTime();
        Map<Long, List<PlatformPrice>> pricesByProduct = platformPriceMapper
                .selectAvailableByProductIds(existingIds).stream()
                .collect(Collectors.groupingBy(PlatformPrice::getProductId));
        double priceReadMs = elapsedMillis(priceStart);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        List<ProductInfo> result = productIds.stream()
                .map(productId -> {
                    Product product = productMap.get(productId);
                    if (product == null) {
                        return null;
                    }
                    // 查询平台报价，用于比较价格并生成展示标签；本方法不增加搜索次数。
                    List<PlatformPrice> prices = pricesByProduct.getOrDefault(productId, List.of());
                    List<ProductInfo.PlatformInfo> platforms = prices.stream()
                            .filter(price -> price.getPrice() != null)
                            .map(price -> new ProductInfo.PlatformInfo(
                                    getPlatformName(price.getPlatformId()),
                                    price.getShopName(),
                                    price.getPrice().doubleValue(),
                                    price.getUpdatedAt() == null
                                            ? null : price.getUpdatedAt().format(formatter)))
                            .collect(Collectors.toList());
                    // 标签只解释当前预算和最低报价的关系，不参与候选重排。
                    List<String> reasons = buildBudgetReasons(prices, budget);
                    String tag = reasons.contains("最低价在预算内") ? "预算内选择"
                            : reasons.contains("略超预算") ? "略超预算"
                            : reasons.contains("超出预算较多") ? "超出预算较多" : "推荐考虑";
                    return new ProductInfo(productId, product.getName(), product.getMainImage(),
                            tag, reasons, platforms);
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        log.info("[{}] 商品展示回查 - requested={}, returned={}, productReadMs={}, priceReadMs={}",
                traceId, productIds.size(), result.size(), productReadMs, priceReadMs);
        return result;
    }

    /**
     * 关键词召回(MySQL FULLTEXT)。
     *
     * <p>关键词扩展只影响这一条召回路径，不改变向量查询和后续业务匹配使用的
     * 规范化查询。MySQL FULLTEXT 没有命中时，对单字中文使用短词兜底查询。</p>
     */
//    private List<ScoredProduct> keywordRecall(String normalizedQuery, String traceId) {
//        try {
//            String keywordQuery = expandKeywordQuery(normalizedQuery);
//            List<ProductKeywordHit> products = productMapper.fullTextSearch(keywordQuery, KEYWORD_TOP_K);
//            if (products.isEmpty() && isSingleChineseTerm(normalizedQuery)) {
//                // 中文单字可能被 FULLTEXT 分词器忽略，使用短词查询兜底。
//                products = productMapper.shortKeywordSearch(normalizedQuery, KEYWORD_TOP_K);
//            }
//            log.debug("[{}] 关键词召回完成 - query: {}, 结果数: {}",
//                    traceId, normalizedQuery, products.size());
//            return products.stream()
//                    .map(hit -> new ScoredProduct(hit.getProductId(), hit.getRelevance(), "keyword"))
//                    .collect(Collectors.toList());
//        } catch (Exception ex) {
//            log.info("[{}] 关键词召回失败", traceId, ex);
//            return List.of();
//        }
//    }

    /**
     * 向量召回(Embedding + Redis Vector Store)。
     * 用户问题的向量化由 Spring AI 的 RedisVectorStore 在 similaritySearch() 内部完成；
     * similarityThreshold 用于过滤完全无关的商品，避免只依赖 topK 带来噪声。
     */
    private List<ScoredProduct> vectorRecall(String normalizedQuery, String traceId) {
        long start = System.nanoTime();
        try {
            SearchRequest request = SearchRequest.builder()
                    .query(normalizedQuery)
                    .topK(VECTOR_TOP_K)
                    .similarityThreshold(vectorThreshold)
                    .build();
            List<Document> docs = vectorStore.similaritySearch(request);
            List<ScoredProduct> candidates = docs.stream()
                    .filter(doc -> doc.getMetadata().containsKey("productId"))
                    .map(doc -> new ScoredProduct(
                            Long.parseLong(doc.getMetadata().get("productId").toString()),
                            doc.getScore() == null ? 0.0 : doc.getScore(), "vector"))
                    .collect(Collectors.toList());
            log.info("[{}] vector recall complete - query={}, docs={}, candidates={}, elapsedMs={}",
                    traceId, normalizedQuery, docs.size(), candidates.size(), elapsedMillis(start));
            return candidates;
        } catch (Exception ex) {
            log.info("[{}] 向量召回失败 - query={}", traceId, normalizedQuery, ex);
            return List.of();
        }
    }

    /**
     * RRF 融合(Reciprocal Rank Fusion)。
     *
     * <p>公式为 {@code rrfScore = SUM(1 / (k + rank))}。两路结果按 productId
     * 合并去重；同一商品同时出现在关键词路和向量路时会累加两路排名贡献。
     * 缩放到 0~100 只改变数值量纲，不改变 RRF 原有排序。</p>
     */
    private List<ScoredProduct> rrfFusion(
            List<ScoredProduct> keywordCandidates,
            List<ScoredProduct> vectorCandidates
    ) {
        Map<Long, Double> scores = new HashMap<>();
        addRrfScores(scores, keywordCandidates);
        addRrfScores(scores, vectorCandidates);
        return scores.entrySet().stream()
                .map(entry -> new ScoredProduct(
                        entry.getKey(), entry.getValue() * RRF_SCORE_SCALE, "rrf"))
                .sorted(Comparator.comparingDouble(ScoredProduct::getScore).reversed())
                .collect(Collectors.toList());
    }

    private void addRrfScores(Map<Long, Double> scores, List<ScoredProduct> candidates) {
        for (int index = 0; index < candidates.size(); index++) {
            scores.merge(candidates.get(index).getProductId(),
                    1.0 / (RRF_K + index + 1), Double::sum);
        }
    }

    /**
     * 业务重排。
     *
     * <p>候选排序因素包括 RRF 相关性、预算适配、报价/商品信息完整度和搜索热度。
     * 对明确商品词先做词法命中过滤；没有词法命中时按最高 RRF 分数的相对阈值保留，
     * 并至少保留请求需要的候选数量，避免纯语义需求被过滤为空。</p>
     */
    private List<RankedProduct> businessRerank(
            List<ScoredProduct> candidates,
            String normalizedQuery,
            Double budget,
            int minimumCandidates,
            String traceId
    ) {
        if (candidates.isEmpty()) {
            return List.of();
        }
        long start = System.nanoTime();
        List<Long> productIds = candidates.stream()
                .map(ScoredProduct::getProductId)
                .collect(Collectors.toList());
        List<Product> products = productMapper.selectBatchIds(productIds);
        double productReadMs = elapsedMillis(start);
        Map<Long, Product> productMap = products.stream()
                .collect(Collectors.toMap(Product::getId, product -> product));

        // 对简短的中文商品名要求足够的连续词片段命中，防止“折叠自行车”
        // 仅因“折叠”召回手机支架，再被最少候选数兜底强行展示。
        Set<Long> lexicalMatchIds = products.stream()
                .filter(product -> matchesQuery(product, normalizedQuery))
                .map(Product::getId)
                .collect(Collectors.toSet());
        boolean guardWeakRecall = lexicalMatchIds.isEmpty()
                && isShortChineseProductPhrase(normalizedQuery);
        List<ScoredProduct> eligible = guardWeakRecall
                ? candidates.stream()
                        .filter(candidate -> {
                            Product product = productMap.get(candidate.getProductId());
                            return product != null
                                    && hasProductPhraseCoverage(product, normalizedQuery);
                        })
                        .toList()
                : candidates;
        List<ScoredProduct> filtered = eligible;
        if (lexicalMatchIds.isEmpty()) {
            // 没有词法命中时不能把所有向量候选都展示出来，只保留接近最高相关性的候选。
            double topScore = eligible.stream()
                    .map(ScoredProduct::getScore)
                    .filter(Objects::nonNull)
                    .max(Double::compareTo)
                    .orElse(0.0);
            double floor = topScore * noLexicalRelativeThreshold;
            filtered = eligible.stream()
                    .filter(candidate -> candidate.getScore() != null && candidate.getScore() >= floor)
                    .collect(Collectors.toList());
            if (filtered.size() < Math.min(minimumCandidates, eligible.size())) {
                filtered = eligible.stream().limit(minimumCandidates).collect(Collectors.toList());
            }
        } else if (lexicalMatchIds.size() >= minimumCandidates) {
            // 词法命中足够多时，过滤掉泛相似商品，避免类别串召回。
            filtered = eligible.stream()
                    .filter(candidate -> lexicalMatchIds.contains(candidate.getProductId()))
                    .collect(Collectors.toList());
        } else {
            // 词法命中太少说明查询表达和商品命名不连续；硬过滤会丢掉大量强替代品，
            // 因此保留完整候选，用排序加分把精确命中留在前面。
            filtered = eligible;
        }

        List<Long> filteredIds = filtered.stream().map(ScoredProduct::getProductId).toList();
        long priceStart = System.nanoTime();
        boolean hasBudget = budget != null && budget > 0;
        Map<Long, ProductPriceStats> priceStats = filteredIds.isEmpty()
                ? Map.of()
                : platformPriceMapper.selectAvailableStatsByProductIds(filteredIds, hasBudget).stream()
                        .collect(Collectors.toMap(ProductPriceStats::getProductId, stats -> stats));
        double priceReadMs = elapsedMillis(priceStart);
        Map<Long, Double> lowestPrices = new HashMap<>();
        if (hasBudget) {
            priceStats.values().stream()
                    .filter(stats -> stats.getMinPrice() != null)
                    .forEach(stats -> lowestPrices.put(stats.getProductId(), stats.getMinPrice()));
        }
        int maxSearchCount = productMap.values().stream()
                .map(Product::getSearchCount)
                .filter(Objects::nonNull)
                .filter(count -> count > 0)
                .max(Integer::compareTo)
                .orElse(0);

        List<RankedProduct> ranked = new ArrayList<>();
        for (ScoredProduct candidate : filtered) {
            Product product = productMap.get(candidate.getProductId());
            if (product == null) {
                continue;
            }
            double relevance = calculateRelevanceScore(candidate);
            double completeness = calculateDataCompletenessScore(product,
                    priceStats.get(product.getId()));
            double popularity = calculatePopularityScore(product, maxSearchCount);
            double lexicalBonus = lexicalMatchIds.contains(product.getId()) ? lexicalMatchBoost : 0;
            double rankScore;
            if (hasBudget) {
                // 有预算时：相关性保证准确，为主要业务排序因素。
                // 相关性 85% + 预算适配 5% + 信息完整度 5% + 搜索热度 2%。
                rankScore = 0.85 * relevance
                        + 0.05 * calculateBudgetFitScore(product, budget, lowestPrices)
                        + 0.05 * completeness + 0.02 * popularity + lexicalBonus;
            } else {
                // 没有预算时：相关性仍然是第一因素，完整度和热度只做轻量排序。
                // 相关性 93% + 信息完整度 5% + 搜索热度 2%。
                rankScore = 0.93 * relevance + 0.05 * completeness + 0.02 * popularity
                        + lexicalBonus;
            }
            ranked.add(RankedProduct.builder()
                    .productId(product.getId())
                    .rankScore(rankScore)
                    .build());
        }
        // 分数相同按 productId 排序，保证分页边界稳定，不因 Map/数据库返回顺序漂移。
        ranked.sort(Comparator.comparingDouble(RankedProduct::getRankScore)
                .reversed().thenComparing(RankedProduct::getProductId));
        log.info("[{}] 业务重排明细 - candidates={}, eligible={}, products={}, ranked={}, budgetPresent={}, productReadMs={}, priceReadMs={}, elapsedMs={}",
                traceId, candidates.size(), eligible.size(), products.size(), ranked.size(), hasBudget,
                productReadMs, priceReadMs, elapsedMillis(start));
        return ranked;
    }

    private double calculateRelevanceScore(ScoredProduct candidate) {
        // RRF 分数已经包含关键词、向量以及两路同时命中的累加结果，这里不再二次加分。
        return candidate.getScore() == null
                ? 0 : Math.max(0, Math.min(100, candidate.getScore()));
    }

    private double calculateBudgetFitScore(Product product, Double budget, Map<Long, Double> lowestPrices) {
        // 预算适配度分：预算内越贴近预算越高，超预算按超出比例扣分。
        // 预算内：70-100；略超预算 0%-20%：80-100；明显超预算 20%-100%：0-80；严重超预算 100%以上：0。
        Double lowestPrice = lowestPrices.get(product.getId());
        if (lowestPrice == null || budget == null || budget <= 0) {
            return 0;
        }
        double score = lowestPrice <= budget
                ? 100 - (budget - lowestPrice) / budget * 30
                : Math.max(0, 100 - (lowestPrice - budget) / budget * 100);
        return clampScore(score);
    }

    private double calculateDataCompletenessScore(Product product, ProductPriceStats priceStats) {
        // 信息完整度分：字段有内容就给分，和关键词是否命中无关。
        // 商品名称25 + 品牌15 + 分类15 + 平台价格数量20 + 商品描述15 + 规格参数10 = 100。
        double score = 0;
        if (hasText(product.getName())) score += 25;
        if (hasText(product.getBrand())) score += 15;
        if (hasText(product.getCategory())) score += 15;
        int priceCount = priceStats == null || priceStats.getAvailableCount() == null
                ? 0 : priceStats.getAvailableCount();
        // 平台报价最多按 PLATFORM_PRICE_COUNT 个计满，避免报价平台过多导致完整度超过 100。
        score += Math.min(priceCount, PLATFORM_PRICE_COUNT) * (20.0 / PLATFORM_PRICE_COUNT);
        if (hasText(product.getDescription())) score += 15;
        if (hasText(product.getSpecification())) score += 10;
        return clampScore(score);
    }

    private double calculatePopularityScore(Product product, int maxSearchCount) {
        // 搜索热度分：用 log1p 压缩 search_count，避免热门商品过度碾压相关性。
        if (product.getSearchCount() == null || product.getSearchCount() <= 0 || maxSearchCount <= 0) {
            return 0;
        }
        return clampScore(Math.log1p(product.getSearchCount())
                / Math.log1p(maxSearchCount) * 100);
    }

    private int clampScore(double score) {
        return (int) Math.max(0, Math.min(100, Math.round(score)));
    }

    private boolean matchesQuery(Product product, String normalizedQuery) {
        // 查询可能包含空格（例如品牌 + 品类），同时支持整句和逐词命中。
        if (product == null || normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        String searchableText = String.join(" ",
                Optional.ofNullable(product.getName()).orElse(""),
                Optional.ofNullable(product.getBrand()).orElse(""),
                Optional.ofNullable(product.getCategory()).orElse("")
        ).toLowerCase(Locale.ROOT);
        String compactQuery = normalizedQuery.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        if (searchableText.replaceAll("\\s+", "").contains(compactQuery)) {
            return true;
        }
        String[] terms = normalizedQuery.toLowerCase(Locale.ROOT).split("\\s+");
        return terms.length > 1 && Arrays.stream(terms)
                .filter(term -> term.length() >= 2)
                .allMatch(searchableText::contains);
    }

    private boolean isShortChineseProductPhrase(String query) {
        return query != null && query.matches("[\\p{IsHan}]{4,5}");
    }

    private boolean hasProductPhraseCoverage(Product product, String query) {
        String text = String.join(" ",
                Optional.ofNullable(product.getName()).orElse(""),
                Optional.ofNullable(product.getBrand()).orElse(""),
                Optional.ofNullable(product.getCategory()).orElse(""))
                .replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        int matches = 0;
        int pairs = query.length() - 1;
        for (int i = 0; i < pairs; i++) {
            if (text.contains(query.substring(i, i + 2))) {
                matches++;
            }
        }
        return matches >= Math.ceil(pairs * 0.6);
    }

    private String expandKeywordQuery(String normalizedQuery) {
        List<String> terms = new ArrayList<>();
        terms.add(normalizedQuery);
        if (normalizedQuery.contains("iphone")) terms.add("苹果手机");
        if (normalizedQuery.contains("apple")) terms.add("苹果");
        if (normalizedQuery.contains("跑鞋")) terms.add("跑步鞋");
        if (normalizedQuery.contains("主动降噪耳机")) terms.add("降噪耳机");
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

    private int countOverlap(List<ScoredProduct> first, List<ScoredProduct> second) {
        Set<Long> firstIds = first.stream().map(ScoredProduct::getProductId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return (int) second.stream().map(ScoredProduct::getProductId)
                .filter(Objects::nonNull).filter(firstIds::contains).distinct().count();
    }

    private double elapsedMillis(long startNanos) {
        return Math.round((System.nanoTime() - startNanos) / 1_000_000.0 * 1000.0) / 1000.0;
    }

    private List<String> buildBudgetReasons(List<PlatformPrice> prices, Double budget) {
        // 商品展示原因只根据当前预算和最低报价生成，不参与重排。
        if (budget == null || budget <= 0 || prices == null || prices.isEmpty()) {
            return List.of();
        }
        OptionalDouble minPrice = prices.stream()
                .filter(price -> price.getPrice() != null)
                .mapToDouble(price -> price.getPrice().doubleValue())
                .min();
        if (minPrice.isEmpty()) return List.of();
        double lowestPrice = minPrice.getAsDouble();
        if (lowestPrice <= budget) return List.of("最低价在预算内");
        return (lowestPrice - budget) / budget <= 0.2
                ? List.of("略超预算") : List.of("超出预算较多");
    }

    private String getPlatformName(Integer platformId) {
        // 简化映射，实际项目可改为注入 PlatformMapper 查询平台表。
        return Map.of(1, "京东", 2, "天猫", 3, "拼多多", 4, "抖音")
                .getOrDefault(platformId, "未知平台");
    }

    private String generateCandidateCacheKey(String normalizedQuery) {
        // 缓存 key 使用规范化查询的 MD5；预算不进入 key，命中后仍由业务重排处理预算。
        // indexVersion、RETRIEVAL_VERSION 和检索模式用于让商品/算法变化后自然隔离旧缓存。
        return String.format("%s:%s:%s:%s:%s", CANDIDATE_CACHE_PREFIX, indexVersion,
                RETRIEVAL_VERSION, normalizedRetrievalMode(), SecureUtil.md5(normalizedQuery));
    }

    private String normalizedRetrievalMode() {
        if (retrievalMode == null) {
            return "hybrid";
        }
        String mode = retrievalMode.trim().toLowerCase(Locale.ROOT);
        return "keyword".equals(mode) || "vector".equals(mode) ? mode : "hybrid";
    }

    private List<ScoredProduct> getCachedCandidates(String key, String traceId) {
        if (!searchCacheEnabled) return null;
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) return null;
            CandidateCachePayload payload = objectMapper.readValue(json, CandidateCachePayload.class);
            // schemaVersion 不兼容或候选为空时删除脏缓存，按未命中重新计算。
            if (payload.schemaVersion() != 1 || payload.candidates() == null
                    || payload.candidates().isEmpty()) {
                redisTemplate.delete(key);
                return null;
            }
            log.info("[{}] 命中搜索候选缓存，候选数: {}", traceId, payload.candidates().size());
            return payload.candidates().stream()
                    .map(item -> new ScoredProduct(item.productId(), item.score(), "rrf-cache"))
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            // 缓存是性能优化，读取异常不能阻断正常搜索。
            log.warn("[{}] 搜索候选缓存读取失败，按未命中处理", traceId, ex);
            return null;
        }
    }

    private void cacheCandidates(String key, List<ScoredProduct> candidates, String traceId) {
        if (!searchCacheEnabled || candidates == null || candidates.isEmpty()) return;
        try {
            List<CandidateCacheItem> items = candidates.stream()
                    .map(candidate -> new CandidateCacheItem(candidate.getProductId(), candidate.getScore()))
                    .collect(Collectors.toList());
            String json = objectMapper.writeValueAsString(new CandidateCachePayload(1, items));
            // Redis TTL 防止候选长期停留；写入异常同样不能影响本次搜索。
            redisTemplate.opsForValue().set(key, json, searchCacheTtlSeconds, TimeUnit.SECONDS);
            log.info("[{}] 搜索候选缓存写入成功，候选数: {}", traceId, items.size());
        } catch (Exception ex) {
            log.warn("[{}] 搜索候选缓存写入失败，不影响本次搜索", traceId, ex);
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Data
    @AllArgsConstructor
    private static class ScoredProduct {
        private Long productId;
        private Double score;
        private String source;
    }

    @Data
    @Builder
    private static class RankedProduct {
        private Long productId;
        private Double rankScore;
    }
}
