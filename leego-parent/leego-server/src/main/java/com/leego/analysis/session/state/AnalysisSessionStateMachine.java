package com.leego.analysis.session.state;

import com.leego.analysis.session.recommendation.RecommendationReadiness;
import com.leego.analysis.session.recommendation.RecommendationReadinessEvaluator;
import org.springframework.stereotype.Component;

/**
 * VIP 追问会话状态转换器。
 *
 * <p>只根据后端认可的决策、条件充分性和推荐数量计算状态，不接受模型直接传入的
 * 任意状态字符串。</p>
 */
@Component
public class AnalysisSessionStateMachine {

    public AnalysisSessionState transition(
            AnalysisSessionState current,
            AnalysisSessionDecision decision,
            RecommendationReadiness readiness,
            int recommendationCount
    ) {
        if (current == null || decision == null) {
            throw new IllegalArgumentException("当前状态和会话决策不能为空");
        }

        return switch (decision) {
            case ANSWER_ANALYSIS -> AnalysisSessionState.ANALYSIS_QA;
            case CLARIFY_INTENT -> current;
            case START_RECOMMENDATION, RESET_RECOMMENDATION ->
                    AnalysisSessionState.RECOMMENDATION_COLLECTING;
            case ASK_CLARIFICATION -> clarificationState(readiness);//仍是进入追问（先验证追问次数）
            case SEARCH_PRODUCTS -> readyState(readiness);
            case PRESENT_RECOMMENDATIONS -> presentedState(current, recommendationCount);
        };
    }

    private AnalysisSessionState clarificationState(RecommendationReadiness readiness) {
        requireReadiness(readiness);
        if (readiness.effectiveRoundCount() >= RecommendationReadinessEvaluator.MAX_CLARIFICATION_ROUNDS) {
            throw new IllegalStateException("完成第三轮补问后不能继续追问");
        }
        return AnalysisSessionState.RECOMMENDATION_COLLECTING;
    }

    private AnalysisSessionState readyState(RecommendationReadiness readiness) {
        requireReadiness(readiness);
        if (!readiness.ready()) {
            throw new IllegalStateException("推荐条件尚未达到可检索状态");
        }
        return AnalysisSessionState.RECOMMENDATION_READY;
    }

    private AnalysisSessionState presentedState(AnalysisSessionState current, int recommendationCount) {
        if (current != AnalysisSessionState.RECOMMENDATION_READY) {
            throw new IllegalStateException("只有待检索状态可以提交推荐结果");
        }
        if (recommendationCount < 1 || recommendationCount > 3) {
            throw new IllegalArgumentException("可信推荐商品数量必须在 1 到 3 之间");
        }
        return AnalysisSessionState.RECOMMENDATION_PRESENTED;
    }

    private void requireReadiness(RecommendationReadiness readiness) {
        if (readiness == null) {
            throw new IllegalArgumentException("推荐条件判定结果不能为空");
        }
    }
}
