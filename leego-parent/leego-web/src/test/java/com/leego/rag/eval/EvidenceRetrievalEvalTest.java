package com.leego.rag.eval;

import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.EvidenceItem;
import com.leego.analysis.support.EvidenceSearchService;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 证据检索离线评测。
 *
 * <p>直接调用 {@link EvidenceSearchService}，评测商品证据和全局法规证据的召回质量。
 * 法规语料为公开条文节选（按条切分，ID 形如 law-*-25），商品证据一商品一块；评测集包含
 * 2 条库内无答案的负例，用于观察空结果率，而不是只看满分。</p>
 *
 * <p>运行命令：</p>
 * <pre>
 * mvn -pl leego-web -am test -Dtest=EvidenceRetrievalEvalTest \
 *     -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 */
@Tag("eval")
@ActiveProfiles("dev")
@SpringBootTest(
        classes = LeegoWebApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "leego.rag.index-sync.drain-initial-delay-ms=86400000",
                "leego.rag.index-sync.reconcile-initial-delay-ms=86400000",
                "logging.level.org.springframework.ai=INFO",
                "spring.main.banner-mode=off"
        }
)
class EvidenceRetrievalEvalTest {

    private static final int TOP_K = 5;
    private static final int MIN_RELEVANT_GRADE = 1;

    @MockitoBean
    private ProductIndexSyncScheduler productIndexSyncScheduler;

    @MockitoBean
    private AnalysisSessionRecovery analysisSessionRecovery;

    @Autowired
    private EvidenceSearchService evidenceSearchService;

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void runsEvidenceEval() throws Exception {
        List<RagEvalModel.EvidenceQuery> queries = RagEvalModel.loadEvidenceQueries();
        Assumptions.assumeFalse(queries.isEmpty(), "evidence-queries.jsonl 为空，无法执行评测");

        Map<String, Map<String, Integer>> gradesByQid = new LinkedHashMap<>();
        for (RagEvalModel.EvidenceQrel qrel : RagEvalModel.loadEvidenceQrels()) {
            int grade = qrel.grade() == null ? 0 : qrel.grade();
            gradesByQid.computeIfAbsent(qrel.qid(), ignored -> new HashMap<>())
                    .put(qrel.evidenceId(), grade);
        }

        List<EvidenceResult> results = new ArrayList<>();
        for (RagEvalModel.EvidenceQuery query : queries) {
            long startNanos = System.nanoTime();
            List<EvidenceItem> items = evidenceSearchService.search(
                    query.productId(), query.query(), query.scope(), TOP_K);
            long latencyMs = Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);

            List<String> evidenceIds = items.stream()
                    .map(EvidenceItem::evidenceId)
                    .toList();
            Map<String, Integer> grades = gradesByQid.getOrDefault(query.qid(), Map.of());

            EvidenceResult result = new EvidenceResult(
                    query,
                    evidenceIds,
                    grades,
                    RetrievalMetrics.recallAtK(
                            evidenceIds, grades, TOP_K, MIN_RELEVANT_GRADE),
                    RetrievalMetrics.ndcgAtK(evidenceIds, grades, TOP_K),
                    RetrievalMetrics.mrr(evidenceIds, grades, MIN_RELEVANT_GRADE),
                    latencyMs
            );
            results.add(result);
            System.out.printf("[evidence-eval] %s results=%d recall=%s mrr=%s latency=%dms%n",
                    query.qid(), evidenceIds.size(),
                    formatMetric(result.recall()), formatMetric(result.mrr()), latencyMs);
        }

