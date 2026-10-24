package com.leego.analysis.session.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadataCodec;
import com.leego.analysis.session.recommendation.RecommendationContextMerger;
import com.leego.analysis.session.recommendation.RecommendationReadinessEvaluator;
import com.leego.analysis.session.state.AnalysisSessionAction;
import com.leego.analysis.session.state.AnalysisSessionStateMachine;
import com.leego.analysis.session.state.AnalysisSessionTurnContext;
import com.leego.analysis.support.EvidenceSearchService;
import com.leego.service.ProductCandidateSearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 创建请求级 Agent Tool 的工厂。
 *
 * <p>每次模型尝试都创建新的实例，避免 Reactor 重试时把上一次订阅的决策状态
 * 带入下一次模型调用。</p>
 */
@Component
public class AnalysisSessionAgentToolsFactory {

    /** 推荐上下文补丁合并器。 */
    private final RecommendationContextMerger contextMerger;
    /** 推荐条件充分性判定器。 */
    private final RecommendationReadinessEvaluator readinessEvaluator;
    /** 会话状态转换器。 */
    private final AnalysisSessionStateMachine stateMachine;
    /** 助手响应元数据编解码器。 */
    private final AnalysisSessionResponseMetadataCodec metadataCodec;
    /** Tool 摘要 JSON 序列化器。 */
    private final ObjectMapper objectMapper;
    /** 候选商品检索服务。 */
    private final ProductCandidateSearchService candidateSearchService;
    /** 只读证据检索服务。 */
    private final EvidenceSearchService evidenceSearchService;

    @Autowired
    public AnalysisSessionAgentToolsFactory(
            RecommendationContextMerger contextMerger,
            RecommendationReadinessEvaluator readinessEvaluator,
            AnalysisSessionStateMachine stateMachine,
            AnalysisSessionResponseMetadataCodec metadataCodec,
            ObjectMapper objectMapper,
            ProductCandidateSearchService candidateSearchService,
            EvidenceSearchService evidenceSearchService
    ) {
        this.contextMerger = contextMerger;
        this.readinessEvaluator = readinessEvaluator;
        this.stateMachine = stateMachine;
        this.metadataCodec = metadataCodec;
        this.objectMapper = objectMapper;
        this.candidateSearchService = candidateSearchService;
        this.evidenceSearchService = evidenceSearchService;
    }

    public AnalysisSessionAgentToolsFactory(
            RecommendationContextMerger contextMerger,
            RecommendationReadinessEvaluator readinessEvaluator,
            AnalysisSessionStateMachine stateMachine,
            AnalysisSessionResponseMetadataCodec metadataCodec,
            ObjectMapper objectMapper
    ) {
        this(contextMerger, readinessEvaluator, stateMachine, metadataCodec, objectMapper, null, null);
    }

    public AnalysisSessionAgentTools create(
            AnalysisSessionTurnContext turnContext,
            AnalysisSessionAction action,
            String inheritedCategory,
            Long productId
    ) {
        return new AnalysisSessionAgentTools(
                turnContext,
                action == AnalysisSessionAction.START_RECOMMENDATION,
                inheritedCategory,
                productId,
                contextMerger,
                readinessEvaluator,
                stateMachine,
                metadataCodec,
                objectMapper,
                candidateSearchService,
                evidenceSearchService
        );
    }
}
