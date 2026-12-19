package com.leego.rag.eval;

import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.EvidenceIndexInitializer;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import com.leego.service.ProductCandidateSearchService;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 向量相似度诊断：输出每条查询的 top5 向量分数，用于判断“加向量阈值能否挡住误召回”。
 * 结果写入 {@code target/rag-eval/vector-scores.tsv}，不参与常规评测。
 */
@Tag("eval")
@ActiveProfiles("dev")
@SpringBootTest(
        classes = LeegoWebApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "leego.rag.search-cache.enabled=false",
                "leego.rag.index-sync.drain-initial-delay-ms=86400000",
                "leego.rag.index-sync.reconcile-initial-delay-ms=86400000",
                "logging.level.org.springframework.ai=INFO",
                "spring.main.banner-mode=off"
        }
)
class VectorScoreDiagnosticTest {

    @MockitoBean
    private EvidenceIndexInitializer evidenceIndexInitializer;

    @MockitoBean
    private ProductIndexSyncScheduler productIndexSyncScheduler;

    @MockitoBean
    private AnalysisSessionRecovery analysisSessionRecovery;

    @Autowired
    private ProductCandidateSearchService searchService;

    @Autowired
    private VectorStore vectorStore;

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void dumpsTopVectorScores() throws Exception {
        List<RagEvalModel.Query> queries = RagEvalModel.loadQueries();
        Assumptions.assumeFalse(queries.isEmpty(), "queries.jsonl 为空");

        List<String> lines = new ArrayList<>();
        for (RagEvalModel.Query query : queries) {
            String normalized = searchService.normalizeQuery(query.query());
            List<Document> documents = vectorStore.similaritySearch(
                    SearchRequest.builder().query(normalized).topK(5).build());
            String scores = documents.stream()
                    .map(document -> String.format(java.util.Locale.ROOT, "%.4f",
                            document.getScore() == null ? 0.0 : document.getScore()))
                    .reduce((left, right) -> left + "," + right)
                    .orElse("");
            lines.add(query.qid() + "\t" + query.type() + "\t"
                    + normalized + "\t" + scores);
        }
        Path path = Path.of("target", "rag-eval", "vector-scores.tsv");
        RagEvalModel.writeLines(path, lines);
        System.out.println("[vector-diag] 写入 " + path.toAbsolutePath());
    }
}