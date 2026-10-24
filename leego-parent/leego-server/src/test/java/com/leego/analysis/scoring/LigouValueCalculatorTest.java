package com.leego.analysis.scoring;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LigouValueCalculatorTest {

    private final LigouValueCalculator calculator = new LigouValueCalculator();

    @Test
    void normalizesOriginalWeightsWhenMarketPerformanceIsMissing() {
        LigouCalculationResult result = calculator.calculate(
                input(80, 70, null),
                BigDecimal.valueOf(150),
                BigDecimal.valueOf(200)
        );

        assertEquals("UM", result.scoreMode());
        assertEquals(new BigDecimal("75.71"), result.baseScore());
        assertEquals(new BigDecimal("1.00"), result.priceCoefficient());
        assertEquals(76, result.ligouValue());
        assertEquals("推荐购买", result.ligouLevel());
    }

    @Test
    void usesAllOriginalWeightsWhenMarketPerformanceExists() {
        LigouCalculationResult result = calculator.calculate(
                input(80, 70, 60.0),
                BigDecimal.valueOf(50),
                BigDecimal.valueOf(200)
        );

        assertEquals("UMW", result.scoreMode());
        assertEquals(new BigDecimal("71.00"), result.baseScore());
        assertEquals(new BigDecimal("1.10"), result.priceCoefficient());
        assertEquals(78, result.ligouValue());
    }

    @Test
    void returnsNoFinalValueWhenNoAvailablePriceExists() {
        LigouCalculationResult result = calculator.calculate(
                input(80, 70, null),
                null,
                BigDecimal.valueOf(200)
        );

        assertNull(result.priceCoefficient());
        assertNull(result.marketFitScore());
        assertNull(result.baseScore());
        assertNull(result.ligouValue());
        assertNull(result.ligouLevel());
        assertEquals("NO_PRICE", result.scoreMode());
    }

    @Test
    void returnsNoFinalValueWhenBudgetIsMissing() {
        LigouCalculationResult result = calculator.calculate(
                input(80, 70, 60.0),
                BigDecimal.valueOf(150),
                null
        );

        assertEquals(new BigDecimal("80.00"), result.utilityScore());
        assertEquals(new BigDecimal("60.00"), result.marketPerformanceScore());
        assertNull(result.marketFitScore());
        assertNull(result.baseScore());
        assertNull(result.priceCoefficient());
        assertNull(result.ligouValue());
        assertNull(result.ligouLevel());
        assertEquals("NO_BUDGET", result.scoreMode());
    }

    @Test
    void rejectsScoresOutsideZeroToOneHundred() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(
                input(101, 70, null),
                BigDecimal.valueOf(100),
                BigDecimal.valueOf(200)
        ));
    }

    private LigouScoreInput input(double u, double m, Double w) {
        return new LigouScoreInput(
                new LigouScoreInput.UtilityScores(u, u, u),
                new LigouScoreInput.MarketFitScores(m, m, m),
                w == null ? null : new LigouScoreInput.MarketPerformanceScores(w, w, w)
        );
    }
}
