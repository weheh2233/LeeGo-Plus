package com.leego.rag.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetrievalMetricsTest {

    private static final Map<Long, Integer> GRADES = Map.of(
            1L, 3,
            2L, 2,
            3L, 0,
            4L, 1
    );

    @Test
    void recallAndPrecisionUseStrongRelevanceByDefault() {
        List<Long> ranked = List.of(4L, 3L, 2L, 1L);

        assertEquals(1.0, RetrievalMetrics.recallAtK(ranked, GRADES, 4, 2), 1e-9);
        assertEquals(0.5, RetrievalMetrics.precisionAtK(ranked, GRADES, 4, 2), 1e-9);
    }

    @Test
    void ndcgRewardsHigherGradesAtTop() {
        List<Long> ranked = List.of(4L, 3L, 2L, 1L);

        // DCG  = 1 + 1.5 + 7/log2(5) = 5.5147
        // IDCG = 7 + 3/log2(3) + 1/2 = 9.3928
        assertEquals(0.587, RetrievalMetrics.ndcgAtK(ranked, GRADES, 4), 1e-3);
    }

    @Test
    void mrrUsesFirstStronglyRelevantItem() {
        assertEquals(1.0 / 3.0,
                RetrievalMetrics.mrr(List.of(4L, 3L, 2L, 1L), GRADES, 2),
                1e-9);
    }

    @Test
    void unlabeledQueryReturnsNaN() {
        assertTrue(Double.isNaN(RetrievalMetrics.recallAtK(List.of(1L), Map.of(), 10, 2)));
        assertTrue(Double.isNaN(RetrievalMetrics.ndcgAtK(List.of(1L), Map.of(), 10)));
        assertTrue(Double.isNaN(RetrievalMetrics.mrr(List.of(1L), Map.of(), 2)));
        assertTrue(Double.isNaN(RetrievalMetrics.precisionAtK(List.of(1L), Map.of(), 10, 2)));
    }

    @Test
    void emptyRankingScoresZeroWhenGoldExists() {
        assertEquals(0.0, RetrievalMetrics.recallAtK(List.of(), GRADES, 20, 2), 1e-9);
        assertEquals(0.0, RetrievalMetrics.mrr(List.of(), GRADES, 2), 1e-9);
        assertEquals(0.0, RetrievalMetrics.ndcgAtK(List.of(), GRADES, 10), 1e-9);
    }

    @Test
    void budgetComplianceOnlyCountsItemsWithPrice() {
        Map<Long, Double> prices = Map.of(1L, 100.0, 2L, 600.0);

        assertEquals(0.5,
                RetrievalMetrics.budgetComplianceAtK(List.of(1L, 2L, 3L), prices, 500.0, 10),
                1e-9);
        assertTrue(Double.isNaN(
                RetrievalMetrics.budgetComplianceAtK(List.of(1L), prices, null, 10)));
    }

    @Test
    void percentileInterpolates() {
        List<Long> values = List.of(10L, 20L, 30L, 40L);

        // 线性插值：p50 落在 20 与 30 之间，p95 落在 30 与 40 之间。
        assertEquals(25.0, RetrievalMetrics.percentile(values, 50), 1e-9);
        assertEquals(38.5, RetrievalMetrics.percentile(values, 95), 1e-9);
    }

    @Test
    void labeledFalsePositiveOnlyCountsLabeledItems() {
        Map<Long, Integer> grades = Map.of(1L, 0, 2L, 0, 3L, 3);

        // Top3 中 1、2 是明确 grade=0，3 是相关；4 未标注，不计入分母。
        assertEquals(2.0 / 3.0,
                RetrievalMetrics.labeledFalsePositiveAtK(
                        List.of(1L, 2L, 3L, 4L), grades, 10),
                1e-9);
        assertTrue(Double.isNaN(
                RetrievalMetrics.labeledFalsePositiveAtK(List.of(4L), grades, 10)));
    }

    @Test
    void meanIgnoresNaN() {
        assertEquals(0.5, RetrievalMetrics.mean(List.of(0.0, 1.0, Double.NaN)), 1e-9);
        assertTrue(Double.isNaN(RetrievalMetrics.mean(List.of(Double.NaN))));
    }
}