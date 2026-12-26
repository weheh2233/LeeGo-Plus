package com.leego.rag.eval;

import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.EvidenceIndexInitializer;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import com.leego.records.ProductAnalyzeVO;
import com.leego.service.ProductAnalysisService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** One explicitly gated, billable real product-analysis request. */
@ActiveProfiles("dev")
@SpringBootTest(classes = LeegoWebApplication.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "leego.analysis.cache.enabled=false",
                "leego.rag.index-sync.drain-initial-delay-ms=86400000",
                "leego.rag.index-sync.reconcile-initial-delay-ms=86400000",
                "spring.main.banner-mode=off"
        })
class OneShotRealAnalysisTest {
    @MockitoBean private EvidenceIndexInitializer evidenceIndexInitializer;
    @MockitoBean private ProductIndexSyncScheduler productIndexSyncScheduler;
    @MockitoBean private AnalysisSessionRecovery analysisSessionRecovery;
    @Autowired private ProductAnalysisService analysisService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 8, unit = TimeUnit.MINUTES)
    @EnabledIfSystemProperty(named = "leego.run-one-real-analysis", matches = "true")
    void runsExactlyOneFreshAnalysis() {
        List<SearchRow> rows = jdbcTemplate.query("""
                SELECT query_id, user_id, budget, result_product_ids
                FROM user_search_record
                WHERE result_product_ids IS NOT NULL AND result_product_ids <> ''
                ORDER BY created_at DESC
                LIMIT 100
                """, (rs, row) -> new SearchRow(
                rs.getString("query_id"), rs.getLong("user_id"),
                (Double) rs.getObject("budget"), rs.getString("result_product_ids")));
        assertFalse(rows.isEmpty(), "没有可用的商品搜索记录");

        Long selectedProductId = null;
        SearchRow selectedRow = null;
        outer:
        for (SearchRow row : rows) {
            for (Long productId : parseProductIds(row.resultProductIds())) {
                Integer exists = jdbcTemplate.queryForObject("""
                        SELECT COUNT(*) FROM product_ai_analysis
                        WHERE product_id = ? AND user_id = ? AND query_id = ?
                        """, Integer.class, productId, row.userId(), row.queryId());
                if (exists != null && exists == 0) {
                    selectedProductId = productId;
                    selectedRow = row;
                    break outer;
                }
            }
        }
        assertNotNull(selectedRow, "最近 100 条搜索记录中没有未分析过的商品");
        assertNotNull(selectedProductId);

        long start = System.nanoTime();
        ProductAnalyzeVO result = analysisService.analyzeProduct(
                selectedProductId, selectedRow.userId(), selectedRow.queryId(), selectedRow.budget());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertNotNull(result);
        assertNotNull(result.getAnalysisId());
        String model = jdbcTemplate.queryForObject(
                "SELECT model FROM product_ai_analysis WHERE analysis_id = ?",
                String.class, result.getAnalysisId());
        System.out.printf("[one-real-analysis] analysisId=%s productId=%s product=%s model=%s elapsedMs=%d%n",
                result.getAnalysisId(), selectedProductId, result.getProductName(), model, elapsedMs);
        System.out.println("[one-real-analysis] summary=" + result.getSummary());
    }

    private List<Long> parseProductIds(String raw) {
        Matcher matcher = Pattern.compile("\\d+").matcher(raw);
        List<Long> ids = new ArrayList<>();
        while (matcher.find()) {
            try {
                ids.add(Long.valueOf(matcher.group()));
            } catch (NumberFormatException ignored) {
                // Ignore non-product numeric tokens in malformed legacy data.
            }
        }
        return ids.stream().distinct().toList();
    }

    private record SearchRow(String queryId, Long userId, Double budget, String resultProductIds) {
    }
}
