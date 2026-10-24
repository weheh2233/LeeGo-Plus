package com.leego.analysis.session.state;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.message.AnalysisSessionResponseKind;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadata;
import com.leego.analysis.session.message.AnalysisSessionResponseMetadataCodec;
import com.leego.analysis.session.recommendation.RecommendationQuestionKey;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AnalysisSessionRoundResolverTest {

    private final AnalysisSessionResponseMetadataCodec metadataCodec =
            new AnalysisSessionResponseMetadataCodec(new ObjectMapper());
    private final AnalysisSessionRoundResolver resolver = new AnalysisSessionRoundResolver(metadataCodec);

    @Test
    void countsAUserReplyAfterAClarificationExactlyOnce() {
        AnalysisSession session = session(AnalysisSessionState.RECOMMENDATION_COLLECTING, 1);
        AnalysisSessionMessage clarification = assistant(
                metadataCodec.write(new AnalysisSessionResponseMetadata(
                        AnalysisSessionResponseKind.RECOMMENDATION_CLARIFICATION,
                        RecommendationQuestionKey.USE_CASE,
                        1)));

        assertEquals(2, resolver.effectiveRoundCount(session, List.of(clarification)));
        assertEquals(2, resolver.effectiveRoundCount(session, List.of(clarification)));
    }

    @Test
    void doesNotCountAnalysisAnswersOrMessagesOutsideCollectingState() {
        AnalysisSessionMessage analysisAnswer = assistant(
                metadataCodec.write(new AnalysisSessionResponseMetadata(
                        AnalysisSessionResponseKind.ANALYSIS_ANSWER, null, 1)));

        assertEquals(1, resolver.effectiveRoundCount(
                session(AnalysisSessionState.RECOMMENDATION_COLLECTING, 1), List.of(analysisAnswer)));
        assertEquals(1, resolver.effectiveRoundCount(
                session(AnalysisSessionState.ANALYSIS_QA, 1), List.of(analysisAnswer)));
    }

    @Test
    void neverIncrementsAfterThirdRound() {
        AnalysisSessionMessage clarification = assistant(
                metadataCodec.write(new AnalysisSessionResponseMetadata(
                        AnalysisSessionResponseKind.RECOMMENDATION_CLARIFICATION,
                        RecommendationQuestionKey.USE_CASE,
                        1)));

        assertEquals(3, resolver.effectiveRoundCount(
                session(AnalysisSessionState.RECOMMENDATION_COLLECTING, 3), List.of(clarification)));
    }

    private AnalysisSession session(AnalysisSessionState state, int roundCount) {
        AnalysisSession session = new AnalysisSession();
        session.setState(state.name());
        session.setRoundCount(roundCount);
        session.setRecommendationContext("{}");
        return session;
    }

    private AnalysisSessionMessage assistant(String payloadJson) {
        AnalysisSessionMessage message = new AnalysisSessionMessage();
        message.setRole("ASSISTANT");
        message.setPayloadJson(payloadJson);
        return message;
    }
}
