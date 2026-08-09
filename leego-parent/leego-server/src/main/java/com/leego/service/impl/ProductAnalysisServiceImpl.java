package com.leego.service.impl;

import com.leego.analysis.*;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    private final AnalysisContextFactory contextFactory;
    private final AnalysisSemanticCacheService semanticCacheService;
    private final ProductAnalysisAgentService agentService;
    private final AnalysisSnapshotService snapshotService;

    @Override
    public ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId) {
        long startTime = System.currentTimeMillis();

        try {
            AnalysisContext context = contextFactory.create(productId, userId, queryId);
            log.info("开始商品分析: productId={}, userId={}, queryId={}, budget={}",
                    productId, userId, context.queryId(), context.budget());
    //查向量库语义缓存
            AnalysisSnapshotService.Snapshot snapshot = semanticCacheService.find(context)
                    .map(hit -> snapshotService.copyCached(context, hit))
                    .orElseGet(() -> snapshotService.saveGenerated(context, agentService.analyze(context)));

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
        List<ProductAnalyzeVO.EvidenceInfo> evidence = payload.usedEvidence().stream()
                .map(item -> new ProductAnalyzeVO.EvidenceInfo(
                        item.evidenceId(), item.scope(), item.title(), item.content()))
                .toList();

        ProductAnalyzeVO.ProductAnalyzeVOBuilder builder = ProductAnalyzeVO.builder()
                .analysisId(snapshot.entity().getAnalysisId())
                .productId(context.productId())
                .productName(context.product().getName())
                .brand(context.product().getBrand())
                .category(context.product().getCategory())
                .budget(context.budget().doubleValue())
                .minPrice(context.minPrice() == null ? null : context.minPrice().doubleValue())
                .platforms(platforms)
                .ligouValue(calculation.ligouValue())
                .ligouLevel(calculation.ligouLevel())
                .summary(payload.analysis())
                .utilityScore(toDouble(calculation.utilityScore()))
                .marketFitScore(toDouble(calculation.marketFitScore()))
                .marketPerformanceScore(toDouble(calculation.marketPerformanceScore()))
                .baseScore(toDouble(calculation.baseScore()))
                .priceCoefficient(toDouble(calculation.priceCoefficient()))
                .scoreMode(calculation.scoreMode())
                .usedEvidence(evidence)
                .usedEvidenceIds(payload.usedEvidenceIds())
                .missingEvidence(payload.missingEvidence())
                .risks(payload.risks())
                .alternatives(payload.alternatives())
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
