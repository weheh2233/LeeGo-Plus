package com.leego.analysis.session.state;

import com.leego.analysis.session.recommendation.RecommendationContext;

import java.util.List;

/**
 * 单轮模型调用结束时的待提交快照。
 *
 * <p>快照同时保存数据库基线和本轮目标值，独立事务提交服务会据此检查会话是否
 * 被其他请求修改，并原子写入消息、上下文、状态和轮次。</p>
 */
public record AnalysisSessionTurnSnapshot(
        /** 本轮开始时数据库中的会话状态。 */
        AnalysisSessionState expectedState,
        /** 本轮开始时数据库中的推荐条件。 */
        RecommendationContext expectedRecommendationContext,
        /** 本轮开始时已持久化的补问轮次。 */
        int expectedRoundCount,
        /** 结合上一条关键补问计算出的本次有效轮次。 */
        int effectiveRoundCount,
        /** 本轮是否产生需要提交的会话变化。 */
        boolean sessionUpdateRequired,
        /** 本轮计算出的目标状态。 */
        AnalysisSessionState targetState,
        /** 本轮合并后的目标推荐条件。 */
        RecommendationContext targetRecommendationContext,
        /** 本轮要持久化的补问轮次。 */
        int targetRoundCount,
        /** 助手消息类型，例如 TEXT 或 PRODUCT_RECOMMENDATION。 */
        String messageType,
        /** 助手消息扩展载荷 JSON。 */
        String payloadJson,
        /** 本轮最终采用的证据 ID 列表。 */
        List<String> usedEvidenceIds,
        /** 本轮工具调用摘要事件，按调用顺序排列。 */
        List<String> toolSummaryEvents
) {
    public AnalysisSessionTurnSnapshot {
        usedEvidenceIds = usedEvidenceIds == null ? List.of() : List.copyOf(usedEvidenceIds);
        toolSummaryEvents = toolSummaryEvents == null ? List.of() : List.copyOf(toolSummaryEvents);
    }
}
