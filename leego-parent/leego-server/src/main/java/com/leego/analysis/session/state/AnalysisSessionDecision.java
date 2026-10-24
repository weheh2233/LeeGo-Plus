package com.leego.analysis.session.state;

/**
 * 一轮模型交互经过后端校验后得到的业务决策。
 *
 * <p>它描述系统下一步要做什么，不等同于模型的内部推理过程；最终是否允许
 * 切换状态、检索商品或提交推荐，仍由后端规则决定。</p>
 */
public enum AnalysisSessionDecision {
    /** 继续回答当前商品或首次分析结果。 */
    ANSWER_ANALYSIS,
    /** 用户意图不明确，先让用户在解释和推荐之间做选择。 */
    CLARIFY_INTENT,
    /** 已确认进入推荐流程，开始收集条件。 */
    START_RECOMMENDATION,
    /** 推荐条件不足，向用户提出关键补问。 */
    ASK_CLARIFICATION,
    /** 推荐条件已满足，允许进入候选商品检索。 */
    SEARCH_PRODUCTS,
    /** 候选校验通过，允许提交并展示推荐结果。 */
    PRESENT_RECOMMENDATIONS,
    /** 用户明确要求重新开始推荐，清空旧推荐条件。 */
    RESET_RECOMMENDATION
}
