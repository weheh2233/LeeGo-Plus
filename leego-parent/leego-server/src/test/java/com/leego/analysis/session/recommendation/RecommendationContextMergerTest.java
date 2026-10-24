package com.leego.analysis.session.recommendation;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RecommendationContextMergerTest {

    private final RecommendationContextMerger merger = new RecommendationContextMerger();

    @Test
    void mergesLatestValuesRemovalsAndUserFactUpdates() {
        RecommendationContext current = RecommendationContext.builder()
                .schemaVersion(1)
                .queryText("宿舍耳机")
                .category(sourced("耳机", RecommendationSource.INHERITED_ANALYSIS))
                .budget(budget(null, "500"))
                .useCases(List.of("宿舍", "学习"))
                .mustHave(List.of("主动降噪"))
                .preferences(List.of("价格"))
                .exclude(List.of("入耳式"))
                .excludeProductIds(List.of(1001L))
                .userProvidedFacts(List.of(fact("当前商品", "salesVolume", "月销1万")))
                .assumptions(List.of())
                .missingFields(List.of("budget"))
                .build();

        RecommendationContextPatch patch = RecommendationContextPatch.builder()
                .queryText("适合通勤和宿舍的降噪耳机")
                .category(sourced("头戴式耳机", RecommendationSource.USER))
                .addUseCases(List.of("通勤", "宿舍"))
                .removeUseCases(List.of("学习"))
                .addPreferences(List.of("售后"))
                .removePreferences(List.of("价格"))
                .addExcludeProductIds(List.of(1002L))
                .removeExcludeProductIds(List.of(1001L))
                .userProvidedFacts(List.of(fact("当前商品", "salesVolume", "月销10万")))
                .assumptions(List.of("预算未提供"))
                .missingFields(List.of())
                .clearFields(Set.of(RecommendationContextField.BUDGET))
                .build();

        RecommendationContext merged = merger.merge(current, patch);

        assertEquals("适合通勤和宿舍的降噪耳机", merged.getQueryText());
        assertEquals("头戴式耳机", merged.getCategory().getValue());
        assertEquals(RecommendationSource.USER, merged.getCategory().getSource());
        assertNull(merged.getBudget());
        assertEquals(List.of("宿舍", "通勤"), merged.getUseCases());
        assertEquals(List.of("售后"), merged.getPreferences());
        assertEquals(List.of(1002L), merged.getExcludeProductIds());
        assertEquals("月销10万", merged.getUserProvidedFacts().getFirst().getValue());
        assertEquals(List.of("预算未提供"), merged.getAssumptions());
        assertEquals(List.of(), merged.getMissingFields());

        assertEquals(List.of("宿舍", "学习"), current.getUseCases());
        assertEquals("月销1万", current.getUserProvidedFacts().getFirst().getValue());
    }

    @Test
    void clearThenSetUsesTheNewExplicitValue() {
        RecommendationContext merged = merger.merge(
                RecommendationContext.builder()
                        .schemaVersion(1)
                        .category(sourced("耳机", RecommendationSource.INHERITED_ANALYSIS))
                        .build(),
                RecommendationContextPatch.builder()
                        .category(sourced("音箱", RecommendationSource.USER))
                        .clearFields(Set.of(RecommendationContextField.CATEGORY))
                        .build()
        );

        assertEquals("音箱", merged.getCategory().getValue());
        assertEquals(RecommendationSource.USER, merged.getCategory().getSource());
    }

    @Test
    void rejectsInvalidBudgetAndUntrustedUserFactSource() {
        RecommendationContextPatch invalidBudget = RecommendationContextPatch.builder()
                .budget(RecommendationContext.BudgetRange.builder()
                        .min(new BigDecimal("500"))
                        .max(new BigDecimal("300"))
                        .source(RecommendationSource.USER)
                        .build())
                .build();
        assertThrows(IllegalArgumentException.class,
                () -> merger.merge(RecommendationContext.empty(), invalidBudget));

        RecommendationContextPatch invalidFact = RecommendationContextPatch.builder()
                .userProvidedFacts(List.of(RecommendationContext.UserProvidedFact.builder()
                        .subject("当前商品")
                        .field("salesVolume")
                        .value("月销10万")
                        .source(RecommendationSource.INHERITED_ANALYSIS)
                        .build()))
                .build();
        assertThrows(IllegalArgumentException.class,
                () -> merger.merge(RecommendationContext.empty(), invalidFact));
    }

    private RecommendationContext.SourcedText sourced(String value, RecommendationSource source) {
        return RecommendationContext.SourcedText.builder().value(value).source(source).build();
    }

    private RecommendationContext.BudgetRange budget(String min, String max) {
        return RecommendationContext.BudgetRange.builder()
                .min(min == null ? null : new BigDecimal(min))
                .max(max == null ? null : new BigDecimal(max))
                .source(RecommendationSource.USER)
                .build();
    }

    private RecommendationContext.UserProvidedFact fact(String subject, String field, String value) {
        return RecommendationContext.UserProvidedFact.builder()
                .subject(subject)
                .field(field)
                .value(value)
                .source(RecommendationSource.USER)
                .build();
    }
}