        writeReport(results);
        assertFalse(results.isEmpty(), "没有执行任何证据查询");
    }

    private void writeReport(List<EvidenceResult> results) throws IOException {
        long labeled = results.stream().filter(result -> !result.grades().isEmpty()).count();
        StringBuilder report = new StringBuilder();
        report.append("# Evidence Retrieval Eval Report\n\n");
        report.append("- 时间: ").append(LocalDateTime.now()).append('\n');
        report.append("- 查询数: ").append(results.size()).append('\n');
        report.append("- 有 qrels 的查询数: ").append(labeled).append('\n');
        report.append("- 指标口径: Recall@").append(TOP_K).append("/nDCG@").append(TOP_K)
                .append("/MRR 只统计有 qrels 的查询。\n\n");

        report.append("## 总体指标\n\n");
        report.append("| 指标 | 值 |\n|---|---|\n");
        report.append("| Recall@").append(TOP_K).append(" (grade>=")
                .append(MIN_RELEVANT_GRADE).append(") | ")
                .append(formatMetric(mean(results, EvidenceResult::recall))).append(" |\n");
        report.append("| nDCG@").append(TOP_K).append(" | ")
                .append(formatMetric(mean(results, EvidenceResult::ndcg))).append(" |\n");
        report.append("| MRR | ")
                .append(formatMetric(mean(results, EvidenceResult::mrr))).append(" |\n");
        report.append("| Empty-result Rate | ")
                .append(formatMetric(emptyRate(results))).append(" |\n");
        report.append("| p50 latency | ")
                .append(formatMillis(percentile(results, 50))).append(" |\n");
        report.append("| p95 latency | ")
                .append(formatMillis(percentile(results, 95))).append(" |\n\n");

        report.append("## 逐查询结果\n\n");
        report.append("| qid | productId | scope | 查询 | 结果数 | Recall@")
                .append(TOP_K).append(" | nDCG@").append(TOP_K)
                .append(" | MRR | Top evidenceId | 延迟 |\n");
        report.append("|---|---|---|---|---|---|---|---|---|---|\n");
        for (EvidenceResult result : results) {
            report.append("| ").append(result.query().qid())
                    .append(" | ").append(result.query().productId())
                    .append(" | ").append(nullToDefault(result.query().scope(), "BOTH"))
                    .append(" | ").append(escapeMarkdown(result.query().query()))
                    .append(" | ").append(result.evidenceIds().size())
                    .append(" | ").append(formatMetric(result.recall()))
                    .append(" | ").append(formatMetric(result.ndcg()))
                    .append(" | ").append(formatMetric(result.mrr()))
                    .append(" | ").append(result.evidenceIds().stream().limit(3)
                            .collect(Collectors.joining(", ")))
                    .append(" | ").append(result.latencyMs()).append("ms |\n");
        }

        Path path = Path.of("target", "evidence-eval-report.md");
        RagEvalModel.createParent(path);
        Files.writeString(path, report.toString(), StandardCharsets.UTF_8);
        System.out.println("[evidence-eval] 报告已写入 " + path.toAbsolutePath());
    }

    private double mean(List<EvidenceResult> results, ToDoubleFunction<EvidenceResult> mapper) {
        return RetrievalMetrics.mean(results.stream().mapToDouble(mapper).boxed().toList());
    }

    private double emptyRate(List<EvidenceResult> results) {
        if (results.isEmpty()) {
            return Double.NaN;
        }
        long empty = results.stream().filter(result -> result.evidenceIds().isEmpty()).count();
        return (double) empty / results.size();
    }

    private double percentile(List<EvidenceResult> results, double percentile) {
        return RetrievalMetrics.percentile(
                results.stream().map(EvidenceResult::latencyMs).toList(), percentile);
    }

    private String formatMetric(double value) {
        return Double.isNaN(value) ? "-" : String.format(Locale.ROOT, "%.3f", value);
    }

    private String formatMillis(double value) {
        return Double.isNaN(value) ? "-" : String.format(Locale.ROOT, "%.0f ms", value);
    }

    private String escapeMarkdown(String value) {
        return value == null ? "" : value.replace("|", "\\|").replace("\n", " ");
    }

    private String nullToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private record EvidenceResult(
            RagEvalModel.EvidenceQuery query,
            List<String> evidenceIds,
            Map<String, Integer> grades,
            double recall,
            double ndcg,
            double mrr,
            long latencyMs
    ) {
    }
}
