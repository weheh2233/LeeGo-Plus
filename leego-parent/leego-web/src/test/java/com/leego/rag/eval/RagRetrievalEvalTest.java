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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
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
 * 商品候选检索离线评测。
 *
 * <p>调用与生产相同的 {@link ProductCandidateSearchService}，但关闭候选缓存，
 * 因此指标反映真实召回 + RRF + 业务重排结果。评测默认不随普通测试执行。</p>
 *
 * <p>运行命令：</p>
 * <pre>
 * mvn -pl leego-web -am test -Dtest=RagRetrievalEvalTest \
 *     -Dtest.excluded.groups= -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 *
 * <p>对比不同召回模式时追加 {@code -Dleego.rag.retrieval.mode=keyword|vector|hybrid}。</p>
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
class RagRetrievalEvalTest {

    private static final int RECALL_K = 20;
    private static final int NDCG_K = 10;
    private static final int PRECISION_K = 10;
    private static final int MIN_RELEVANT_GRADE = 2;

    @MockitoBean
    private EvidenceIndexInitializer evidenceIndexInitializer;

    @MockitoBean
    private ProductIndexSyncScheduler productIndexSyncScheduler;

    @MockitoBean
    private AnalysisSessionRecovery analysisSessionRecovery;

    @Autowired
    private ProductCandidateSearchService searchService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Environment environment;

    @Test
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    void runsRetrievalEval() throws Exception {
        List<RagEvalModel.Query> queries = RagEvalModel.loadQueries();
        Assumptions.assumeFalse(queries.isEmpty(), "queries.jsonl 为空，无法执行评测");

        String split = System.getProperty("leego.eval.split", "").trim();
        List<RagEvalModel.Query> selected = queries.stream()
                .filter(query -> split.isEmpty() || split.equalsIgnoreCase(query.split()))
                .toList();
        Assumptions.assumeFalse(selected.isEmpty(), "指定 split 下没有查询: " + split);

        Map<String, Map<Long, Integer>> gradesByQid = loadGrades();
        Map<String, Long> poolSizeByQid = RagEvalModel.loadPool().stream()
                .collect(Collectors.groupingBy(RagEvalModel.PoolEntry::qid, Collectors.counting()));
        List<QueryResult> results = new ArrayList<>();

        for (RagEvalModel.Query query : selected) {
            String normalized = searchService.normalizeQuery(query.query());
            long startNanos = System.nanoTime();
            List<Long> ranked = searchService.rankCandidateProductIds(
                    normalized, query.budget(), RECALL_K, "rag-eval-" + query.qid());
            long latencyMs = Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);

            List<Long> topK = ranked.stream().limit(RECALL_K).toList();
            Map<Long, Integer> grades = gradesByQid.getOrDefault(query.qid(), Map.of());
            Map<Long, Double> minPrices = loadMinPrices(topK);

            QueryResult result = new QueryResult(
                    query,
                    normalized,
                    topK,
                    grades,
                    grades.size(),
                    poolSizeByQid.getOrDefault(query.qid(), 0L),
                    RetrievalMetrics.recallAtK(topK, grades, RECALL_K, MIN_RELEVANT_GRADE),
                    RetrievalMetrics.ndcgAtK(topK, grades, NDCG_K),
                    RetrievalMetrics.mrr(topK, grades, MIN_RELEVANT_GRADE),
                    RetrievalMetrics.precisionAtK(topK, grades, PRECISION_K, MIN_RELEVANT_GRADE),
                    RetrievalMetrics.labeledFalsePositiveAtK(topK, grades, PRECISION_K),
                    RetrievalMetrics.budgetComplianceAtK(
                            topK, minPrices, query.budget(), PRECISION_K),
                    latencyMs
            );
            results.add(result);
            System.out.printf("[rag-eval] %s type=%s results=%d recall=%s ndcg=%s latency=%dms%n",
                    query.qid(), query.type(), topK.size(),
                    formatMetric(result.recall()), formatMetric(result.ndcg()), latencyMs);
        }

