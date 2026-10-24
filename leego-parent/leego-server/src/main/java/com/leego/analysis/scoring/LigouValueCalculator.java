package com.leego.analysis.scoring;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class LigouValueCalculator {

    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);

    public LigouCalculationResult calculate(
            LigouScoreInput input,
            BigDecimal lowestAvailablePrice,
            BigDecimal budget
    ) {
        if (input == null || input.utility() == null) {
            throw new IllegalArgumentException("U 的全部分项不能为空");
        }

        LigouScoreInput.UtilityScores utility = input.utility();
        validateScore("功能专业度", utility.functionProfessionalism());
        validateScore("耐用性与寿命", utility.durabilityAndLifespan());
        validateScore("性能与参数", utility.performanceAndParameters());

        BigDecimal u = weighted(
                utility.functionProfessionalism(), 0.40,
                utility.durabilityAndLifespan(), 0.30,
                utility.performanceAndParameters(), 0.30
        );
        BigDecimal w = null;
        if (input.marketPerformance() != null) {
            LigouScoreInput.MarketPerformanceScores market = input.marketPerformance();
            validateScore("销量与市占率", market.salesAndMarketShare());
            validateScore("保值率", market.valueRetention());
            validateScore("品牌溢价", market.brandPremium());
            w = weighted(
                    market.salesAndMarketShare(), 0.40,
                    market.valueRetention(), 0.35,
                    market.brandPremium(), 0.25
            );
        }

        if (budget == null) {
            return new LigouCalculationResult(
                    scale(u), null, scale(w), null,
                    null, null, null, "NO_BUDGET"
            );
        }
        if (budget.signum() <= 0) {
            throw new IllegalArgumentException("预算必须大于 0");
        }

        if (lowestAvailablePrice == null) {
            return new LigouCalculationResult(
                    scale(u), null, scale(w), null,
                    null, null, null, "NO_PRICE"
            );
        }
        if (lowestAvailablePrice.signum() < 0) {
            throw new IllegalArgumentException("商品价格不能小于 0");
        }
        if (input.marketFit() == null) {
            throw new IllegalArgumentException("存在在售报价时，M 的全部分项不能为空");
        }

        LigouScoreInput.MarketFitScores marketFit = input.marketFit();
        validateScore("预算契合度", marketFit.budgetFit());
        validateScore("质价比指数", marketFit.valueForMoney());
        validateScore("价格竞争力", marketFit.priceCompetitiveness());
        BigDecimal m = weighted(
                marketFit.budgetFit(), 0.40,
                marketFit.valueForMoney(), 0.20,
                marketFit.priceCompetitiveness(), 0.40
        );
        String scoreMode = "UM";
        BigDecimal baseScore;
        if (w == null) {
            baseScore = u.multiply(BigDecimal.valueOf(0.40))
                    .add(m.multiply(BigDecimal.valueOf(0.30)))
                    .divide(BigDecimal.valueOf(0.70), 6, RoundingMode.HALF_UP);
        } else {
            baseScore = u.multiply(BigDecimal.valueOf(0.40))
                    .add(m.multiply(BigDecimal.valueOf(0.30)))
                    .add(w.multiply(BigDecimal.valueOf(0.30)));
            scoreMode = "UMW";
        }

        BigDecimal coefficient = calculatePriceCoefficient(lowestAvailablePrice, budget);
        BigDecimal finalScore = baseScore.multiply(coefficient)
                .max(BigDecimal.ZERO)
                .min(ONE_HUNDRED);
        int ligouValue = finalScore.setScale(0, RoundingMode.HALF_UP).intValueExact();

        return new LigouCalculationResult(
                scale(u), scale(m), scale(w), scale(baseScore), scale(coefficient),
                ligouValue, levelOf(ligouValue), scoreMode
        );
    }

    private BigDecimal calculatePriceCoefficient(BigDecimal price, BigDecimal budget) {
        if (price.compareTo(budget) > 0) {
            return BigDecimal.ONE.subtract(
                    price.subtract(budget).divide(budget, 8, RoundingMode.HALF_UP)
            ).max(BigDecimal.ZERO);
        }

        BigDecimal centerPrice = budget.multiply(BigDecimal.valueOf(0.5));
        if (price.compareTo(centerPrice) >= 0) {
            return BigDecimal.ONE;
        }

        BigDecimal reward = centerPrice.subtract(price)
                .divide(centerPrice, 8, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(0.2));
        return BigDecimal.ONE.add(reward).min(BigDecimal.valueOf(1.2));
    }

    private BigDecimal weighted(
            double first, double firstWeight,
            double second, double secondWeight,
            double third, double thirdWeight
    ) {
        return BigDecimal.valueOf(first).multiply(BigDecimal.valueOf(firstWeight))
                .add(BigDecimal.valueOf(second).multiply(BigDecimal.valueOf(secondWeight)))
                .add(BigDecimal.valueOf(third).multiply(BigDecimal.valueOf(thirdWeight)));
    }

    private void validateScore(String name, double score) {
        if (!Double.isFinite(score) || score < 0 || score > 100) {
            throw new IllegalArgumentException(name + "必须是 0-100 的有限数值");
        }
    }

    private String levelOf(int score) {
        if (score >= 90) {
            return "强烈推荐";
        }
        if (score >= 70) {
            return "推荐购买";
        }
        if (score >= 50) {
            return "需要注意";
        }
        if (score >= 30) {
            return "谨慎购买";
        }
        return "极不推荐";
    }

    private BigDecimal scale(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }
}
