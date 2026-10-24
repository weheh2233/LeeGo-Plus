package com.leego.analysis.session.state;

/**
 * 模型对用户本轮消息识别出的高层意图。
 */
public enum AnalysisSessionIntent {
    /** 用户想继续了解当前商品或首次分析结果。 */
    ANALYSIS_QA,
    /** 用户想寻找其他商品或获得商品推荐。 */
    RECOMMEND_PRODUCTS,
    /** 当前消息不足以可靠判断用户想解释还是想推荐。 */
    UNCERTAIN
}
