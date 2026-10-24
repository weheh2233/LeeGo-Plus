package com.leego.analysis.session.state;

import com.leego.analysis.session.recommendation.RecommendationContextCodec;
import com.leego.analysis.session.recommendation.RecommendationContextMerger;
import com.leego.entity.AnalysisSession;
import org.springframework.stereotype.Component;

/**
 * 根据数据库会话和历史轮次创建单轮待提交上下文。
 */
@Component
public class AnalysisSessionTurnContextFactory {

    /** 推荐上下文 JSON 编解码器。 */
    private final RecommendationContextCodec contextCodec;
    /** 用于规范化初始上下文的合并器。 */
    private final RecommendationContextMerger contextMerger;

    public AnalysisSessionTurnContextFactory(
            RecommendationContextCodec contextCodec,
            RecommendationContextMerger contextMerger
    ) {
        this.contextCodec = contextCodec;
        this.contextMerger = contextMerger;
    }

    public AnalysisSessionTurnContext create(AnalysisSession session) {
        int persistedRoundCount = persistedRoundCount(session);
        return create(session, persistedRoundCount);
    }
//create重载  实际 VIP 追问流程常用的带有目前第几条追问的
    public AnalysisSessionTurnContext create(AnalysisSession session, int effectiveRoundCount) {
        if (session == null) {
            throw new IllegalArgumentException("追问会话不能为空");
        }
        int persistedRoundCount = persistedRoundCount(session);
        //factory的重点，new来组装一个本体
        return new AnalysisSessionTurnContext(
                contextMerger,
                AnalysisSessionState.fromDatabaseValue(session.getState()),
                contextCodec.read(session.getRecommendationContext()),
                persistedRoundCount,
                effectiveRoundCount
        );
    }

    private int persistedRoundCount(AnalysisSession session) {
        return session.getRoundCount() == null ? 0 : session.getRoundCount();
    }
}
