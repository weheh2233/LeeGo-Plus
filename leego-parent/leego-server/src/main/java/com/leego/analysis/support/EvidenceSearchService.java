package com.leego.analysis.support;

import com.leego.analysis.agent.AnalysisContext;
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
        return search(context == null ? null : context.productId(), query, scope, requestedTopK);
    }

    /** 按商品主键检索，供追问会话等只有 productId 的调用方复用。 */
    public List<EvidenceItem> search(Long productId, String query, String scope, int requestedTopK) {
        if (query == null || query.isBlank() || productId == null) {
            log.info("event=analysis.evidence.end status=skipped productId={} reason=missing-input resultCount=0", productId);
            return Collections.emptyList();
        }
        int topK = Math.max(1, Math.min(requestedTopK <= 0 ? 5 : requestedTopK, 5));
        String normalizedScope = normalizeScope(scope);
        long startNanos = System.nanoTime();

        try {
            SearchRequest request = SearchRequest.builder()
                    .query(query.trim())
                    .topK(topK)
                    .similarityThreshold(0.55)
                    .filterExpression(buildFilter(productId, normalizedScope))
                    .build();
            List<Document> documents = evidenceVectorStore.similaritySearch(request);
            List<EvidenceItem> results = documents.stream()
                    .map(this::toEvidenceItem)
                    .filter(item -> item.evidenceId() != null && item.content() != null)
                    .collect(Collectors.toList());
            log.info("event=analysis.evidence.end status=success productId={} scope={} topK={} candidateCount={} resultCount={} elapsedMs={}",
                    productId, normalizedScope, topK, documents.size(), results.size(), elapsedMillis(startNanos));
            return results;
        } catch (Exception e) {
            log.warn("event=analysis.evidence.end status=degraded productId={} scope={} topK={} resultCount=0 elapsedMs={}",
                    productId, normalizedScope, topK, elapsedMillis(startNanos), e);
            return Collections.emptyList();
        }
    }

    private long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private String buildFilter(Long productId, String scope) {
        String productFilter = "documentType == 'PRODUCT_EVIDENCE' && productId == " + productId;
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
                document.getScore(),
                metadataText(document, "sourceFile"),
                metadataText(document, "sourceUrl"),
                metadataIndex(document, "chunkIndex")
        );
    }

    private String metadataText(Document document, String key) {
        Object value = document.getMetadata().get(key);
        return value == null ? null : value.toString();
    }

    private Integer metadataIndex(Document document, String key) {
        Object value = document.getMetadata().get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Integer.valueOf(text.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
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
