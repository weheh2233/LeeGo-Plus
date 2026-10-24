package com.leego.analysis.session.state;

import java.util.Locale;

/**
 * VIP 追问会话的持久化状态。
 *
 * <p>状态是后端事实，不由模型直接写入；模型只能通过结构化 Tool 提交意图和
 * 推荐条件，再由状态机根据规则计算目标状态。</p>
 */
public enum AnalysisSessionState {
    /** 解释当前商品或首次分析结果。 */
    ANALYSIS_QA,
    /** 已确认用户想找商品，但推荐条件仍在收集。 */
    RECOMMENDATION_COLLECTING,
    /** 推荐条件已达到可检索状态，等待候选检索或提交。 */
    RECOMMENDATION_READY,
    /** 已经实际展示过至少一个经过校验的商品推荐。 */
    RECOMMENDATION_PRESENTED;

    public static AnalysisSessionState fromDatabaseValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("会话状态不能为空");
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("未知会话状态: " + value, ex);
        }
    }
}
