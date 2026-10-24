package com.leego.analysis.session.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.message.AnalysisSessionResponseKind;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadata;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadataCodec;
import com.leego.analysis.session.recommendation.*;
import com.leego.analysis.session.state.*;
import com.leego.analysis.support.EvidenceItem;
import com.leego.analysis.support.EvidenceSearchService;
import com.leego.entity.AnalysisSession;
import com.leego.records.ProductInfo;
import com.leego.service.ProductCandidateSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnalysisSessionAgentToolsTest {

    private RecommendationContextMerger merger;
    private RecommendationReadinessEvaluator readinessEvaluator;
    private AnalysisSessionStateMachine stateMachine;
    private AnalysisSessionResponseMetadataCodec metadataCodec;
    private AnalysisSessionTurnContextFactory turnContextFactory;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        merger = new RecommendationContextMerger();
        metadataCodec = new AnalysisSessionResponseMetadataCodec(objectMapper);
        readinessEvaluator = new RecommendationReadinessEvaluator(merger);
        stateMachine = new AnalysisSessionStateMachine();
        RecommendationContextCodec contextCodec = new RecommendationContextCodec(objectMapper, merger);
        turnContextFactory = new AnalysisSessionTurnContextFactory(contextCodec, merger);
    }

    @Test
    void explicitStartActionOverridesAnAnalysisQaIntent() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.ANALYSIS_QA, 0, true, 0);

        RecommendationContextUpdateResult result = tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.ANALYSIS_QA)
                        .patch(patch("更适合的耳机", List.of()))
                        .questionKey(RecommendationQuestionKey.USE_CASE)
                        .build());

        assertEquals(AnalysisSessionDecision.ASK_CLARIFICATION, result.decision());
        assertEquals(AnalysisSessionState.RECOMMENDATION_COLLECTING, result.targetState());
        assertEquals(RecommendationQuestionKey.USE_CASE, result.questionKey());
        assertEquals(RecommendationSource.INHERITED_ANALYSIS,
                result.recommendationContext().getCategory().getSource());
        assertEquals(AnalysisSessionResponseKind.RECOMMENDATION_CLARIFICATION,
                metadata(tools).responseKind());
    }

    @Test
    void completesRecommendationConditionsWithoutRequiringBudget() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.RECOMMENDATION_COLLECTING, 1, false, 1);

        RecommendationContextUpdateResult result = tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(RecommendationContextPatch.builder()
                                .queryText("适合宿舍使用的耳机")
                                .addUseCases(List.of("宿舍"))
                                .addMustHave(List.of("降噪"))
                                .build())
                        .build());

        assertEquals(AnalysisSessionDecision.SEARCH_PRODUCTS, result.decision());
        assertEquals(AnalysisSessionState.RECOMMENDATION_READY, result.targetState());
        assertTrue(result.readiness().ready());
        assertFalse(result.readiness().forcedByRoundLimit());
        assertEquals(1, tools.latestResult().readiness().effectiveRoundCount());
    }

    @Test
    void uncertainIntentDoesNotChangeStateOrConsumeRound() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.RECOMMENDATION_COLLECTING, 1, false, 1);

        RecommendationContextUpdateResult result = tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.UNCERTAIN)
                        .build());

        AnalysisSessionTurnSnapshot snapshot = toolsSnapshot(tools);
        assertEquals(AnalysisSessionDecision.CLARIFY_INTENT, result.decision());
        assertEquals(AnalysisSessionState.RECOMMENDATION_COLLECTING, result.targetState());
        assertFalse(snapshot.sessionUpdateRequired());
        assertEquals(1, snapshot.targetRoundCount());
        assertEquals(AnalysisSessionResponseKind.INTENT_CLARIFICATION,
                metadata(tools).responseKind());
    }

    @Test
    void uncertainIntentClearsARecommendationDecisionStagedEarlierInTheSameAttempt() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.ANALYSIS_QA, 0, false, 0);

        tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(patch("适合宿舍使用的耳机", List.of("宿舍")))
                        .build());
        assertTrue(toolsSnapshot(tools).sessionUpdateRequired());

        RecommendationContextUpdateResult result = tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.UNCERTAIN)
                        .build());

        AnalysisSessionTurnSnapshot snapshot = toolsSnapshot(tools);
        assertEquals(AnalysisSessionDecision.CLARIFY_INTENT, result.decision());
        assertEquals(AnalysisSessionState.ANALYSIS_QA, snapshot.targetState());
        assertEquals(RecommendationContext.empty(), snapshot.targetRecommendationContext());
        assertEquals(0, snapshot.targetRoundCount());
        assertFalse(snapshot.sessionUpdateRequired());
    }

    @Test
    void aNewRetryToolInstanceCannotReuseThePreviousAttemptDecision() {
        AnalysisSessionTurnContext sharedTurnContext = turnContext(
                AnalysisSessionState.ANALYSIS_QA, 0, 0);
        AnalysisSessionAgentTools firstAttempt = tools(sharedTurnContext, false);

        firstAttempt.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(patch("适合宿舍使用的耳机", List.of("宿舍")))
                        .build());
        firstAttempt.requireDecisionSubmitted();

        AnalysisSessionAgentTools retryAttempt = tools(sharedTurnContext, false);

        assertThrows(IllegalStateException.class, retryAttempt::requireDecisionSubmitted);
    }

    @Test
    void ordinaryAnalysisChatCanCompleteWithoutStructuredRecommendationTool() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.ANALYSIS_QA, 0, false, 0);

        // 模型只输出普通解释文本、没有调用 UpdateRecommendationContext 时也应允许完成。
        tools.requireRecommendationCompleted();
    }

    @Test
    void explicitRecommendationStillRequiresStructuredRecommendationTool() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.ANALYSIS_QA, 0, true, 0);

        assertThrows(IllegalStateException.class, tools::requireRecommendationCompleted);
    }

    @Test
    void thirdRoundForcesReadyEvenWithoutASelectionSignal() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.RECOMMENDATION_COLLECTING, 2, false, 3);

        RecommendationContextUpdateResult result = tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(patch("适合通勤的耳机", List.of()))
                        .build());

        assertEquals(AnalysisSessionDecision.SEARCH_PRODUCTS, result.decision());
        assertTrue(result.readiness().forcedByRoundLimit());
        assertEquals(3, toolsSnapshot(tools).targetRoundCount());
    }

    @Test
    void rejectsThirdRoundWithoutExecutableQuery() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.RECOMMENDATION_COLLECTING, 2, false, 3);

        assertThrows(IllegalStateException.class, () -> tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(RecommendationContextPatch.builder().build())
                        .build()));
    }

    @Test
    void rejectsAQuestionThatDoesNotAddressMissingInformation() {
        AnalysisSessionAgentTools tools = tools(
                AnalysisSessionState.ANALYSIS_QA, 0, false, 0);

        assertThrows(IllegalArgumentException.class, () -> tools.updateRecommendationContext(
                RecommendationContextUpdateCommand.builder()
                        .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                        .patch(patch("更适合的耳机", List.of()))
                        .questionKey(RecommendationQuestionKey.CATEGORY)
                .build()));
    }

    @Test
    void updatingConditionsInvalidatesPreviousCandidateSubmission() {
        ProductCandidateSearchService candidateSearchService = mock(ProductCandidateSearchService.class);
        ProductInfo candidate = new ProductInfo(
                7L, "测试耳机", "image", "预算内选择", List.of(), List.of());
        when(candidateSearchService.normalizeQuery(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(candidateSearchService.findCandidates(anyString(), isNull(), anyInt(), anyString()))
                .thenReturn(List.of(candidate));

        AnalysisSessionAgentTools tools = tools(
                turnContext(AnalysisSessionState.RECOMMENDATION_COLLECTING, 1, 1),
                false, candidateSearchService);
        RecommendationContextUpdateCommand readyCommand = RecommendationContextUpdateCommand.builder()
                .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                .patch(RecommendationContextPatch.builder()
                        .queryText("适合宿舍使用的耳机")
                        .addUseCases(List.of("宿舍"))
                        .addMustHave(List.of("降噪"))
                        .build())
                .build();

        tools.updateRecommendationContext(readyCommand);
        tools.ragSearchProduct(3);
        tools.submitProductRecommendation(List.of(
                new ProductRecommendationSubmission(7L, "满足宿舍使用", List.of("宿舍"), List.of())));
        assertEquals(AnalysisSessionState.RECOMMENDATION_PRESENTED, tools.snapshot().targetState());
        assertEquals(3, tools.snapshot().toolSummaryEvents().size());

        tools.updateRecommendationContext(readyCommand);
        assertThrows(IllegalStateException.class, () -> tools.submitProductRecommendation(List.of(
                new ProductRecommendationSubmission(7L, "重复提交", List.of(), List.of()))));
    }

    @Test
    void evidenceSearchMustBeRecordedBeforeCompletion() {
        EvidenceSearchService evidenceSearchService = mock(EvidenceSearchService.class);
        EvidenceItem evidence = new EvidenceItem("ev_1", "PRODUCT", "续航实测", "续航 5 小时", 0.9);
        when(evidenceSearchService.search(anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of(evidence));

        AnalysisSessionAgentTools tools = evidenceTools(evidenceSearchService);
        tools.updateRecommendationContext(RecommendationContextUpdateCommand.builder()
                .intent(AnalysisSessionIntent.ANALYSIS_QA)
                .build());

        List<EvidenceItem> results = tools.searchEvidence("续航", "PRODUCT", 3);
        assertEquals(List.of(evidence), results);
        assertThrows(IllegalStateException.class, tools::requireEvidenceRecorded);

        tools.recordUsedEvidence(List.of("ev_1"));
        tools.requireEvidenceRecorded();
        assertEquals(List.of("ev_1"), tools.snapshot().usedEvidenceIds());
    }

    @Test
    void rejectsEvidenceIdsThatWereNotReturnedBySearch() {
        EvidenceSearchService evidenceSearchService = mock(EvidenceSearchService.class);
        when(evidenceSearchService.search(anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of(new EvidenceItem("ev_1", "PRODUCT", "续航实测", "续航 5 小时", 0.9)));

        AnalysisSessionAgentTools tools = evidenceTools(evidenceSearchService);
        tools.updateRecommendationContext(RecommendationContextUpdateCommand.builder()
                .intent(AnalysisSessionIntent.ANALYSIS_QA)
                .build());
        tools.searchEvidence("续航", "PRODUCT", 3);

        assertThrows(IllegalArgumentException.class,
                () -> tools.recordUsedEvidence(List.of("ev_999")));
        assertEquals(List.of(), tools.snapshot().usedEvidenceIds());
    }

    @Test
    void evidenceSearchIsOnlyAvailableForAnalysisAnswers() {
        EvidenceSearchService evidenceSearchService = mock(EvidenceSearchService.class);
        AnalysisSessionAgentTools tools = evidenceTools(evidenceSearchService);
        tools.updateRecommendationContext(RecommendationContextUpdateCommand.builder()
                .intent(AnalysisSessionIntent.RECOMMEND_PRODUCTS)
                .patch(patch("适合宿舍使用的耳机", List.of("宿舍")))
                .build());

        assertThrows(IllegalStateException.class,
                () -> tools.searchEvidence("续航", "PRODUCT", 3));
    }

    private AnalysisSessionAgentTools evidenceTools(EvidenceSearchService evidenceSearchService) {
        return new AnalysisSessionAgentTools(
                turnContext(AnalysisSessionState.ANALYSIS_QA, 0, 0),
                false,
                "耳机",
                99L,
                merger,
                readinessEvaluator,
                stateMachine,
                metadataCodec,
                new ObjectMapper(),
                null,
                evidenceSearchService
        );
    }

    private AnalysisSessionAgentTools tools(
            AnalysisSessionState state,
            int persistedRound,
            boolean explicitAction,
            int effectiveRound
    ) {
        return tools(turnContext(state, persistedRound, effectiveRound), explicitAction);
    }

    private AnalysisSessionTurnContext turnContext(
            AnalysisSessionState state,
            int persistedRound,
            int effectiveRound
    ) {
        AnalysisSession session = new AnalysisSession();
        session.setState(state.name());
        session.setRoundCount(persistedRound);
        session.setRecommendationContext("{}");
        return turnContextFactory.create(session, effectiveRound);
    }

    private AnalysisSessionAgentTools tools(
            AnalysisSessionTurnContext turnContext,
            boolean explicitAction
    ) {
        return tools(turnContext, explicitAction, null);
    }

    private AnalysisSessionAgentTools tools(
            AnalysisSessionTurnContext turnContext,
            boolean explicitAction,
            ProductCandidateSearchService candidateSearchService
    ) {
        return new AnalysisSessionAgentTools(
                turnContext,
                explicitAction,
                "耳机",
                merger,
                readinessEvaluator,
                stateMachine,
                metadataCodec,
                new ObjectMapper(),
                candidateSearchService
        );
    }

    private RecommendationContextPatch patch(String queryText, List<String> useCases) {
        return RecommendationContextPatch.builder()
                .queryText(queryText)
                .addUseCases(useCases)
                .build();
    }

    private AnalysisSessionTurnSnapshot toolsSnapshot(AnalysisSessionAgentTools tools) {
        return tools.snapshot();
    }

    private AnalysisSessionResponseMetadata metadata(AnalysisSessionAgentTools tools) {
        return metadataCodec.read(toolsSnapshot(tools).payloadJson()).orElseThrow();
    }
}
