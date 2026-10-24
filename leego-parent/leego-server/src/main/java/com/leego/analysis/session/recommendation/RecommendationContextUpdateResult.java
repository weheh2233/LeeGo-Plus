package com.leego.analysis.session.recommendation;

import com.leego.analysis.session.state.AnalysisSessionDecision;
import com.leego.analysis.session.state.AnalysisSessionState;

/**
 * UpdateRecommendationContext Tool 经后端校验后的结构化结果。
 *
 * @param decision 后端允许的下一步业务决策
 * @param targetState 本轮完成后拟持久化的会话状态
 * @param recommendationContext 合并并净化后的推荐条件
 * @param readiness 推荐条件充分性判定
 * @param questionKey 条件不足时本轮应优先询问的主题
 * @param responseInstruction 对模型最终自然语言回复的约束
 */
public record RecommendationContextUpdateResult(
        /** 后端计算出的业务决策。 */
        AnalysisSessionDecision decision,
        /** 本轮拟切换到的会话状态。 */
        AnalysisSessionState targetState,
        /** 本轮合并后的推荐上下文。 */
        RecommendationContext recommendationContext,
        /** 推荐条件是否已达到可检索要求。 */
        RecommendationReadiness readiness,
        /** 关键补问主题；无需补问时为空。 */
        RecommendationQuestionKey questionKey,
        /** 约束模型生成最终回答的指令。 */
        String responseInstruction
) {
}
