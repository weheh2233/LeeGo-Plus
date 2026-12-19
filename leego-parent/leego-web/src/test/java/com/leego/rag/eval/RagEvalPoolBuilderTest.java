package com.leego.rag.eval;

import com.leego.analysis.session.AnalysisSessionRecovery;
import com.leego.analysis.support.EvidenceIndexInitializer;
import com.leego.entity.Product;
import com.leego.entity.ProductKeywordHit;
import com.leego.index.ProductIndexSyncScheduler;
import com.leego.leegoweb.LeegoWebApplication;
import com.leego.mapper.ProductMapper;
import com.leego.service.EsService;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 构建商品检索评测的候选池，并导出人工标注表。
 *
 * <p>候选池的目的不是复刻生产召回，而是构造一个比生产系统更宽的集合：
 * ES top50 ∪ 向量 top50 ∪ MySQL FULLTEXT top50 ∪ 同库随机 20 条。
 * 只标注当前系统 top20 会让 Recall@K 失去意义，这一点必须避免。</p>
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
class RagEvalPoolBuilderTest {

    private static final int ROUTE_TOP_K = 50;
    private static final int RANDOM_SAMPLE_SIZE = 20;

    private static final List<String> HEADER = List.of(
            "qid", "query", "budget", "productId", "productCode", "name",
            "brand", "category", "minPrice", "sources", "grade", "note"
    );

    @MockitoBean
    private EvidenceIndexInitializer evidenceIndexInitializer;

    @MockitoBean
    private ProductIndexSyncScheduler productIndexSyncScheduler;

    @MockitoBean
    private AnalysisSessionRecovery analysisSessionRecovery;

    @Autowired
    private ProductCandidateSearchService searchService;

    @Autowired
    private EsService esService;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private ProductMapper productMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    void buildsPoolAndLabelingCsv() throws Exception {
        List<RagEvalModel.Query> queries = RagEvalModel.loadQueries();
        Assumptions.assumeFalse(queries.isEmpty(), "queries.jsonl 为空，无法构建候选池");

        Path outputDir = Path.of("target", "rag-eval");
        Files.createDirectories(outputDir);

        List<PoolEntry> pool = new ArrayList<>();
        List<List<String>> csvRows = new ArrayList<>();

        for (RagEvalModel.Query query : queries) {
            String normalized = searchService.normalizeQuery(query.query());
            Map<Long, List<String>> sources = new LinkedHashMap<>();

            recallEs(normalized, sources);
            recallVector(normalized, sources);
            recallMysql(normalized, sources);
            recallRandom(sources);

            List<Long> orderedIds = orderByBestRank(sources);
            Map<Long, Product> products = hydrate(orderedIds);
            Map<Long, Double> minPrices = loadMinPrices(orderedIds);

            for (Long productId : orderedIds) {
                Product product = products.get(productId);
                List<String> row = new ArrayList<>();
                row.add(query.qid());
                row.add(query.query());
                row.add(query.budget() == null ? "" : String.valueOf(query.budget()));
                row.add(String.valueOf(productId));
                row.add(product == null ? "" : nullToEmpty(product.getProductCode()));
                row.add(product == null ? "" : nullToEmpty(product.getName()));
                row.add(product == null ? "" : nullToEmpty(product.getBrand()));
                row.add(product == null ? "" : nullToEmpty(product.getCategory()));
                row.add(minPrices.get(productId) == null
                        ? "" : String.format(Locale.ROOT, "%.2f", minPrices.get(productId)));
                row.add(String.join("|", sources.get(productId)));
                row.add("");
                row.add("");
                csvRows.add(row);

                pool.add(new PoolEntry(query.qid(), productId, sources.get(productId)));
            }
            System.out.printf("[rag-eval] %s (%s) -> %d candidates, normalized=%s%n",
                    query.qid(), query.type(), orderedIds.size(), normalized);
        }

        RagEvalModel.writeCsv(outputDir.resolve("labeling.csv"), HEADER, csvRows);
        writePoolJsonl(outputDir.resolve("pool.jsonl"), pool);

        Path sourceQueries = RagEvalModel.evalDir().resolve("queries.jsonl").toAbsolutePath().normalize();
        Path targetQueries = outputDir.resolve("queries.jsonl").toAbsolutePath().normalize();
        if (Files.exists(sourceQueries) && !sourceQueries.equals(targetQueries)) {
            Files.copy(sourceQueries, targetQueries, StandardCopyOption.REPLACE_EXISTING);
        }

        System.out.printf("[rag-eval] 候选池构建完成: queries=%d, candidates=%d, output=%s%n",
                queries.size(), csvRows.size(), outputDir.toAbsolutePath());
        assertTrue(csvRows.size() > 0, "候选池为空，请检查 MySQL/ES/Redis 是否可用");
    }

