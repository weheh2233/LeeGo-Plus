package com.leego.analysis;

import java.math.BigDecimal;

public record LigouCalculationResult(
        BigDecimal utilityScore,
        BigDecimal marketFitScore,
        BigDecimal marketPerformanceScore,
        BigDecimal baseScore,
        BigDecimal priceCoefficient,
        Integer ligouValue,
        String ligouLevel,
        String scoreMode
) {
}
