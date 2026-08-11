package com.leego.analysis;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Slf4j
@Service
public class EvidenceSearchService {

    private final VectorStore evidenceVectorStore;

    public EvidenceSearchService(@Lazy @Qualifier("analysisEvidenceVectorStore") VectorStore evidenceVectorStore) {
        this.evidenceVectorStore = evidenceVectorStore;
    }

    public List<EvidenceItem> search(AnalysisContext context, String query, String scope, int requestedTopK) {
        if (query == null || query.isBlank()) {
            return Collections.emptyList();
        }
        int topK = Math.max(1, Math.min(requestedTopK <= 0 ? 5 : requestedTopK, 5));
        String normalizedScope = normalizeScope(scope);

        try {
            SearchRequest request = SearchRequest.builder()
                    .query(query.trim())
                    .topK(topK)
                    .similarityThreshold(0.55)
                    .filterExpression(buildFilter(context, normalizedScope))
                    .build();
            return evidenceVectorStore.similaritySearch(request).stream()
                    .map(this::toEvidenceItem)
                    .filter(item -> item.evidenceId() != null && item.content() != null)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("商品证据检索失败，按无证据降级: productId={}, scope={}",
                    context.productId(), normalizedScope, e);
            return Collections.emptyList();
        }
    }

    private String buildFilter(AnalysisContext context, String scope) {
        String productFilter = "documentType == 'PRODUCT_EVIDENCE' && productId == " + context.productId();
        String lawFilter = "documentType == 'LAW'";
        return switch (scope) {
            case "PRODUCT" -> productFilter;
            case "LAW" -> lawFilter;
            default -> "(" + productFilter + ") || (" + lawFilter + ")";
        };
    }

    private EvidenceItem toEvidenceItem(Document document) {
        Object type = document.getMetadata().get("documentType");
        Object evidenceId = document.getMetadata().get("evidenceId");
        Object title = document.getMetadata().get("title");
        return new EvidenceItem(
                evidenceId == null ? document.getId() : evidenceId.toString(),
                "LAW".equals(type == null ? "" : type.toString()) ? "GLOBAL" : "PRODUCT",
                title == null ? "" : title.toString(),
                document.getText(),
                document.getScore()
        );
    }

    private String normalizeScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return "BOTH";
        }
        String normalized = scope.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "PRODUCT", "LAW", "BOTH" -> normalized;
            default -> "BOTH";
        };
    }
}
