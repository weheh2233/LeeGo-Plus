package com.leego.analysis.session.state;

import com.leego.analysis.session.recommendation.RecommendationReadiness;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AnalysisSessionStateMachineTest {

    private final AnalysisSessionStateMachine stateMachine = new AnalysisSessionStateMachine();

    @Test
    void followsTheRecommendationHappyPath() {
        RecommendationReadiness collecting = readiness(false, 0);
        RecommendationReadiness ready = readiness(true, 1);

        assertEquals(AnalysisSessionState.RECOMMENDATION_COLLECTING,
                stateMachine.transition(
                        AnalysisSessionState.ANALYSIS_QA,
                        AnalysisSessionDecision.START_RECOMMENDATION,
                        collecting,
                        0));
        assertEquals(AnalysisSessionState.RECOMMENDATION_COLLECTING,
                stateMachine.transition(
                        AnalysisSessionState.RECOMMENDATION_COLLECTING,
                        AnalysisSessionDecision.ASK_CLARIFICATION,
                        collecting,
                        0));
        assertEquals(AnalysisSessionState.RECOMMENDATION_READY,
                stateMachine.transition(
                        AnalysisSessionState.RECOMMENDATION_COLLECTING,
                        AnalysisSessionDecision.SEARCH_PRODUCTS,
                        ready,
                        0));
        assertEquals(AnalysisSessionState.RECOMMENDATION_PRESENTED,
                stateMachine.transition(
                        AnalysisSessionState.RECOMMENDATION_READY,
                        AnalysisSessionDecision.PRESENT_RECOMMENDATIONS,
                        ready,
                        2));
    }

    @Test
    void preservesStateDuringIntentClarificationAndCanReturnToAnalysis() {
        RecommendationReadiness readiness = readiness(false, 0);

        assertEquals(AnalysisSessionState.RECOMMENDATION_PRESENTED,
                stateMachine.transition(
                        AnalysisSessionState.RECOMMENDATION_PRESENTED,
                        AnalysisSessionDecision.CLARIFY_INTENT,
                        readiness,
                        0));
        assertEquals(AnalysisSessionState.ANALYSIS_QA,
                stateMachine.transition(
                        AnalysisSessionState.RECOMMENDATION_PRESENTED,
                        AnalysisSessionDecision.ANSWER_ANALYSIS,
                        readiness,
                        0));
    }

    @Test
    void rejectsFurtherClarificationAfterThirdRound() {
        assertThrows(IllegalStateException.class, () -> stateMachine.transition(
                AnalysisSessionState.RECOMMENDATION_COLLECTING,
                AnalysisSessionDecision.ASK_CLARIFICATION,
                readiness(true, 3),
                0));
    }

    @Test
    void rejectsSearchBeforeReadyAndUntrustedRecommendationCounts() {
        assertThrows(IllegalStateException.class, () -> stateMachine.transition(
                AnalysisSessionState.RECOMMENDATION_COLLECTING,
                AnalysisSessionDecision.SEARCH_PRODUCTS,
                readiness(false, 1),
                0));
        assertThrows(IllegalStateException.class, () -> stateMachine.transition(
                AnalysisSessionState.RECOMMENDATION_COLLECTING,
                AnalysisSessionDecision.PRESENT_RECOMMENDATIONS,
                readiness(true, 1),
                2));
        assertThrows(IllegalArgumentException.class, () -> stateMachine.transition(
                AnalysisSessionState.RECOMMENDATION_READY,
                AnalysisSessionDecision.PRESENT_RECOMMENDATIONS,
                readiness(true, 1),
                0));
        assertThrows(IllegalArgumentException.class, () -> stateMachine.transition(
                AnalysisSessionState.RECOMMENDATION_READY,
                AnalysisSessionDecision.PRESENT_RECOMMENDATIONS,
                readiness(true, 1),
                4));
    }

    private RecommendationReadiness readiness(boolean ready, int rounds) {
        return new RecommendationReadiness(ready, false, rounds, List.of());
    }
}
