package com.leego.service.impl;

import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.AnalysisSnapshotPayload;
import com.leego.analysis.support.AnalysisSnapshotService;
import com.leego.entity.ProductAiAnalysis;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI深度决策分析服务实现类（重构版）
 *
 * 安全设计：
 * - 只接收 productId，不信任客户端传递的商品信息
 * - 从 MySQL 查询商品事实数据
 * - userId 从 JWT Token 中获取
 *
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductAnalysisServiceImpl implements ProductAnalysisService {

    private final ProductAnalysisAgentResult.ContextFactory contextFactory;
    private final AnalysisSemanticCacheService semanticCacheService;
    private final ProductAnalysisAgentService agentService;
    private final AnalysisSnapshotService snapshotService;
    private final com.leego.mapper.ProductAiAnalysisMapper analysisMapper;

    @Override
    public ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId) {
        long startTime = System.currentTimeMillis();

        try {
            AnalysisContext context = contextFactory.create(productId, userId, queryId);
            log.info("开始商品分析: productId={}, userId={}, queryId={}, budget={}",
                    productId, userId, context.queryId(), context.budget());

            // 同一「用户+商品+搜索」已有快照时直接复用，避免从历史/原分析页反复进入时重复调用模型。
            ProductAiAnalysis existing = analysisMapper.selectLatestByProductQueryUser(
                    productId, userId, context.queryId());
            if (existing != null) {
                log.info("商品分析复用已有快照: analysisId={}, productId={}, queryId={}",
                        existing.getAnalysisId(), productId, context.queryId());
                return toResponse(context, snapshotService.reuseExisting(existing));
            }
    //查向量库语义缓存
            AnalysisSnapshotService.Snapshot snapshot;
            try {
                snapshot = semanticCacheService.find(context)
                        // A cache hit is already a usable analysis. Copying it would create a
                        // duplicate database row every time another query hit the cache.
                        .map(hit -> snapshotService.reuseExisting(hit.snapshot()))
                        .orElseGet(() -> snapshotService.saveGenerated(context, agentService.analyze(context)));
            } catch (DuplicateKeyException ex) {
                // Two requests for the same user/product/query may miss the cache together.
                // The database uniqueness constraint elects one writer; the other reuses it.
                ProductAiAnalysis concurrent = analysisMapper.selectLatestByProductQueryUser(
                        productId, userId, context.queryId());
                if (concurrent == null) {
                    throw ex;
                }
                log.info("商品分析并发写入已复用现有快照: analysisId={}, productId={}, queryId={}",
                        concurrent.getAnalysisId(), productId, context.queryId());
                snapshot = snapshotService.reuseExisting(concurrent);
            }

            ProductAnalyzeVO result = toResponse(context, snapshot);

            long endTime = System.currentTimeMillis();
            log.info("⏱️ 商品分析完成: productId={}, 耗时={} ms", productId, (endTime - startTime));

            return result;

        } catch (IllegalArgumentException | SecurityException e) {
            throw e;
        } catch (Exception e) {
            log.error("商品分析失败: productId={}", productId, e);
            throw new RuntimeException("商品分析失败: " + e.getMessage(), e);
        }
    }

    private ProductAnalyzeVO toResponse(
            AnalysisContext context,
            AnalysisSnapshotService.Snapshot snapshot
    ) {
        AnalysisSnapshotPayload payload = snapshot.payload();
        LigouCalculationResult calculation = payload.calculation();
        LigouScoreInput scores = payload.scores();
        List<ProductAnalyzeVO.PlatformInfo> platforms = context.platformPrices().stream()
                .map(price -> new ProductAnalyzeVO.PlatformInfo(
                        String.valueOf(price.getPlatformId()),
                        price.getShopName(),
                        price.getPrice() == null ? null : price.getPrice().doubleValue()))
                .toList();
        List<ProductAnalyzeVO.EvidenceInfo> evidence = safeList(payload.usedEvidence()).stream()
                .map(item -> new ProductAnalyzeVO.EvidenceInfo(
                        item.evidenceId(), item.scope(), item.title(), item.content()))
                .toList();

        Double budget = context.budget() == null ? null : context.budget().doubleValue();
        ProductAnalyzeVO.ProductAnalyzeVOBuilder builder = ProductAnalyzeVO.builder()
                .analysisId(snapshot.entity().getAnalysisId())
                .queryId(context.queryId())
                .productId(context.productId())
                .productName(context.product().getName())
                .brand(context.product().getBrand())
                .category(context.product().getCategory())
                .budget(budget)
                .minPrice(context.minPrice() == null ? null : context.minPrice().doubleValue())
                .platforms(platforms)
                .ligouValue(calculation == null ? null : calculation.ligouValue())
                .ligouLevel(calculation == null ? null : calculation.ligouLevel())
                .summary(payload.analysis())
                .utilityScore(toDouble(calculation == null ? null : calculation.utilityScore()))
                .marketFitScore(toDouble(calculation == null ? null : calculation.marketFitScore()))
                .marketPerformanceScore(toDouble(calculation == null ? null : calculation.marketPerformanceScore()))
                .baseScore(toDouble(calculation == null ? null : calculation.baseScore()))
                .priceCoefficient(toDouble(calculation == null ? null : calculation.priceCoefficient()))
                .scoreMode(calculation == null ? null : calculation.scoreMode())
                .usedEvidence(evidence)
                .usedEvidenceIds(safeList(payload.usedEvidenceIds()))
                .missingEvidence(safeList(payload.missingEvidence()))
                .risks(safeList(payload.risks()))
                .alternatives(safeList(payload.alternatives()))
                .legalWarning(payload.legalWarning())
                .culturalHeritage(payload.culturalHeritage())
                .zeroCostAlternative(payload.zeroCostAlternative());

        if (scores != null && scores.utility() != null) {
            builder.utilityDetails(Map.of(
                    "functionProfessionalism", scores.utility().functionProfessionalism(),
                    "durabilityAndLifespan", scores.utility().durabilityAndLifespan(),
                    "performanceAndParameters", scores.utility().performanceAndParameters()));
        }
        if (scores != null && scores.marketFit() != null) {
            builder.marketFitDetails(Map.of(
                    "budgetFit", scores.marketFit().budgetFit(),
                    "valueForMoney", scores.marketFit().valueForMoney(),
                    "priceCompetitiveness", scores.marketFit().priceCompetitiveness()));
        }
        if (scores != null && scores.marketPerformance() != null) {
            builder.marketPerformanceDetails(Map.of(
                    "salesAndMarketShare", scores.marketPerformance().salesAndMarketShare(),
                    "valueRetention", scores.marketPerformance().valueRetention(),
                    "brandPremium", scores.marketPerformance().brandPremium()));
        }
        return builder.build();
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private Double toDouble(java.math.BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }

    @Override
    public List<ProductAnalyzeVO> analyzeBatchProducts(List<Long> productIds, Long userId, String queryId) {
        return productIds.stream()
            .map(productId -> analyzeProduct(productId, userId, queryId))
            .collect(Collectors.toList());
    }
}