        writeReport(results);
        assertFalse(results.isEmpty(), "没有执行任何查询");
    }

    private Map<String, Map<Long, Integer>> loadGrades() throws IOException {
        Map<String, Map<Long, Integer>> grades = new LinkedHashMap<>();

        // 先加载助手标注，再由人工/规则 qrels 覆盖，避免 assistant 标签污染精确集。
        for (RagEvalModel.Qrel qrel : RagEvalModel.loadAssistantLabels()) {
            if (qrel.productId() == null) {
                continue;
            }
            int grade = qrel.grade() == null ? 0 : qrel.grade();
            grades.computeIfAbsent(qrel.qid(), ignored -> new HashMap<>())
                    .put(qrel.productId(), grade);
        }

        for (RagEvalModel.Qrel qrel : RagEvalModel.loadQrels()) {
            Long productId = qrel.productId();
            if (productId == null && qrel.productCode() != null && !qrel.productCode().isBlank()) {
                productId = resolveProductId(qrel.productCode().trim());
            }
            if (productId == null) {
                System.out.println("[rag-eval] 跳过无法解析的 qrel: " + qrel);
                continue;
            }
            int grade = qrel.grade() == null ? 0 : qrel.grade();
            grades.computeIfAbsent(qrel.qid(), ignored -> new HashMap<>()).put(productId, grade);
        }

        // CSV 标注覆盖同名 qrel，便于在冻结集上迭代。
        for (RagEvalModel.Label label : RagEvalModel.loadLabeledCsv()) {
            grades.computeIfAbsent(label.qid(), ignored -> new HashMap<>())
                    .put(label.productId(), label.grade());
        }
        return grades;
    }

    private Long resolveProductId(String productCode) {
        List<Long> ids = jdbcTemplate.query(
                "SELECT id FROM product WHERE product_code = ?",
                (resultSet, rowNum) -> resultSet.getLong(1),
                productCode);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Map<Long, Double> loadMinPrices(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",",
                Collections.nCopies(productIds.size(), "?"));
        String sql = "SELECT product_id, MIN(price) AS min_price FROM platform_price "
                + "WHERE is_available = 1 AND product_id IN (" + placeholders + ") "
                + "GROUP BY product_id";
        Map<Long, Double> prices = new HashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql, productIds.toArray())) {
            Number productId = (Number) row.get("product_id");
            Number minPrice = (Number) row.get("min_price");
            if (productId != null && minPrice != null) {
                prices.put(productId.longValue(), minPrice.doubleValue());
            }
        }
        return prices;
    }

    private void writeReport(List<QueryResult> results) throws IOException {
        String mode = environment.getProperty("leego.rag.retrieval.mode", "hybrid");
        String indexVersion = environment.getProperty("leego.rag.index-version", "unknown");
        long labeled = results.stream().filter(result -> !result.grades().isEmpty()).count();

        StringBuilder report = new StringBuilder();
        report.append("# RAG Retrieval Eval Report\n\n");
        report.append("- 时间: ").append(LocalDateTime.now()).append('\n');
        report.append("- 检索模式: ").append(mode).append('\n');
        report.append("- indexVersion: ").append(indexVersion).append('\n');
        report.append("- 查询数: ").append(results.size()).append('\n');
        report.append("- 有 qrels 的查询数: ").append(labeled).append('\n');
        report.append("- 标注来源: qrels.jsonl + assistant-labels.jsonl + labeling.csv（如有）。")
                .append("assistant 标注只覆盖每条查询的 top14 候选，Recall 为部分池口径。\n");
        report.append("- 指标口径: Recall@20/nDCG@10/MRR 只统计有 qrels 的查询；")
                .append("预算合规率只统计有预算且有报价的查询。\n\n");

        report.append("## 总体指标\n\n");
        report.append("| 指标 | 值 |\n|---|---|\n");
        report.append("| Recall@").append(RECALL_K).append(" (grade>=")
                .append(MIN_RELEVANT_GRADE).append(") | ")
                .append(formatMetric(mean(results, QueryResult::recall))).append(" |\n");
        report.append("| nDCG@").append(NDCG_K).append(" | ")
                .append(formatMetric(mean(results, QueryResult::ndcg))).append(" |\n");
        report.append("| MRR | ")
                .append(formatMetric(mean(results, QueryResult::mrr))).append(" |\n");
        report.append("| Precision@").append(PRECISION_K).append(" | ")
                .append(formatMetric(mean(results, QueryResult::precision))).append(" |\n");
        report.append("| 已标注误召回率@").append(PRECISION_K).append(" | ")
                .append(formatMetric(mean(results, QueryResult::labeledFalsePositive)))
                .append(" |\n");
        report.append("| 预算合规@").append(PRECISION_K).append(" | ")
                .append(formatMetric(mean(results, QueryResult::budgetCompliance))).append(" |\n");
        report.append("| Zero-result Rate | ")
                .append(formatMetric(zeroResultRate(results))).append(" |\n");
        report.append("| p50 latency | ")
                .append(formatMillis(percentile(results, 50))).append(" |\n");
        report.append("| p95 latency | ")
                .append(formatMillis(percentile(results, 95))).append(" |\n\n");

        report.append("## 按查询类型\n\n");
        report.append("| 类型 | 查询数 | Recall@").append(RECALL_K)
                .append(" | nDCG@").append(NDCG_K)
                .append(" | MRR | 误召回@").append(PRECISION_K)
                .append(" | Zero-result | p95 latency |\n");
        report.append("|---|---|---|---|---|---|---|---|\n");
        Map<String, List<QueryResult>> byType = results.stream()
                .collect(Collectors.groupingBy(
                        result -> nullToDefault(result.query().type(), "unknown"),
                        LinkedHashMap::new,
                        Collectors.toList()));
        for (Map.Entry<String, List<QueryResult>> entry : byType.entrySet()) {
            List<QueryResult> group = entry.getValue();
            report.append("| ").append(entry.getKey())
                    .append(" | ").append(group.size())
                    .append(" | ").append(formatMetric(mean(group, QueryResult::recall)))
                    .append(" | ").append(formatMetric(mean(group, QueryResult::ndcg)))
                    .append(" | ").append(formatMetric(mean(group, QueryResult::mrr)))
                    .append(" | ").append(formatMetric(
                            mean(group, QueryResult::labeledFalsePositive)))
                    .append(" | ").append(formatMetric(zeroResultRate(group)))
                    .append(" | ").append(formatMillis(percentile(group, 95)))
                    .append(" |\n");
        }

        report.append("\n## 逐查询结果\n\n");
        report.append("| qid | 类型 | 查询 | 结果数 | Recall@").append(RECALL_K)
                .append(" | nDCG@").append(NDCG_K)
                .append(" | MRR | 误召回@").append(PRECISION_K)
                .append(" | 标注/池 | 预算合规@").append(PRECISION_K)
                .append(" | Top5 productId | 延迟 |\n");
        report.append("|---|---|---|---|---|---|---|---|---|---|---|---|\n");
        for (QueryResult result : results) {
            report.append("| ").append(result.query().qid())
                    .append(" | ").append(nullToDefault(result.query().type(), ""))
                    .append(" | ").append(escapeMarkdown(result.query().query()))
                    .append(" | ").append(result.ranked().size())
                    .append(" | ").append(formatMetric(result.recall()))
                    .append(" | ").append(formatMetric(result.ndcg()))
                    .append(" | ").append(formatMetric(result.mrr()))
                    .append(" | ").append(formatMetric(result.labeledFalsePositive()))
                    .append(" | ").append(result.labeledCandidates())
                    .append("/").append(result.poolSize())
                    .append(" | ").append(formatMetric(result.budgetCompliance()))
                    .append(" | ").append(result.ranked().stream().limit(5)
                            .map(id -> Long.toString(id)).collect(Collectors.joining(", ")))
                    .append(" | ").append(result.latencyMs()).append("ms |\n");
        }

        Path path = Path.of("target", "rag-eval-report.md");
        RagEvalModel.createParent(path);
        Files.writeString(path, report.toString(), StandardCharsets.UTF_8);
        System.out.println("[rag-eval] 报告已写入 " + path.toAbsolutePath());
    }

    private double mean(List<QueryResult> results, ToDoubleFunction<QueryResult> mapper) {
        return RetrievalMetrics.mean(results.stream().mapToDouble(mapper).boxed().toList());
    }

    private double zeroResultRate(List<QueryResult> results) {
        if (results.isEmpty()) {
            return Double.NaN;
        }
        long zero = results.stream().filter(result -> result.ranked().isEmpty()).count();
        return (double) zero / results.size();
    }

    private double percentile(List<QueryResult> results, double percentile) {
        return RetrievalMetrics.percentile(
                results.stream().map(QueryResult::latencyMs).toList(), percentile);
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

    private record QueryResult(
            RagEvalModel.Query query,
            String normalized,
            List<Long> ranked,
            Map<Long, Integer> grades,
            int labeledCandidates,
            long poolSize,
            double recall,
            double ndcg,
            double mrr,
            double precision,
            double labeledFalsePositive,
            double budgetCompliance,
            long latencyMs
    ) {
    }
}