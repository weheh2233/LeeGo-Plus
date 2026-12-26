package com.leego.rag.eval;

import com.leego.analysis.agent.AnalysisContext;
import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.AnalysisSemanticCacheService;
import com.leego.analysis.support.EvidenceIndexInitializer;
import com.leego.entity.ProductAiAnalysis;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import com.leego.mapper.ProductAiAnalysisMapper;
import com.leego.service.ProductCandidateSearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Paired cold/warm benchmark against real local MySQL, Redis and Elasticsearch. */
@ActiveProfiles("dev")
@SpringBootTest(classes = LeegoWebApplication.class, webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "leego.rag.search-cache.enabled=true",
                "leego.rag.index-sync.drain-initial-delay-ms=86400000",
                "leego.rag.index-sync.reconcile-initial-delay-ms=86400000",
                "spring.main.banner-mode=off"
        })
class CacheBenchmarkTest {
    @MockitoBean private EvidenceIndexInitializer evidenceIndexInitializer;
    @MockitoBean private ProductIndexSyncScheduler productIndexSyncScheduler;
    @MockitoBean private AnalysisSessionRecovery analysisSessionRecovery;
    @Autowired private ProductCandidateSearchService searchService;
    @Autowired private AnalysisSemanticCacheService analysisCacheService;
    @Autowired private ProductAiAnalysisMapper analysisMapper;
    @Autowired private StringRedisTemplate redisTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    void benchmarksCaches() throws Exception {
        List<RagEvalModel.Query> queries = RagEvalModel.loadQueries().stream()
                .filter(query -> "test".equalsIgnoreCase(query.split())).limit(15).toList();
        assertFalse(queries.isEmpty(), "没有 test split 查询");
        String runId = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        List<Long> cold = new ArrayList<>(), warm = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        try {
            for (RagEvalModel.Query query : queries) {
                String normalized = searchService.normalizeQuery(query.query() + " cachebench" + runId);
                String key = ReflectionTestUtils.invokeMethod(searchService, "generateCandidateCacheKey", normalized);
                assertNotNull(key);
                keys.add(key);
                assertFalse(Boolean.TRUE.equals(redisTemplate.hasKey(key)), "随机缓存 key 已存在");
                long start = System.nanoTime();
                List<Long> first = searchService.rankCandidateProductIds(normalized, query.budget(), 20, "cache-cold-" + query.qid());
                cold.add(elapsed(start));
                assertFalse(first.isEmpty());
                assertTrue(Boolean.TRUE.equals(redisTemplate.hasKey(key)));
                start = System.nanoTime();
                List<Long> second = searchService.rankCandidateProductIds(normalized, query.budget(), 20, "cache-warm-" + query.qid());
                warm.add(elapsed(start));
                assertEquals(first, second);
            }
        } finally {
            if (!keys.isEmpty()) redisTemplate.delete(keys);
        }

        AnalysisStats analysis = benchmarkExactAnalysisCache(runId);
        String report = report(queries.size(), cold, warm, analysis);
        Path path = Path.of("target", "cache-benchmark-report.md");
        Files.createDirectories(path.getParent());
        Files.writeString(path, report, StandardCharsets.UTF_8);
        System.out.println("[cache-benchmark] " + path.toAbsolutePath());
        System.out.println(report);
    }

    private AnalysisStats benchmarkExactAnalysisCache(String runId) {
        List<String> ids = jdbcTemplate.query("SELECT analysis_id FROM product_ai_analysis ORDER BY id DESC LIMIT 1",
                (rs, row) -> rs.getString(1));
        if (ids.isEmpty()) return new AnalysisStats(0, List.of(), "没有可复用的分析快照");
        ProductAiAnalysis snapshot = analysisMapper.selectByAnalysisId(ids.get(0));
        if (snapshot == null) return new AnalysisStats(0, List.of(), "最新分析快照无法回查");
        AnalysisContext context = new AnalysisContext(snapshot.getProductId(), snapshot.getUserId(),
                "cache-bench-" + runId, "cache benchmark", snapshot.getBudget(),
                null, List.of(), null, "benchmark content", "benchmark text",
                snapshot.getBudget() == null ? "NO_BUDGET" : "BENCH", "content-" + runId, "price-" + runId);
        String key = ReflectionTestUtils.invokeMethod(analysisCacheService, "exactCacheKey", context);
        assertNotNull(key);
        List<Long> hits = new ArrayList<>();
        analysisCacheService.indexExact(context, snapshot.getAnalysisId());
        try {
            for (int i = 0; i < 30; i++) {
                long start = System.nanoTime();
                assertTrue(analysisCacheService.find(context).isPresent());
                hits.add(elapsed(start));
            }
        } finally {
            redisTemplate.delete(key);
        }
        return new AnalysisStats(hits.size(), hits, "复用已有快照；没有调用 LLM");
    }

    private String report(int count, List<Long> cold, List<Long> warm, AnalysisStats analysis) {
        double cold50 = percentile(cold, 50), warm50 = percentile(warm, 50);
        double decline = cold50 <= 0 ? 0 : (cold50 - warm50) / cold50;
        return "# Cache Benchmark Report\n\n"
                + "- 时间: " + LocalDateTime.now() + "\n"
                + "- 环境: 真实本地 Spring、MySQL、Redis、Elasticsearch；配对重复查询，候选一致性已断言\n"
                + "- 搜索样本: " + count + " 条 test 查询；每条先冷查再热查，benchmark key 运行后清理\n\n"
                + "| 指标 | 冷查询 | 热查询 |\n|---|---:|---:|\n"
                + "| p50 | " + Math.round(cold50) + " ms | " + Math.round(warm50) + " ms |\n"
                + "| p95 | " + Math.round(percentile(cold, 95)) + " ms | " + Math.round(percentile(warm, 95)) + " ms |\n"
                + "| 配对命中 | 0/" + count + " | " + count + "/" + count + " |\n"
                + "| 配对请求命中率 | — | 50%（" + count + "/" + (count * 2) + "） |\n"
                + "| p50 降幅 | — | " + String.format(Locale.ROOT, "%.1f%%", decline * 100) + " |\n\n"
                + "## 分析精确缓存\n\n"
                + "- 命中 " + analysis.hits() + "/" + analysis.hits() + " 次；p50/p95 "
                + Math.round(percentile(analysis.ms(), 50)) + "/" + Math.round(percentile(analysis.ms(), 95)) + " ms。\n"
                + "- " + analysis.note() + "；每次命中跳过一次重复 Agent/LLM 分析。\n"
                + "- 未记录 uncached LLM token 用量或账单单价，故只量化避免调用数，不估算人民币费用。\n\n"
                + "## 边界\n\n"
                + "该配对微基准不代表线上真实流量命中率。搜索热查询仍执行 MySQL 业务重排；分析缓存只测精确命中，不测语义命中分布。\n";
    }

    private long elapsed(long start) { return Math.max(0, (System.nanoTime() - start) / 1_000_000); }
    private double percentile(List<Long> input, double p) {
        if (input == null || input.isEmpty()) return Double.NaN;
        List<Long> sorted = input.stream().sorted(Comparator.naturalOrder()).toList();
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(index, sorted.size() - 1)));
    }
    private record AnalysisStats(int hits, List<Long> ms, String note) {}
}
