package com.leego.analysis.support;

import cn.hutool.crypto.SecureUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.resps.ScanResult;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 商品分析证据索引初始化。
 *
 * <p>语料分两类：{@code law-*.md} 是公开法律法规条文，先按「条」结构化切分，条内超长再用
 * {@link RecursiveEvidenceSplitter} 递归下降；{@code product-<id>.md} 是商品证据，保持一个商品一个块。
 * 语料指纹未变化时跳过重建；指纹变化时全量写入并清理不在当前语料内的旧片段。</p>
 */
@Slf4j
@Component
public class EvidenceIndexInitializer {

    static final int MAX_CHARS_PER_CHUNK = 520;

    /** DashScope embedding 单次最多 25 条，和商品索引一样按 10 条分批。 */
    private static final int EMBEDDING_BATCH_SIZE = 10;

    private static final String CORPUS_FINGERPRINT_KEY = "leego:analysis:evidence-corpus";
    private static final String SPLITTER_VERSION = "law-article-v1";
    private static final Pattern ARTICLE_START =
            Pattern.compile("^第([一二三四五六七八九十百零〇]+)条(\\s|　|$)");
    private static final Pattern URL_PATTERN = Pattern.compile("https?://\\S+");

    private final VectorStore evidenceVectorStore;
    private final JedisPooled jedisPooled;
    private final String evidencePrefix;
    private final RecursiveEvidenceSplitter splitter = new RecursiveEvidenceSplitter(MAX_CHARS_PER_CHUNK);

    public EvidenceIndexInitializer(
            @Lazy @Qualifier("analysisEvidenceVectorStore") VectorStore evidenceVectorStore,
            JedisPooled jedisPooled,
            @Value("${leego.analysis.evidence.prefix:analysis-evidence:}") String evidencePrefix
    ) {
        this.evidenceVectorStore = evidenceVectorStore;
        this.jedisPooled = jedisPooled;
        this.evidencePrefix = evidencePrefix;
    }

    @PostConstruct
    public void initialize() {
        try {
            Corpus corpus = parseCorpus();
            if (corpus.documents().isEmpty()) {
                log.info("未发现商品或法规证据文件，跳过证据索引初始化");
                return;
            }
            if (corpus.fingerprint().equals(jedisPooled.get(CORPUS_FINGERPRINT_KEY))
                    && hasIndexedDocuments(corpus.ids())) {
                log.info("证据语料未变化，跳过重建，文档片段数={}", corpus.documents().size());
                return;
            }
            List<Document> documents = corpus.documents();
            for (int start = 0; start < documents.size(); start += EMBEDDING_BATCH_SIZE) {
                int end = Math.min(start + EMBEDDING_BATCH_SIZE, documents.size());
                evidenceVectorStore.add(documents.subList(start, end));
            }
            int pruned = pruneStaleDocuments(corpus.ids());
            jedisPooled.set(CORPUS_FINGERPRINT_KEY, corpus.fingerprint());
            log.info("商品分析证据索引重建完成，文档片段数={}，清理旧片段={}", corpus.documents().size(), pruned);
        } catch (Exception e) {
            log.warn("商品分析证据索引初始化失败，证据工具将按空结果降级", e);
        }
    }

    Corpus parseCorpus() throws Exception {
        Resource[] resources = new PathMatchingResourcePatternResolver()
                .getResources("classpath*:analysis-evidence/*.*");
        Arrays.sort(resources, Comparator.comparing(resource -> String.valueOf(resource.getFilename())));

        List<Document> documents = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        StringBuilder fingerprintSource = new StringBuilder(SPLITTER_VERSION)
                .append('|').append(MAX_CHARS_PER_CHUNK).append('|');

        for (Resource resource : resources) {
            String filename = resource.getFilename();
            if (filename == null || filename.startsWith(".")) {
                continue;
            }
            String text = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (text.isBlank()) {
                continue;
            }
            fingerprintSource.append(filename).append('|').append(SecureUtil.md5(text)).append(';');
            String title = firstLine(text);
            String sourceUrl = firstUrl(text);
            List<Document> parsed = filename.toLowerCase(Locale.ROOT).startsWith("law-")
                    ? lawDocuments(filename, text, title, sourceUrl)
                    : productDocuments(filename, text, title, sourceUrl);
            for (Document document : parsed) {
                if (ids.add(document.getId())) {
                    documents.add(document);
                }
            }
        }
        return new Corpus(documents, List.copyOf(ids), SecureUtil.md5(fingerprintSource.toString()));
    }

