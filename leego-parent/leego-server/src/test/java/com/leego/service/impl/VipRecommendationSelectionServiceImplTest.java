package com.leego.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.leego.analysis.session.recommendation.ProductRecommendationCard;
import com.leego.analysis.session.recommendation.ProductRecommendationPayload;
import com.leego.analysis.session.recommendation.RecommendationContext;
import com.leego.entity.AnalysisSession;
import com.leego.entity.AnalysisSessionMessage;
import com.leego.entity.UserSearchRecord;
import com.leego.mapper.AnalysisSessionMapper;
import com.leego.mapper.AnalysisSessionMessageMapper;
import com.leego.mapper.UserSearchRecordMapper;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import com.leego.service.ProductCandidateSearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VipRecommendationSelectionServiceImplTest {

    private AnalysisSessionMapper sessionMapper;
    private AnalysisSessionMessageMapper messageMapper;
    private UserSearchRecordMapper searchRecordMapper;
    private ProductAnalysisService productAnalysisService;
    private ProductCandidateSearchService candidateSearchService;
    private VipRecommendationSelectionServiceImpl service;

    @BeforeEach
    void setUp() {
        sessionMapper = mock(AnalysisSessionMapper.class);
        messageMapper = mock(AnalysisSessionMessageMapper.class);
        searchRecordMapper = mock(UserSearchRecordMapper.class);
        productAnalysisService = mock(ProductAnalysisService.class);
        candidateSearchService = mock(ProductCandidateSearchService.class);
        when(candidateSearchService.normalizeQuery(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        service = new VipRecommendationSelectionServiceImpl(
                sessionMapper, messageMapper, searchRecordMapper, productAnalysisService, candidateSearchService,
                new ObjectMapper(), "product-index-v1");
    }

    @Test
    void rejectsProductThatIsNotInPersistedRecommendationCards() {
        AnalysisSession session = session(11L, 8L);
        when(sessionMapper.selectBySessionId("as_1")).thenReturn(session);
        when(messageMapper.selectLatest(11L, 100)).thenReturn(List.of(recommendationMessage(7L)));

        assertThrows(IllegalArgumentException.class,
                () -> service.analyzeRecommendedProduct(8L, "as_1", 99L));
        verify(searchRecordMapper, never()).insert(any());
        verify(productAnalysisService, never()).analyzeProduct(any(), any(), anyString());
    }

    @Test
    void analyzesOnlyTheExplicitlySelectedCandidate() {
        AnalysisSession session = session(11L, 8L);
        when(sessionMapper.selectBySessionId("as_1")).thenReturn(session);
        when(messageMapper.selectLatest(11L, 100)).thenReturn(List.of(recommendationMessage(7L, 8L, 9L)));
        when(searchRecordMapper.insert(any())).thenReturn(1);
        ProductAnalyzeVO expected = ProductAnalyzeVO.builder().productId(7L).build();
        when(productAnalysisService.analyzeProduct(eq(7L), eq(8L), anyString())).thenReturn(expected);

        ProductAnalyzeVO actual = service.analyzeRecommendedProduct(8L, "as_1", 7L);

        assertEquals(expected, actual);
        verify(productAnalysisService).analyzeProduct(eq(7L), eq(8L), anyString());
        verify(productAnalysisService, never()).analyzeProduct(eq(8L), any(), anyString());
        verify(productAnalysisService, never()).analyzeProduct(eq(9L), any(), anyString());
        ArgumentCaptor<UserSearchRecord> recordCaptor = ArgumentCaptor.forClass(UserSearchRecord.class);
        verify(searchRecordMapper).insert(recordCaptor.capture());
        UserSearchRecord insertedRecord = recordCaptor.getValue();
        assertEquals("vip-ranker-v1", insertedRecord.getRankerVersion());
        assertTrue(insertedRecord.getRankerVersion().length() <= 20);
    }

    private AnalysisSession session(Long id, Long userId) {
        AnalysisSession session = new AnalysisSession();
        session.setId(id);
        session.setUserId(userId);
        return session;
    }

    private AnalysisSessionMessage recommendationMessage(Long... productIds) {
        List<ProductRecommendationCard> cards = java.util.Arrays.stream(productIds)
                .map(productId -> new ProductRecommendationCard(
                        productId, "测试商品" + productId, "image", "候选商品", List.of(), List.of(),
                        "匹配当前需求", List.of("通勤"), List.of()))
                .toList();
        ProductRecommendationPayload payload = new ProductRecommendationPayload(
                "RECOMMENDATION_PRESENTED", RecommendationContext.CURRENT_SCHEMA_VERSION,
                RecommendationContext.empty(), List.<String>of(), List.<String>of(), cards);
        AnalysisSessionMessage message = new AnalysisSessionMessage();
        message.setRole("ASSISTANT");
        message.setStatus("COMPLETED");
        message.setMessageType("PRODUCT_RECOMMENDATION");
        try {
            message.setPayloadJson(new ObjectMapper().writeValueAsString(payload));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
        return message;
    }
}
