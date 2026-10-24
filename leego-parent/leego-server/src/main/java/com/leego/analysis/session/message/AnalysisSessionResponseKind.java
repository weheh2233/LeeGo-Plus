package com.leego.analysis.session.message;

/**
 * 助手最终消息的业务类型，写入消息扩展元数据供历史恢复和轮次计算使用。
 */
public enum AnalysisSessionResponseKind {
    /** 当前商品或首次分析问题的普通解释。 */
    ANALYSIS_ANSWER,
    /** 请求用户澄清是继续解释还是开始推荐。 */
    INTENT_CLARIFICATION,
    /** 请求用户补充推荐条件。 */
    RECOMMENDATION_CLARIFICATION,
    /** 条件已达到可检索状态，但候选商品工具尚未执行或尚未展示结果。 */
    RECOMMENDATION_READY,
    /** 已提交至少一个经过事实校验的推荐卡片。 */
    RECOMMENDATION_PRESENTED
}
