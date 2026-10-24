package com.leego.analysis.session.recommendation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecommendationReadinessEvaluatorTest {

    private final RecommendationReadinessEvaluator evaluator =
            new RecommendationReadinessEvaluator(new RecommendationContextMerger());

    @Test
    void budgetIsOptionalWhenExecutableQueryAndSelectionSignalExist() {
        RecommendationReadiness readiness = evaluator.evaluate(context(List.of("宿舍")), 0);

        assertTrue(readiness.ready());
        assertFalse(readiness.forcedByRoundLimit());
        assertEquals(List.of(), readiness.missingFields());
    }

    @Test
    void thirdCompletedRoundAllowsSearchWithExplicitGap() {
        RecommendationReadiness beforeLimit = evaluator.evaluate(context(List.of()), 2);
        RecommendationReadiness atLimit = evaluator.evaluate(context(List.of()), 3);

        assertFalse(beforeLimit.ready());
        assertTrue(atLimit.ready());
        assertTrue(atLimit.forcedByRoundLimit());
        assertEquals(List.of("selectionSignal"), atLimit.missingFields());
    }

    @Test
    void roundLimitStillRejectsAnUnexecutableQuery() {
        RecommendationContext context = RecommendationContext.builder()
                .schemaVersion(1)
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.INHERITED_ANALYSIS)
                        .build())
                .build();

        RecommendationReadiness readiness = evaluator.evaluate(context, 3);

        assertFalse(readiness.ready());
        assertEquals(List.of("queryText", "selectionSignal"), readiness.missingFields());
    }

    @Test
    void rejectsRoundCountsOutsideBusinessBoundary() {
        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(context(List.of("宿舍")), -1));
        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(context(List.of("宿舍")), 4));
    }

    private RecommendationContext context(List<String> useCases) {
        return RecommendationContext.builder()
                .schemaVersion(1)
                .queryText("适合宿舍使用的耳机")
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.INHERITED_ANALYSIS)
                        .build())
                .useCases(useCases)
                .build();
    }
}
