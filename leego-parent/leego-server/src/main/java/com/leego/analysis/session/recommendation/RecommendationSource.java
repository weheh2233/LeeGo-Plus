package com.leego.analysis.session.recommendation;

/**
 * 推荐条件的来源，用于区分用户明确表达和首次分析继承值。
 */
public enum RecommendationSource {
    /** 用户在当前追问会话中明确提供。 */
    USER,
    /** 从首次分析关联商品或分析结果中继承。 */
    INHERITED_ANALYSIS
}