    private List<Document> lawDocuments(String filename, String text, String lawTitle, String sourceUrl) {
        String code = lawCode(filename);
        List<String> header = new ArrayList<>();
        List<String[]> articles = new ArrayList<>();
        String currentNo = null;
        List<String> currentBody = new ArrayList<>();

        for (String rawLine : text.split("\\R", -1)) {
            String line = rawLine.strip();
            Matcher matcher = ARTICLE_START.matcher(line);
            if (matcher.find()) {
                if (currentNo != null) {
                    articles.add(new String[]{currentNo, String.join("\n", currentBody)});
                }
                currentNo = "第" + matcher.group(1) + "条";
                currentBody = new ArrayList<>();
                currentBody.add(line);
            } else if (currentNo == null) {
                header.add(rawLine);
            } else {
                currentBody.add(rawLine);
            }
        }
        if (currentNo != null) {
            articles.add(new String[]{currentNo, String.join("\n", currentBody)});
        }

        List<Document> documents = new ArrayList<>(articles.size() + 1);
        String headerText = String.join("\n", header).strip();
        if (!headerText.isBlank()) {
            documents.add(evidenceDocument("law-" + code + "-00", "《" + lawTitle + "》条文说明",
                    headerText, filename, sourceUrl, 0, 0L));
        }

        for (int i = 0; i < articles.size(); i++) {
            String articleNo = articles.get(i)[0];
            String body = articles.get(i)[1].strip();
            if (body.isBlank()) {
                continue;
            }
            Integer number = articleNumber(articleNo);
            String idBase = "law-" + code + "-" + (number == null ? i + 1 : number);
            String title = "《" + lawTitle + "》" + articleNo;
            List<String> parts = splitter.split(lawTitle + "：" + body);
            if (parts.size() <= 1) {
                documents.add(evidenceDocument(idBase, title, parts.isEmpty() ? body : parts.get(0),
                        filename, sourceUrl, i + 1, 0L));
                continue;
            }
            for (int part = 0; part < parts.size(); part++) {
                documents.add(evidenceDocument(idBase + "-" + (part + 1),
                        title + "（第" + (part + 1) + "/" + parts.size() + "部分）",
                        parts.get(part), filename, sourceUrl, i + 1, 0L));
            }
        }
        return documents;
    }

    private List<Document> productDocuments(String filename, String text, String title, String sourceUrl) {
        Long productId = parseProductId(filename);
        if (productId == null) {
            log.warn("跳过无法绑定商品ID的证据文件: {}", filename);
            return List.of();
        }
        String evidenceId = "ev_" + SecureUtil.md5(filename + "#0#" + text).substring(0, 16);
        return List.of(evidenceDocument(evidenceId, title, text, filename, sourceUrl, 0, productId));
    }

    private Document evidenceDocument(String evidenceId, String title, String content,
                                      String sourceFile, String sourceUrl, int chunkIndex, long productId) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("evidenceId", evidenceId);
        metadata.put("documentType", productId > 0 ? "PRODUCT_EVIDENCE" : "LAW");
        metadata.put("productId", productId);
        metadata.put("title", title);
        metadata.put("sourceFile", sourceFile);
        metadata.put("sourceUrl", sourceUrl);
        metadata.put("chunkIndex", chunkIndex);
        return Document.builder()
                .id(evidenceId)
                .text(content)
                .metadata(metadata)
                .build();
    }

    private boolean hasIndexedDocuments(List<String> ids) {
        if (ids.isEmpty()) {
            return false;
        }
        String[] keys = ids.stream()
                .map(id -> evidencePrefix + id)
                .toArray(String[]::new);
        return jedisPooled.exists(keys) == ids.size();
    }

    private int pruneStaleDocuments(List<String> keepIds) {
        Set<String> keep = Set.copyOf(keepIds);
        int deleted = 0;
        String cursor = ScanParams.SCAN_POINTER_START;
        ScanParams params = new ScanParams().match(evidencePrefix + "*").count(500);
        do {
            ScanResult<String> page = jedisPooled.scan(cursor, params);
            cursor = page.getCursor();
            List<String> stale = page.getResult().stream()
                    .filter(key -> key.startsWith(evidencePrefix))
                    .filter(key -> !keep.contains(key.substring(evidencePrefix.length())))
                    .toList();
            if (!stale.isEmpty()) {
                deleted += (int) jedisPooled.del(stale.toArray(String[]::new));
            }
        } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
        return deleted;
    }

    private String lawCode(String filename) {
        String code = filename.startsWith("law-") ? filename.substring(4) : filename;
        int dot = code.lastIndexOf('.');
        return dot > 0 ? code.substring(0, dot) : code;
    }

    private Long parseProductId(String filename) {
        if (!filename.startsWith("product-")) {
            return null;
        }
        String value = filename.substring("product-".length());
        int dot = value.lastIndexOf('.');
        if (dot > 0) {
            value = value.substring(0, dot);
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private String firstLine(String text) {
        String line = text.split("\\R", 2)[0].strip();
        if (line.startsWith("#")) {
            line = line.replaceFirst("^#+", "").strip();
        }
        if (line.startsWith("《") && line.endsWith("》")) {
            line = line.substring(1, line.length() - 1);
        }
        return line;
    }

    private String firstUrl(String text) {
        Matcher matcher = URL_PATTERN.matcher(text);
        if (!matcher.find()) {
            return "";
        }
        return matcher.group().replaceAll("[。，,;；)）]+$", "");
    }

    private Integer articleNumber(String articleNo) {
        String chinese = articleNo.replaceAll("^第|条$", "");
        int total = 0;
        int current = 0;
        for (char value : chinese.toCharArray()) {
            int digit = "零一二三四五六七八九".indexOf(value);
            if (digit >= 0) {
                current = digit;
            } else if (value == '十') {
                total += (current == 0 ? 1 : current) * 10;
                current = 0;
            } else if (value == '百') {
                total += current * 100;
                current = 0;
            } else {
                return null;
            }
        }
        return total + current;
    }

    record Corpus(List<Document> documents, List<String> ids, String fingerprint) {
    }
}
