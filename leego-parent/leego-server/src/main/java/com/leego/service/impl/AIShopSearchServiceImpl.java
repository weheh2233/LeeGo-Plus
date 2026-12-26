package com.leego.service.impl;

import com.leego.dto.AISearchRequest;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.ProductMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.AISearchResult;
import com.leego.records.ProductInfo;
import com.leego.service.AIShopSearchService;
import com.leego.service.ProductCandidateSearchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 首页 AI 商品搜索服务。
 *
 * <p>本类保留首页搜索的业务副作用和页面编排：</p>
 * <ul>
 *     <li>创建和复用 queryId；</li>
 *     <li>首次搜索保存用户搜索历史；</li>
 *     <li>换一批只复用已保存的完整排序列表并分页；</li>
 *     <li>当前页商品展示后增加商品搜索次数。</li>
 * </ul>
 * <p>候选召回、融合、重排与商品事实回查由无副作用的 ProductCandidateSearchService
 * 负责，VIP 推荐 Tool 可以复用候选能力而不污染首页搜索会话。</p>
 */
@Slf4j
@Service
public class AIShopSearchServiceImpl implements AIShopSearchService {

    private static final int DEFAULT_PAGE_SIZE = 3;
    private static final int MAX_PAGE_SIZE = 10;

    private final ProductMapper productMapper;
    private final UserSearchRecordMapper searchRecordMapper;
    private final ProductCandidateSearchService candidateSearchService;
    private final ThreadPoolTaskExecutor searchCountExecutor;

    @Value("${leego.rag.index-version}")
    private String indexVersion;

    public AIShopSearchServiceImpl(
            ProductMapper productMapper,
            UserSearchRecordMapper searchRecordMapper,
            ProductCandidateSearchService candidateSearchService,
            @Qualifier("searchCountExecutor") ThreadPoolTaskExecutor searchCountExecutor
    ) {
        this.productMapper = productMapper;
        this.searchRecordMapper = searchRecordMapper;
        this.candidateSearchService = candidateSearchService;
        this.searchCountExecutor = searchCountExecutor;
    }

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

        // 查询规范化交给候选工具；首页服务只负责把规范化结果用于会话校验和编排。
        String normalizedQuery = candidateSearchService.normalizeQuery(request.getKeyword());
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

        // 候选服务负责召回、融合、重排；本服务继续负责 queryId、历史和页面计数等副作用。
        long rerankStart = System.currentTimeMillis();
        List<Long> rankedProductIds = candidateSearchService.rankCandidateProductIds(
                normalizedQuery, request.getBudget(), pageSize, traceId);

        log.info("[{}] 业务重排完成 - 候选数: {}, 耗时: {}ms",
                traceId, rankedProductIds.size(), System.currentTimeMillis() - rerankStart);

        // 仅首次创建搜索会话时保存历史；换一批沿用同一个 queryId，不新增也不修改历史。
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
        List<Long> ids = List.copyOf(productIds);
        long queuedAt = System.nanoTime();
        try {
            searchCountExecutor.execute(() -> updateProductSearchCounts(ids, traceId, queuedAt));
        } catch (Exception e) {
            log.warn("[{}] 商品搜索计数提交失败 - 商品数: {}，不影响搜索结果返回", traceId, ids.size(), e);
        }
    }

    private void updateProductSearchCounts(List<Long> productIds, String traceId, long queuedAt) {
        long startNanos = System.nanoTime();
        long queuedMs = TimeUnit.NANOSECONDS.toMillis(startNanos - queuedAt);
        try {
            int updatedRows = productMapper.batchIncrementSearchCount(productIds);
            log.info("[{}] 商品搜索计数更新完成 - 商品数: {}, 更新行数: {}, 排队: {}ms, 执行: {}ms",
                    traceId, productIds.size(), updatedRows, queuedMs,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
        } catch (Exception e) {
            log.warn("[{}] 商品搜索次数更新失败 - 商品数: {}, 排队: {}ms, 执行: {}ms，不影响搜索结果返回",
                    traceId, productIds.size(), queuedMs,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos), e);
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

        List<ProductInfo> products = candidateSearchService.hydrateProducts(
                pageProductIds, budget, traceId);
        log.info("[{}] MySQL回查完成 - 耗时: {}ms", traceId, System.currentTimeMillis() - hydrateStart);

        // 商品真正出现在当前搜索结果页时计数；隐藏候选、VIP Tool 候选和深度分析不计入。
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
            record.setIndexVersion(indexVersion);
            record.setRankerVersion("ranker-v2");
            LocalDateTime now = LocalDateTime.now();
            record.setCreatedAt(now);
            record.setLastActiveAt(now);

            searchRecordMapper.insert(record);
        } catch (Exception e) {
            log.error("保存搜索历史失败 - userId: {}, queryId: {}", userId, queryId, e);
        }
    }


    @Override
    public void rebuildVectorIndex() {
        log.info("触发向量索引重建");
        throw new UnsupportedOperationException("向量索引重建由InitVectorDatabaseConfig实现");
    }

}
