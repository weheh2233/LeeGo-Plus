package com.leego.analysis.support;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 证据语料解析的纯单元测试，不依赖 Redis、MySQL 或模型服务。
 */
class EvidenceCorpusParsingTest {

    private final EvidenceIndexInitializer initializer =
            new EvidenceIndexInitializer(null, null, "analysis-evidence:");

    @Test
    void parsesLawArticlesAndKeepsProductGranularity() throws Exception {
        EvidenceIndexInitializer.Corpus corpus = initializer.parseCorpus();
        List<Document> documents = corpus.documents();

        assertFalse(documents.isEmpty(), "证据语料不应为空");
        assertEquals(documents.size(), corpus.ids().size(), "evidencId 不应重复");

        Map<String, Integer> lawChunksByFile = new TreeMap<>();
        int productChunks = 0;
        for (Document document : documents) {
            Map<String, Object> metadata = document.getMetadata();
            String id = document.getId();
            String type = String.valueOf(metadata.get("documentType"));
            String sourceFile = String.valueOf(metadata.get("sourceFile"));

            assertTrue(document.getText().length() <= EvidenceIndexInitializer.MAX_CHARS_PER_CHUNK,
                    "分块超长: " + id + " -> " + document.getText().length());
            assertTrue(metadata.get("productId") != null, "缺少 productId: " + id);
            assertTrue(metadata.get("title") != null && !String.valueOf(metadata.get("title")).isBlank(),
                    "缺少 title: " + id);

            if ("LAW".equals(type)) {
                assertTrue(id.matches("law-[a-z-]+-\\d+(-\\d+)?"), "法规 ID 应为语义 ID: " + id);
                assertTrue(String.valueOf(metadata.get("title")).startsWith("《"), "法规标题应带书名号: " + id);
                lawChunksByFile.merge(sourceFile, 1, Integer::sum);
            } else {
                productChunks++;
                assertTrue(id.startsWith("ev_"), "商品证据 ID 格式不符: " + id);
                assertEquals(0, metadata.get("chunkIndex"), "商品证据应保持一块: " + id);
            }
            System.out.printf("[corpus] %s | %s | %s | %d chars | url=%s%n",
                    id, type, sourceFile, document.getText().length(),
                    metadata.get("sourceUrl"));
        }

        assertEquals(7, productChunks, "商品证据应为一商品一块");
        assertEquals(4, lawChunksByFile.size(), "法规文件数量");
        lawChunksByFile.forEach((file, count) ->
                assertTrue(count >= 4, file + " 切分出的块数过少: " + count));
    }
}
