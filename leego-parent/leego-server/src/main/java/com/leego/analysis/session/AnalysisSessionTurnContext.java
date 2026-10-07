package com.leego.analysis.session;



import java.util.Objects;

/**
 * 单次模型调用的待提交业务结果。模型流结束前只修改内存，不写数据库。
 */

public final class AnalysisSessionTurnContext {

    private static final String TEXT_MESSAGE_TYPE = "TEXT";
    private static final String RECOMMENDATION_MESSAGE_TYPE = "PRODUCT_RECOMMENDATION";

    /** 负责规范化和比较推荐上下文的合并器。 */
    private final RecommendationContextMerger contextMerger;
    /** 本轮开始时数据库中的状态基线。 */
    private final AnalysisSessionState expectedState;
    /** 本轮开始时数据库中的推荐条件基线。 */
    private final RecommendationContext expectedRecommendationContext;
    /** 已持久化的补问轮次。 */
    private final int expectedRoundCount;
    /** 根据历史关键补问计算出的本次有效轮次。 */
    private final int effectiveRoundCount;

    /** 本轮拟提交的目标状态。 */
    private AnalysisSessionState targetState;
    /** 本轮拟提交的推荐条件。 */
    private RecommendationContext targetRecommendationContext;
    /** 本轮拟提交的补问轮次。 */
    private int targetRoundCount;
    /** 助手最终消息类型。 */
    private String messageType = TEXT_MESSAGE_TYPE;
    /** 助手最终消息的扩展载荷 JSON。 */
    private String payloadJson;
    /** 本轮采用的证据 ID 列表。 */
    private String usedEvidenceIds;
    /** 本轮工具调用摘要。 */
    private String toolSummary;

    AnalysisSessionTurnContext(
            RecommendationContextMerger contextMerger,
            AnalysisSessionState expectedState,
            RecommendationContext expectedRecommendationContext,
            int expectedRoundCount,
            int effectiveRoundCount
    ) {
        this.contextMerger = Objects.requireNonNull(contextMerger, "contextMerger");
        this.expectedState = Objects.requireNonNull(expectedState, "expectedState");
        this.expectedRecommendationContext = contextMerger.normalize(expectedRecommendationContext);
        this.expectedRoundCount = requireRoundCount(expectedRoundCount, "expectedRoundCount");
        this.effectiveRoundCount = requireRoundCount(effectiveRoundCount, "effectiveRoundCount");
        if (effectiveRoundCount < expectedRoundCount || effectiveRoundCount > expectedRoundCount + 1) {
            throw new IllegalArgumentException("有效补问轮次只能等于持久化轮次或增加一轮");
        }
        this.targetState = expectedState;
        this.targetRecommendationContext = this.expectedRecommendationContext;
        this.targetRoundCount = expectedRoundCount;
    }

    public synchronized void stageSessionUpdate(
            AnalysisSessionState state,
            RecommendationContext recommendationContext,
            int roundCount
    ) {
        this.targetState = Objects.requireNonNull(state, "state");
        this.targetRecommendationContext = contextMerger.normalize(recommendationContext);
        this.targetRoundCount = requireRoundCount(roundCount, "roundCount");
    }

    public synchronized void stageAssistantMetadata(
            String messageType,
            String payloadJson,
            String usedEvidenceIds,
            String toolSummary
    ) {
        if (!TEXT_MESSAGE_TYPE.equals(messageType) && !RECOMMENDATION_MESSAGE_TYPE.equals(messageType)) {
            throw new IllegalArgumentException("不支持的助手消息类型: " + messageType);
        }
        this.messageType = messageType;
        this.payloadJson = payloadJson;
        this.usedEvidenceIds = usedEvidenceIds;
        this.toolSummary = toolSummary;
    }

    public int effectiveRoundCount() {
        return effectiveRoundCount;
    }

    public synchronized AnalysisSessionTurnSnapshot snapshot() {
        RecommendationContext expected = contextMerger.normalize(expectedRecommendationContext);
        RecommendationContext target = contextMerger.normalize(targetRecommendationContext);
        //判断本轮是否需要更新会话表
        boolean sessionUpdateRequired = expectedState != targetState
                || expectedRoundCount != targetRoundCount
                || !expected.equals(target);

        return new AnalysisSessionTurnSnapshot(
                expectedState,
                expected,
                expectedRoundCount,
                effectiveRoundCount,
                sessionUpdateRequired,
                targetState,
                target,
                targetRoundCount,
                messageType,
                payloadJson,
                usedEvidenceIds,
                toolSummary
        );
    }

    private int requireRoundCount(int value, String field) {
        if (value < 0 || value > RecommendationReadinessEvaluator.MAX_CLARIFICATION_ROUNDS) {
            throw new IllegalArgumentException(field + " 必须在 0 到 3 之间");
        }
        return value;
    }
}