    private void recallEs(String normalized, Map<Long, List<String>> sources) {
        try {
            List<ProductKeywordHit> hits = esService.query(normalized, ROUTE_TOP_K);
            for (int rank = 0; rank < hits.size(); rank++) {
                addSource(sources, hits.get(rank).getProductId(), "es#" + (rank + 1));
            }
        } catch (Exception e) {
            System.out.println("[rag-eval] ES 召回失败，跳过该路: " + e.getMessage());
        }
    }

    private void recallVector(String normalized, Map<Long, List<String>> sources) {
        try {
            SearchRequest request = SearchRequest.builder()
                    .query(normalized)
                    .topK(ROUTE_TOP_K)
                    .build();
            List<Document> documents = vectorStore.similaritySearch(request);
            for (int rank = 0; rank < documents.size(); rank++) {
                Object productId = documents.get(rank).getMetadata().get("productId");
                if (productId != null) {
                    addSource(sources, Long.parseLong(productId.toString()),
                            "vector#" + (rank + 1));
                }
            }
        } catch (Exception e) {
            System.out.println("[rag-eval] 向量召回失败，跳过该路: " + e.getMessage());
        }
    }

    private void recallMysql(String normalized, Map<Long, List<String>> sources) {
        try {
            List<ProductKeywordHit> hits = productMapper.fullTextSearch(normalized, ROUTE_TOP_K);
            if (hits.isEmpty() && isSingleChineseTerm(normalized)) {
                hits = productMapper.shortKeywordSearch(normalized, ROUTE_TOP_K);
            }
            for (int rank = 0; rank < hits.size(); rank++) {
                addSource(sources, hits.get(rank).getProductId(), "mysql#" + (rank + 1));
            }
        } catch (Exception e) {
            System.out.println("[rag-eval] MySQL 关键词召回失败，跳过该路: " + e.getMessage());
        }
    }

    private void recallRandom(Map<Long, List<String>> sources) {
        try {
            List<Long> randomIds = jdbcTemplate.queryForList(
                    "SELECT id FROM product ORDER BY RAND() LIMIT " + RANDOM_SAMPLE_SIZE,
                    Long.class);
            randomIds.forEach(productId -> addSource(sources, productId, "random"));
        } catch (Exception e) {
            System.out.println("[rag-eval] 随机采样失败，跳过该路: " + e.getMessage());
        }
    }

    private void addSource(Map<Long, List<String>> sources, Long productId, String source) {
        if (productId == null) {
            return;
        }
        sources.computeIfAbsent(productId, ignored -> new ArrayList<>()).add(source);
    }

    private List<Long> orderByBestRank(Map<Long, List<String>> sources) {
        return sources.keySet().stream()
                .sorted(Comparator
                        .comparingInt((Long productId) -> bestRank(sources.get(productId)))
                        .thenComparingLong(Long::longValue))
                .toList();
    }

    private int bestRank(List<String> sources) {
        int best = 999;
        for (String source : sources) {
            int hash = source.indexOf('#');
            if (hash < 0) {
                continue;
            }
            try {
                best = Math.min(best, Integer.parseInt(source.substring(hash + 1)));
            } catch (NumberFormatException ignored) {
                // 非排名字段忽略。
            }
        }
        return best;
    }

    private Map<Long, Product> hydrate(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        return productMapper.selectBatchIds(productIds).stream()
                .collect(Collectors.toMap(Product::getId, product -> product, (left, right) -> left));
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

    private void writePoolJsonl(Path path, List<PoolEntry> pool) throws Exception {
        List<String> lines = new ArrayList<>(pool.size());
        for (PoolEntry entry : pool) {
            lines.add(RagEvalModel.MAPPER.writeValueAsString(entry));
        }
        Files.write(path, lines, StandardCharsets.UTF_8);
    }

    private boolean isSingleChineseTerm(String query) {
        if (query == null || query.isBlank() || query.codePointCount(0, query.length()) != 1) {
            return false;
        }
        int codePoint = query.codePointAt(0);
        return (codePoint >= 0x4E00 && codePoint <= 0x9FFF)
                || (codePoint >= 0x3400 && codePoint <= 0x4DBF);
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private record PoolEntry(String qid, long productId, List<String> sources) {
    }
}