package com.leego.analysis.session.recommendation;

/**
 * 可被推荐条件补丁清空或更新的上下文字段。
 */
public enum RecommendationContextField {
    /** 可执行的商品检索文本。 */
    QUERY_TEXT,
    /** 目标商品类别。 */
    CATEGORY,
    /** 预算区间。 */
    BUDGET,
    /** 主要使用场景。 */
    USE_CASES,
    /** 必须具备的功能或硬性条件。 */
    MUST_HAVE,
    /** 用户优先考虑的偏好。 */
    PREFERENCES,
    /** 用户明确排除的条件。 */
    EXCLUDE,
    /** 用户明确排除的商品 ID。 */
    EXCLUDE_PRODUCT_IDS,
    /** 用户提供但尚未由商品库验证的事实。 */
    USER_PROVIDED_FACTS,
    /** 为完成检索而采用的显式假设。 */
    ASSUMPTIONS,
    /** 当前仍缺失的条件名称。 */
    MISSING_FIELDS
}
