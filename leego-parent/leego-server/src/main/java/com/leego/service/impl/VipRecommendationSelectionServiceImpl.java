package com.leego.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.recommendation.ProductRecommendationCard;
import com.leego.analysis.session.recommendation.ProductRecommendationPayload;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.AnalysisSessionMapper;
import com.leego.mapper.AnalysisSessionMessageMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import com.leego.service.ProductCandidateSearchService;
import com.leego.service.VipRecommendationSelectionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 推荐卡片到标准分析的后端闭环。
 *
 * <p>客户端只提交 sessionId/productId；名称、价格和候选归属全部从 MySQL 中
 * 已持久化的推荐载荷读取，不能通过请求体伪造。</p>
 */
@Slf4j
@Service
public class VipRecommendationSelectionServiceImpl implements VipRecommendationSelectionService {

    private static final int RECOMMENDATION_HISTORY_LIMIT = 100;
    private static final String VIP_RANKER_VERSION = "vip-ranker-v1";

    private final AnalysisSessionMapper sessionMapper;
    private final AnalysisSessionMessageMapper messageMapper;
    private final UserSearchRecordMapper searchRecordMapper;
    private final ProductAnalysisService productAnalysisService;
    private final ProductCandidateSearchService candidateSearchService;
    private final ObjectMapper objectMapper;
    private final String indexVersion;

    public VipRecommendationSelectionServiceImpl(
            AnalysisSessionMapper sessionMapper,
            AnalysisSessionMessageMapper messageMapper,
            UserSearchRecordMapper searchRecordMapper,
            ProductAnalysisService productAnalysisService,
            ProductCandidateSearchService candidateSearchService,
            ObjectMapper objectMapper,
            @Value("${leego.rag.index-version}") String indexVersion
    ) {
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.searchRecordMapper = searchRecordMapper;
        this.productAnalysisService = productAnalysisService;
        this.candidateSearchService = candidateSearchService;
        this.objectMapper = objectMapper;
        this.indexVersion = indexVersion;
    }

    @Override
    public ProductAnalyzeVO analyzeRecommendedProduct(Long userId, String sessionId, Long productId) {
        if (userId == null) {
            throw new SecurityException("请先登录");
        }
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("会话ID不能为空");
        }
        if (productId == null || productId <= 0) {
            throw new IllegalArgumentException("商品ID必须大于0");
        }

        AnalysisSession session = sessionMapper.selectBySessionId(sessionId.trim());
        if (session == null || !userId.equals(session.getUserId())) {
            throw new SecurityException("追问会话不存在或无权访问");
        }

        ProductRecommendationPayload recommendation = findRecommendation(session, productId);
        RecommendationContext context = recommendation.recommendationContext();
        String queryId = newQueryId();
        UserSearchRecord searchRecord = buildSearchRecord(userId, queryId, context, recommendation);
        if (searchRecordMapper.insert(searchRecord) != 1) {
            throw new IllegalStateException("推荐商品搜索上下文创建失败");
        }

        try {
            log.info("用户已选择候选商品，开始单商品深度分析: sessionId={}, productId={}", sessionId, productId);
            return productAnalysisService.analyzeProduct(productId, userId, queryId);
        } catch (RuntimeException ex) {
            log.error("推荐商品标准分析失败: sessionId={}, productId={}, queryId={}",
                    sessionId, productId, queryId, ex);
            throw ex;
        }
    }

    private ProductRecommendationPayload findRecommendation(
            AnalysisSession session,
            Long productId
    ) {
        List<AnalysisSessionMessage> messages = messageMapper.selectLatest(
                session.getId(), RECOMMENDATION_HISTORY_LIMIT);
        for (AnalysisSessionMessage message : messages) {
            if (!"ASSISTANT".equals(message.getRole())
                    || !"COMPLETED".equals(message.getStatus())
                    || !"PRODUCT_RECOMMENDATION".equals(message.getMessageType())
                    || message.getPayloadJson() == null
                    || message.getPayloadJson().isBlank()) {
                continue;
            }
            ProductRecommendationPayload payload = readPayload(message.getPayloadJson());
            if (payload.recommendations().stream()
                    .anyMatch(card -> productId.equals(card.productId()))) {
                return payload;
            }
        }
        throw new IllegalArgumentException("商品不属于当前会话的有效推荐结果");
    }

    private ProductRecommendationPayload readPayload(String json) {
        try {
            ProductRecommendationPayload payload =
                    objectMapper.readValue(json, ProductRecommendationPayload.class);
            if (payload == null || payload.recommendationContext() == null
                    || payload.recommendations() == null || payload.recommendations().isEmpty()) {
                throw new IllegalArgumentException("推荐卡片载荷为空");
            }
            return payload;
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("推荐卡片载荷无法解析", ex);
        }
    }

    private UserSearchRecord buildSearchRecord(
            Long userId,
            String queryId,
            RecommendationContext context,
            ProductRecommendationPayload recommendation
    ) {
        List<Long> productIds = recommendation.recommendations().stream()
                .map(ProductRecommendationCard::productId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            throw new IllegalArgumentException("推荐结果不包含有效商品");
        }
        UserSearchRecord record = new UserSearchRecord();
        record.setUserId(userId);
        record.setQueryId(queryId);
        String queryText = buildQueryText(context);
        String normalizedQuery = candidateSearchService.normalizeQuery(queryText);
        record.setKeyword(normalizedQuery.isBlank() ? queryText : normalizedQuery);
        record.setBudget(resolveBudget(context));
        record.setResultCount(productIds.size());
        record.setResultProductIds(productIds.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse(""));
        record.setIndexVersion(indexVersion);
        record.setRankerVersion(VIP_RANKER_VERSION);
        LocalDateTime now = LocalDateTime.now();
        record.setCreatedAt(now);
        record.setLastActiveAt(now);
        return record;
    }

    private String buildQueryText(RecommendationContext context) {
        List<String> parts = new ArrayList<>();
        if (context.getQueryText() != null) parts.add(context.getQueryText());
        if (context.getCategory() != null) parts.add(context.getCategory().getValue());
        if (context.getUseCases() != null) parts.addAll(context.getUseCases());
        if (context.getMustHave() != null) parts.addAll(context.getMustHave());
        if (context.getPreferences() != null) parts.addAll(context.getPreferences());
        if (context.getExclude() != null && !context.getExclude().isEmpty()) {
            parts.add("不含 " + String.join(" ", context.getExclude()));
        }
        return parts.stream().filter(value -> value != null && !value.isBlank())
                .map(String::trim).distinct()
                .reduce((left, right) -> left + " " + right)
                .orElse("VIP 推荐商品");
    }

    private Double resolveBudget(RecommendationContext context) {
        if (context.getBudget() == null) return null;
        if (context.getBudget().getMax() != null) return context.getBudget().getMax().doubleValue();
        return context.getBudget().getMin() == null ? null : context.getBudget().getMin().doubleValue();
    }

    private String newQueryId() {
        return "q_vip_" + UUID.randomUUID().toString().replace("-", "");
    }
}
