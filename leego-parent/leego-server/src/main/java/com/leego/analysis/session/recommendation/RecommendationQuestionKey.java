package com.leego.analysis.session.recommendation;

/**
 * 助手本轮关键补问的优先主题。
 */
public enum RecommendationQuestionKey {
    /** 用户想找什么商品或解决什么问题。 */
    QUERY_GOAL,
    /** 用户希望推荐的商品类别。 */
    CATEGORY,
    /** 最主要的使用场景。 */
    USE_CASE,
    /** 绝对不能缺少的功能或硬条件。 */
    MUST_HAVE,
    /** 用户最优先考虑的选择偏好。 */
    PREFERENCE
}
