package com.leego.analysis.session.state;

import com.leego.analysis.session.message.AnalysisSessionResponseMetadataCodec;
import com.leego.analysis.session.recommendation.RecommendationReadinessEvaluator;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 解析当前请求应使用的有效推荐补问轮次。
 *
 * <p>当上一条已完成助手消息是关键补问，而数据库尚未在用户回答成功前增加轮次时，
 * 本组件会为当前模型调用临时加一轮；最终是否持久化仍由完成事务决定。</p>
 */
@Component
public class AnalysisSessionRoundResolver {

    /** 用于识别上一条助手消息是否为推荐关键补问。 */
    private final AnalysisSessionResponseMetadataCodec metadataCodec;

    public AnalysisSessionRoundResolver(AnalysisSessionResponseMetadataCodec metadataCodec) {
        this.metadataCodec = metadataCodec;
    }

    public int effectiveRoundCount(
            AnalysisSession session,
            List<AnalysisSessionMessage> completedHistory
    ) {
        if (session == null) {
            throw new IllegalArgumentException("追问会话不能为空");
        }
        int persistedRoundCount = session.getRoundCount() == null ? 0 : session.getRoundCount();
        if (persistedRoundCount < 0
                || persistedRoundCount > RecommendationReadinessEvaluator.MAX_CLARIFICATION_ROUNDS) {
            throw new IllegalStateException("数据库中的推荐补问轮次不合法");
        }
        if (persistedRoundCount == RecommendationReadinessEvaluator.MAX_CLARIFICATION_ROUNDS
                || AnalysisSessionState.fromDatabaseValue(session.getState())
                != AnalysisSessionState.RECOMMENDATION_COLLECTING) {
            return persistedRoundCount;
        }

        AnalysisSessionMessage previousAssistant = lastAssistant(completedHistory);
        return previousAssistant != null
                && metadataCodec.isRecommendationClarification(previousAssistant.getPayloadJson())
                ? persistedRoundCount + 1
                : persistedRoundCount;
    }

    private AnalysisSessionMessage lastAssistant(List<AnalysisSessionMessage> history) {
        if (history == null) {
            return null;
        }
        for (int index = history.size() - 1; index >= 0; index--) {
            AnalysisSessionMessage message = history.get(index);
            if (message != null && "ASSISTANT".equals(message.getRole())) {
                return message;
            }
        }
        return null;
    }
}
