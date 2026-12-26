package com.leego.service.impl;

import com.leego.analysis.agent.ProductAnalysisAgentResult;
import com.leego.analysis.agent.ProductAnalysisAgentService;
import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.observability.AnalysisLogContext;
import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.analysis.scoring.LigouScoreInput;
import com.leego.analysis.scoring.LigouValueCalculator;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.AnalysisSnapshotPayload;
import com.leego.analysis.support.AnalysisSnapshotService;
import com.leego.entity.ProductAiAnalysis;
import com.leego.exception.BusinessException;
import com.leego.limit.RateLimitService;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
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

    /** 0 表示暂不限制每日真实模型调用次数；请求速率仍由 RateLimitInterceptor 控制。 */
    private static final int ANALYZE_DAILY_LIMIT = 0;

    private final ProductAnalysisAgentResult.ContextFactory contextFactory;
    private final AnalysisSemanticCacheService semanticCacheService;
    private final ProductAnalysisAgentService agentService;
    private final AnalysisSnapshotService snapshotService;
    private final com.leego.mapper.ProductAiAnalysisMapper analysisMapper;
    private final LigouValueCalculator calculator;
    private final RateLimitService rateLimitService;

    @Override
    public ProductAnalyzeVO getExistingAnalysis(String analysisId, Long userId) {
        if (userId == null) {
            throw new BusinessException(403, "用户未登录");
        }
        ProductAiAnalysis existing = analysisMapper.selectOwnedByAnalysisId(analysisId, userId);
        if (existing == null) {
            throw new BusinessException(404, "分析记录不存在或无权访问");
        }
        AnalysisContext context = contextFactory.createFromSnapshot(existing);
        return toResponse(context, snapshotService.reuseExisting(existing), false);
    }

    @Override
    public ProductAnalyzeVO analyzeProduct(Long productId, Long userId, String queryId, Double budget) {
        try (AnalysisLogContext ignored = AnalysisLogContext.open(productId)) {
            long startNanos = System.nanoTime();
            boolean success = false;
            log.info("event=analysis.request.start");
            try {
                ProductAnalyzeVO result = doAnalyzeProduct(productId, userId, queryId, budget);
                success = true;
                return result;
            } finally {
                log.info("event=analysis.request.end status={} elapsedMs={}",
                        success ? "success" : "failed", (System.nanoTime() - startNanos) / 1_000_000);
            }
        }
    }

    private ProductAnalyzeVO doAnalyzeProduct(Long productId, Long userId, String queryId, Double budget) {
        try {
            boolean explicitBudget = budget != null;
            AnalysisContext context = explicitBudget
                    ? contextFactory.create(productId, userId, queryId, budget)
                    : contextFactory.create(productId, userId, queryId);
            log.info("开始商品分析: productId={}, userId={}, queryId={}, budget={}",
                    productId, userId, context.queryId(), context.budget());

            // 同一「用户+商品+搜索」已有快照时直接复用，避免从历史/原分析页反复进入时重复调用模型。
            ProductAiAnalysis existing = analysisMapper.selectLatestByProductQueryUser(
                    productId, userId, context.queryId());
            if (existing != null) {
                if (!explicitBudget) {
                    // 调用方没显式指定预算（历史记录/收藏等恢复入口）时按“查看原分析”处理：
                    // 直接用最新快照，并切换到快照记录的预算，保证展示的预算与 K 系数来自同一次分析。
                    AnalysisContext restoredContext =
                            contextWithSnapshotBudget(contextFactory, productId, userId, context, existing);
                    log.info("商品分析恢复已有快照: analysisId={}, productId={}, queryId={}, budget={}",
                            existing.getAnalysisId(), productId, restoredContext.queryId(), restoredContext.budget());
                    return toResponse(restoredContext, snapshotService.reuseExisting(existing));
                }
                // 显式传入预算时必须一致才复用，否则用户补充/修改预算后仍会拿到旧结果。
                if (sameBudget(existing.getBudget(), context.budget())) {
                    log.info("商品分析复用已有快照: analysisId={}, productId={}, queryId={}",
                            existing.getAnalysisId(), productId, context.queryId());
                    return toResponse(context, snapshotService.reuseExisting(existing));
                }
            }
    //查向量库语义缓存
            AnalysisSnapshotService.Snapshot snapshot;
            try {
                snapshot = semanticCacheService.find(context)
                        // A cache hit is already a usable analysis. Copying it would create a
                        // duplicate database row every time another query hit the cache.
                        .map(hit -> {
                            log.info("event=analysis.cache.hit analysisId={}", hit.snapshot().getAnalysisId());
                            return snapshotService.reuseExisting(hit.snapshot());
                        })
                        .orElseGet(() -> {
                            log.info("event=analysis.cache.miss");
                            requireAnalyzeQuota(userId);
                            return snapshotService.saveGenerated(context, agentService.analyze(context));
                        });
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

            return result;

        } catch (IllegalArgumentException | SecurityException e) {
            throw e;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.error("商品分析失败: productId={}", productId, e);
            throw new RuntimeException("商品分析失败: " + e.getMessage(), e);
        }
    }

    /** 日配额关闭期间不扣次数；设为正数即可恢复每日真实模型调用上限。 */
    private void requireAnalyzeQuota(Long userId) {
        if (ANALYZE_DAILY_LIMIT > 0
                && !rateLimitService.consumeDaily("quota:analyze:u" + userId + ":" + LocalDate.now(), ANALYZE_DAILY_LIMIT)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "今日分析次数已用完，请明天再试");
        }
    }

    private ProductAnalyzeVO toResponse(
            AnalysisContext context,
            AnalysisSnapshotService.Snapshot snapshot
    ) {
        return toResponse(context, snapshot, true);
    }

    private ProductAnalyzeVO toResponse(
            AnalysisContext context,
            AnalysisSnapshotService.Snapshot snapshot,
            boolean recalculateForBudget
    ) {
        AnalysisSnapshotPayload payload = snapshot.payload();
        LigouScoreInput scores = payload.scores();
        LigouCalculationResult calculation = payload.calculation();
        if (recalculateForBudget && context.budget() != null && scores != null) {
            // 分析内容可以跨用户共享，但预算系数必须按当前用户自己的预算重算。
            try {
                calculation = calculator.calculate(scores, context.minPrice(), context.budget());
            } catch (RuntimeException e) {
                log.warn("按当前预算重算理购值失败，沿用缓存结果: productId={}, analysisId={}",
                        context.productId(), snapshot.entity().getAnalysisId(), e);
            }
        }
        List<ProductAnalyzeVO.PlatformInfo> platforms = context.platformPrices().stream()
                .map(price -> new ProductAnalyzeVO.PlatformInfo(
                        String.valueOf(price.getPlatformId()),
                        price.getShopName(),
                        price.getPrice() == null ? null : price.getPrice().doubleValue()))
                .toList();
        List<ProductAnalyzeVO.EvidenceInfo> evidence = safeList(payload.usedEvidence()).stream()
                .map(item -> new ProductAnalyzeVO.EvidenceInfo(
                        item.evidenceId(), item.scope(), item.title(), item.content(),
                        item.sourceFile(), item.sourceUrl(), item.chunkIndex()))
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

    /**
     * 复用快照前对齐预算：快照可能是在用户补填预算后生成的，而搜索记录里保存的是原始预算。
     */
    private AnalysisContext contextWithSnapshotBudget(
            ProductAnalysisAgentResult.ContextFactory contextFactory,
            Long productId,
            Long userId,
            AnalysisContext context,
            ProductAiAnalysis existing
    ) {
        if (sameBudget(existing.getBudget(), context.budget())) {
            return context;
        }
        if (existing.getBudget() == null) {
            // 快照是无预算分析，即使搜索记录里有预算，也不能用 searchRecord 预算重算 K。
            return new AnalysisContext(
                    context.productId(), context.userId(), context.queryId(), context.normalizedQuery(),
                    null, context.product(), context.platformPrices(), context.minPrice(),
                    context.productContent(), context.semanticCacheText(), "NO_BUDGET",
                    context.contentVersion(), context.priceVersion());
        }
        return contextFactory.create(productId, userId, context.queryId(), existing.getBudget().doubleValue());
    }

    private boolean sameBudget(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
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
