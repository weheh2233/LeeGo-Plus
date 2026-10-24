package com.leego.analysis.scoring;

/**
 * 模型提交给理购值计算工具的分项分数。价格、预算和权重不允许由模型传入。
 */
public record LigouScoreInput(
        UtilityScores utility,
        MarketFitScores marketFit,
        MarketPerformanceScores marketPerformance
) {
    public record UtilityScores(
            double functionProfessionalism,
            double durabilityAndLifespan,
            double performanceAndParameters
    ) {
    }

    public record MarketFitScores(
            double budgetFit,
            double valueForMoney,
            double priceCompetitiveness
    ) {
    }

    public record MarketPerformanceScores(
            double salesAndMarketShare,
            double valueRetention,
            double brandPremium
    ) {
    }
}
