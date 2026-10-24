package com.leego.analysis.session.recommendation;

import java.util.List;

/** 推荐卡片载荷，保存条件快照、假设和经过事实校验的卡片。 */
public record ProductRecommendationPayload(
        String responseKind,
        int contextVersion,
        RecommendationContext recommendationContext,
        List<String> assumptions,
        List<String> missingInformation,
        List<ProductRecommendationCard> recommendations
) {
    public ProductRecommendationPayload {
        assumptions = assumptions == null ? List.of() : List.copyOf(assumptions);
        missingInformation = missingInformation == null ? List.of() : List.copyOf(missingInformation);
        recommendations = recommendations == null ? List.of() : List.copyOf(recommendations);
    }
}
