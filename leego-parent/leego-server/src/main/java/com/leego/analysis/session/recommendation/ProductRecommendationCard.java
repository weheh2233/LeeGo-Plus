package com.leego.analysis.session.recommendation;

import com.leego.records.ProductInfo;

import java.util.List;

/** 推荐消息中可持久化的商品卡片。商品事实由 ProductInfo 重新组装。 */
public record ProductRecommendationCard(
        Long productId,
        String name,
        String img,
        String tag,
        List<String> matchReasons,
        List<ProductInfo.PlatformInfo> platforms,
        String reason,
        List<String> matchedConditions,
        List<String> missingInformation
) {
    public ProductRecommendationCard {
        matchReasons = matchReasons == null ? List.of() : List.copyOf(matchReasons);
        platforms = platforms == null ? List.of() : List.copyOf(platforms);
        matchedConditions = matchedConditions == null ? List.of() : List.copyOf(matchedConditions);
        missingInformation = missingInformation == null ? List.of() : List.copyOf(missingInformation);
    }
}
