package com.leego.analysis.session.state;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.analysis.session.recommendation.RecommendationContextCodec;
import com.leego.analysis.session.recommendation.RecommendationContextMerger;
import com.leego.analysis.session.recommendation.RecommendationSource;
import com.leego.entity.AnalysisSession;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisSessionTurnContextTest {

    private final RecommendationContextMerger merger = new RecommendationContextMerger();
    private final RecommendationContextCodec codec = new RecommendationContextCodec(new ObjectMapper(), merger);
    private final AnalysisSessionTurnContextFactory factory =
            new AnalysisSessionTurnContextFactory(codec, merger);

    @Test
    void startsAsANoOpSnapshotForExistingTextReplies() {
        AnalysisSessionTurnSnapshot snapshot = factory.create(session(0)).snapshot();

        assertFalse(snapshot.sessionUpdateRequired());
        assertEquals(AnalysisSessionState.ANALYSIS_QA, snapshot.targetState());
        assertEquals(0, snapshot.targetRoundCount());
        assertEquals("TEXT", snapshot.messageType());
    }

    @Test
    void stagesSessionAndAssistantMetadataWithoutWritingDatabase() {
        AnalysisSessionTurnContext turnContext = factory.create(session(0), 1);
        RecommendationContext recommendationContext = RecommendationContext.builder()
                .queryText("适合宿舍的耳机")
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.INHERITED_ANALYSIS)
                        .build())
                .useCases(List.of("宿舍"))
                .build();

        turnContext.stageSessionUpdate(
                AnalysisSessionState.RECOMMENDATION_READY,
                recommendationContext,
                turnContext.effectiveRoundCount());
        turnContext.stageAssistantMetadata("PRODUCT_RECOMMENDATION", "{\"items\":[]}");
        turnContext.appendToolSummary("{\"tool\":\"RagSearchProduct\"}");
        turnContext.appendToolSummary("{\"tool\":\"SubmitProductRecommendation\"}");
        turnContext.stageUsedEvidenceIds(List.of("ev_1"));
        AnalysisSessionTurnSnapshot snapshot = turnContext.snapshot();

        assertTrue(snapshot.sessionUpdateRequired());
        assertEquals(1, snapshot.effectiveRoundCount());
        assertEquals(1, snapshot.targetRoundCount());
        assertEquals(AnalysisSessionState.RECOMMENDATION_READY, snapshot.targetState());
        assertEquals("适合宿舍的耳机", snapshot.targetRecommendationContext().getQueryText());
        assertEquals("PRODUCT_RECOMMENDATION", snapshot.messageType());
        assertEquals("{\"items\":[]}", snapshot.payloadJson());
        assertEquals(List.of("{\"tool\":\"RagSearchProduct\"}",
                "{\"tool\":\"SubmitProductRecommendation\"}"), snapshot.toolSummaryEvents());
        assertEquals(List.of("ev_1"), snapshot.usedEvidenceIds());
    }

    @Test
    void onlyAllowsTheCurrentOrNextEffectiveRound() {
        AnalysisSession session = session(1);

        factory.create(session, 1);
        factory.create(session, 2);
        assertThrows(IllegalArgumentException.class, () -> factory.create(session, 0));
        assertThrows(IllegalArgumentException.class, () -> factory.create(session, 3));
    }

    @Test
    void rejectsUnsupportedAssistantMessageTypes() {
        AnalysisSessionTurnContext turnContext = factory.create(session(0));

        assertThrows(IllegalArgumentException.class,
                () -> turnContext.stageAssistantMetadata("TOOL_CALL", null));
    }

    private AnalysisSession session(int roundCount) {
        AnalysisSession session = new AnalysisSession();
        session.setState("ANALYSIS_QA");
        session.setRecommendationContext("{}");
        session.setRoundCount(roundCount);
        return session;
    }
}
