package com.leego.analysis.observability;

import com.leego.analysis.support.EvidenceSearchService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EvidenceSearchLoggingTest {
    private final VectorStore store = mock(VectorStore.class);
    private final EvidenceSearchService service = new EvidenceSearchService(store);

    @Test
    void successIncludesCandidateAndReturnedCountsWithNormalizedParameters() {
        Document missingContent = mock(Document.class);
        when(missingContent.getId()).thenReturn("e2");
        when(missingContent.getMetadata()).thenReturn(Map.of());
        List<Document> documents = List.of(new Document("content", Map.of("evidenceId", "e1")), missingContent);
        when(store.similaritySearch(any(SearchRequest.class))).thenReturn(documents);
        try (var scope = AnalysisLogContext.open(40L);
             var logs = new CapturingLogAppender(EvidenceSearchService.class)) {
            assertEquals(1, service.search(40L, "query", " law ", 100).size());
            var log = logs.list.getLast();
            assertTrue(log.getFormattedMessage().contains("status=success productId=40 scope=LAW topK=5 candidateCount=2 resultCount=1"));
            assertEquals("40", log.getMDCPropertyMap().get("productId"));
            assertNotNull(log.getMDCPropertyMap().get("traceId"));
        }
    }

    @Test
    void degradedSearchDiffersFromSuccessfulZeroHitsAndCarriesException() {
        try (var logs = new CapturingLogAppender(EvidenceSearchService.class)) {
            when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
            assertTrue(service.search(40L, "query", "BOTH", 5).isEmpty());
            assertTrue(logs.list.getLast().getFormattedMessage().contains("status=success"));
            when(store.similaritySearch(any(SearchRequest.class))).thenThrow(new IllegalStateException("unavailable"));
            assertTrue(service.search(40L, "query", "BOTH", 5).isEmpty());
            assertTrue(logs.list.getLast().getFormattedMessage().contains("status=degraded"));
            assertNotNull(logs.list.getLast().getThrowableProxy());
        }
    }

    @Test
    void invalidInputSkipsVectorStore() {
        try (var logs = new CapturingLogAppender(EvidenceSearchService.class)) {
            assertTrue(service.search(40L, " ", "BOTH", 5).isEmpty());
            verifyNoInteractions(store);
            assertTrue(logs.list.getLast().getFormattedMessage().contains("status=skipped"));
        }
    }
}
