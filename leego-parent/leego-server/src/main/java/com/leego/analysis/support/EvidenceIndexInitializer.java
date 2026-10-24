package com.leego.analysis.support;

import cn.hutool.crypto.SecureUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class EvidenceIndexInitializer {

    private static final int MAX_CHARS_PER_CHUNK = 800;

    private final VectorStore evidenceVectorStore;

    public EvidenceIndexInitializer(@Lazy @Qualifier("analysisEvidenceVectorStore") VectorStore evidenceVectorStore) {
        this.evidenceVectorStore = evidenceVectorStore;
    }

    @PostConstruct
    public void initialize() {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver()
                    .getResources("classpath*:analysis-evidence/*.*");
            List<Document> documents = new ArrayList<>();
            for (Resource resource : resources) {
                documents.addAll(toDocuments(resource));
            }
            if (!documents.isEmpty()) {
                evidenceVectorStore.add(documents);
            }
            log.info("商品分析证据索引初始化完成，文档片段数={}", documents.size());
        } catch (Exception e) {
            log.warn("商品分析证据索引初始化失败，证据工具将按空结果降级", e);
        }
    }

    private List<Document> toDocuments(Resource resource) throws Exception {
        String filename = resource.getFilename();
        if (filename == null || filename.startsWith(".")) {
            return List.of();
        }
        String text = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (text.isBlank()) {
            return List.of();
        }

        boolean law = filename.toLowerCase().startsWith("law-");
        Long productId = law ? 0L : parseProductId(filename);
        if (!law && productId == null) {
            log.warn("跳过无法绑定商品ID的证据文件: {}", filename);
            return List.of();
        }
        String title = firstLine(text, filename);
        List<String> chunks = split(text);
        List<Document> documents = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            String evidenceId = "ev_" + SecureUtil.md5(filename + "#" + i + "#" + chunk).substring(0, 16);
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("evidenceId", evidenceId);
            metadata.put("documentType", law ? "LAW" : "PRODUCT_EVIDENCE");
            metadata.put("productId", productId);
            metadata.put("title", title);
            metadata.put("sourceFile", filename);
            documents.add(Document.builder()
                    .id(evidenceId)
                    .text(chunk)
                    .metadata(metadata)
                    .build());
        }
        return documents;
    }

    private Long parseProductId(String filename) {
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

    private List<String> split(String text) {
        if (text.length() <= MAX_CHARS_PER_CHUNK) {
            return List.of(text);
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : text.split("\\R\\s*\\R")) {
            if (current.length() > 0 && current.length() + paragraph.length() + 2 > MAX_CHARS_PER_CHUNK) {
                chunks.add(current.toString().trim());
                current.setLength(0);
            }
            current.append(paragraph).append("\n\n");
        }
        if (current.length() > 0) {
            chunks.add(current.toString().trim());
        }
        return chunks;
    }

    private String firstLine(String text, String fallback) {
        String line = text.split("\\R", 2)[0].trim();
        return line.startsWith("#") ? line.substring(1).trim() : (line.isBlank() ? fallback : line);
    }
}
