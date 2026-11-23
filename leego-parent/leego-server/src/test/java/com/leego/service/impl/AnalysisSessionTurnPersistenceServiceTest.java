package com.leego.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.state.AnalysisSessionTurnPersistenceService;
import com.leego.analysis.session.recommendation.RecommendationSource;
import com.leego.analysis.session.state.AnalysisSessionState;
import com.leego.analysis.session.state.AnalysisSessionTurnSnapshot;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.analysis.session.recommendation.RecommendationContextCodec;
import com.leego.analysis.session.recommendation.RecommendationContextMerger;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import com.leego.mapper.AnalysisSessionMapper;
import com.leego.mapper.AnalysisSessionMessageMapper;
import com.leego.mapper.UserSearchRecordMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalysisSessionTurnPersistenceServiceTest {

    private AnalysisSessionMapper sessionMapper;
    private AnalysisSessionMessageMapper messageMapper;
    private UserSearchRecordMapper searchRecordMapper;
    private RecommendationContextCodec codec;
    private AnalysisSessionTurnPersistenceService service;

    @BeforeEach
    void setUp() {
        sessionMapper = mock(AnalysisSessionMapper.class);
        messageMapper = mock(AnalysisSessionMessageMapper.class);
        searchRecordMapper = mock(UserSearchRecordMapper.class);
        RecommendationContextMerger merger = new RecommendationContextMerger();
        codec = new RecommendationContextCodec(new ObjectMapper(), merger);
        service = new AnalysisSessionTurnPersistenceService(
                sessionMapper, messageMapper, searchRecordMapper, codec, new ObjectMapper());
    }

    @Test
    void atomicallyStagesSessionBeforeCompletingTheAssistantMessage() {
        RecommendationContext expected = RecommendationContext.empty();
        RecommendationContext target = readyContext();
        AnalysisSession session = session(AnalysisSessionState.ANALYSIS_QA, expected, 0);
        AnalysisSessionMessage message = generatingMessage();
        when(sessionMapper.selectBySessionIdForUpdate("as_1")).thenReturn(session);
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(message);
        when(sessionMapper.updateRecommendationState(anyLong(), anyString(), anyString(), anyInt())).thenReturn(1);
        when(messageMapper.completeGeneratingResult(message)).thenReturn(1);

        service.complete("as_1", 10L, "推荐结果", snapshot(expected, target, true));

        InOrder order = inOrder(sessionMapper, messageMapper);
        order.verify(sessionMapper).selectBySessionIdForUpdate("as_1");
        order.verify(messageMapper).selectByIdForUpdate(10L);
        order.verify(sessionMapper).updateRecommendationState(
                1L, "RECOMMENDATION_READY", codec.write(target), 1);
        order.verify(messageMapper).completeGeneratingResult(message);
        assertEquals("推荐结果", message.getContent());
        assertEquals("PRODUCT_RECOMMENDATION", message.getMessageType());
        assertEquals("[\"ev_1\"]", message.getUsedEvidenceIds());
        assertEquals("[\"{\\\"candidateIds\\\":[]}\"]", message.getToolSummary());
        assertEquals("COMPLETED", message.getStatus());
    }

    @Test
    void ordinaryTextCompletionDoesNotRewriteSessionState() {
        RecommendationContext context = RecommendationContext.empty();
        AnalysisSession session = session(AnalysisSessionState.ANALYSIS_QA, context, 0);
        AnalysisSessionMessage message = generatingMessage();
        when(sessionMapper.selectBySessionIdForUpdate("as_1")).thenReturn(session);
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(message);
        when(messageMapper.completeGeneratingResult(message)).thenReturn(1);

        service.complete("as_1", 10L, "解释结果", new AnalysisSessionTurnSnapshot(
                AnalysisSessionState.ANALYSIS_QA, context, 0, 0,
                false, AnalysisSessionState.ANALYSIS_QA, context, 0,
                "TEXT", null, List.of(), List.of()));

        verify(sessionMapper, never()).updateRecommendationState(anyLong(), anyString(), anyString(), anyInt());
        verify(messageMapper).completeGeneratingResult(message);
    }

    @Test
    void rejectsAStaleModelResultBeforeAnyBusinessUpdate() {
        RecommendationContext expected = RecommendationContext.empty();
        AnalysisSession session = session(AnalysisSessionState.RECOMMENDATION_COLLECTING, expected, 1);
        AnalysisSessionMessage message = generatingMessage();
        when(sessionMapper.selectBySessionIdForUpdate("as_1")).thenReturn(session);
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(message);

        assertThrows(IllegalStateException.class,
                () -> service.complete("as_1", 10L, "过期结果", snapshot(expected, readyContext(), true)));

        verify(sessionMapper, never()).updateRecommendationState(anyLong(), anyString(), anyString(), anyInt());
        verify(messageMapper, never()).completeGeneratingResult(any());
    }

    @Test
    void rejectsStaleTextRepliesEvenWhenTheyDoNotChangeSessionState() {
        RecommendationContext expected = RecommendationContext.empty();
        AnalysisSession session = session(AnalysisSessionState.RECOMMENDATION_COLLECTING, expected, 0);
        AnalysisSessionMessage message = generatingMessage();
        when(sessionMapper.selectBySessionIdForUpdate("as_1")).thenReturn(session);
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(message);

        AnalysisSessionTurnSnapshot snapshot = new AnalysisSessionTurnSnapshot(
                AnalysisSessionState.ANALYSIS_QA, expected, 0, 0,
                false, AnalysisSessionState.ANALYSIS_QA, expected, 0,
                "TEXT", null, List.of(), List.of());

        assertThrows(IllegalStateException.class,
                () -> service.complete("as_1", 10L, "过期解释", snapshot));
        verify(messageMapper, never()).completeGeneratingResult(any());
    }

    @Test
    void failureOnlyUpdatesTheGeneratingAssistantMessage() {
        AnalysisSessionMessage message = generatingMessage();
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(message);
        when(messageMapper.failGeneratingResult(message)).thenReturn(1);

        service.fail(10L, "部分回答");

        assertEquals("部分回答", message.getContent());
        assertEquals("ERROR", message.getMessageType());
        assertEquals("FAILED", message.getStatus());
        verify(messageMapper).failGeneratingResult(message);
        verify(sessionMapper, never()).updateRecommendationState(anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    void completedAndFailedMessagesAreIdempotent() {
        AnalysisSession session = session(AnalysisSessionState.ANALYSIS_QA, RecommendationContext.empty(), 0);
        AnalysisSessionMessage completed = generatingMessage();
        completed.setStatus("COMPLETED");
        when(sessionMapper.selectBySessionIdForUpdate("as_1")).thenReturn(session);
        when(messageMapper.selectByIdForUpdate(10L)).thenReturn(completed);

        service.complete("as_1", 10L, "重复完成", new AnalysisSessionTurnSnapshot(
                AnalysisSessionState.ANALYSIS_QA, RecommendationContext.empty(), 0, 0,
                false, AnalysisSessionState.ANALYSIS_QA, RecommendationContext.empty(), 0,
                "TEXT", null, List.of(), List.of()));
        verify(messageMapper, never()).completeGeneratingResult(any());

        AnalysisSessionMessage failed = generatingMessage();
        failed.setStatus("FAILED");
        when(messageMapper.selectByIdForUpdate(11L)).thenReturn(failed);
        service.fail(11L, "重复失败");
        verify(messageMapper, never()).failGeneratingResult(failed);
    }

    @Test
    void rejectsAForgedNoOpSnapshotThatActuallyChangesState() {
        AnalysisSessionTurnSnapshot forged = new AnalysisSessionTurnSnapshot(
                AnalysisSessionState.ANALYSIS_QA,
                RecommendationContext.empty(),
                0,
                0,
                false,
                AnalysisSessionState.RECOMMENDATION_READY,
                readyContext(),
                0,
                "TEXT",
                null,
                List.of(),
                List.of()
        );

        assertThrows(IllegalArgumentException.class,
                () -> service.complete("as_1", 10L, "伪造结果", forged));
        verify(sessionMapper, never()).selectBySessionIdForUpdate(anyString());
    }

    private AnalysisSessionTurnSnapshot snapshot(
            RecommendationContext expected,
            RecommendationContext target,
            boolean dirty
    ) {
        return new AnalysisSessionTurnSnapshot(
                AnalysisSessionState.ANALYSIS_QA,
                expected,
                0,
                1,
                dirty,
                AnalysisSessionState.RECOMMENDATION_READY,
                target,
                1,
                "PRODUCT_RECOMMENDATION",
                "{\"items\":[]}",
                List.of("ev_1"),
                List.of("{\"candidateIds\":[]}")
        );
    }

    private AnalysisSession session(
            AnalysisSessionState state,
            RecommendationContext context,
            int roundCount
    ) {
        AnalysisSession session = new AnalysisSession();
        session.setId(1L);
        session.setSessionId("as_1");
        session.setAnalysisId("pa_1");
        session.setUserId(8L);
        session.setState(state.name());
        session.setRecommendationContext(codec.write(context));
        session.setRoundCount(roundCount);
        return session;
    }

    private AnalysisSessionMessage generatingMessage() {
        AnalysisSessionMessage message = new AnalysisSessionMessage();
        message.setId(10L);
        message.setMessageId("am_1");
        message.setAnalysisSessionId(1L);
        message.setRole("ASSISTANT");
        message.setStatus("GENERATING");
        return message;
    }

    private RecommendationContext readyContext() {
        return RecommendationContext.builder()
                .queryText("适合宿舍的耳机")
                .category(RecommendationContext.SourcedText.builder()
                        .value("耳机")
                        .source(RecommendationSource.USER)
                        .build())
                .useCases(java.util.List.of("宿舍"))
                .build();
    }
}
