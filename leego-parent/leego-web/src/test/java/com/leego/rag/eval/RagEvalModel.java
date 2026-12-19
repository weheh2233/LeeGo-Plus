package com.leego.rag.eval;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * RAG 评测数据模型与文件读写。
 *
 * <p>评测数据分成三类文件：</p>
 * <ul>
 *   <li>{@code queries.jsonl}：查询集，一条一行；</li>
 *   <li>{@code qrels.jsonl}：冻结的相关性标注，支持 productId 或 productCode；</li>
 *   <li>{@code labeling.csv}：候选池导出的可编辑标注表，人工填写 grade 后可直接参与评测。</li>
 * </ul>
 *
 * <p>所有方法都允许文件不存在，返回空集合，让评测在“尚未标注”时仍可运行
 * 延迟与零结果率等不依赖标注的指标。</p>
 */
final class RagEvalModel {

    static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private RagEvalModel() {
    }

    record Query(
            String qid,
            String query,
            Double budget,
            String type,
            String source,
            String split
    ) {
    }

    /**
     * 相关度标注。productId 与 productCode 二选一；productCode 用于跨数据库导入保持稳定。
     */
    record Qrel(
            String qid,
            Long productId,
            String productCode,
            Integer grade,
            Boolean budgetOk
    ) {
    }

    record Label(String qid, long productId, int grade) {
    }

    record EvidenceQuery(
            String qid,
            long productId,
            String query,
            String scope
    ) {
    }

    record EvidenceQrel(String qid, String evidenceId, Integer grade) {
    }

    /** 候选池条目，用于计算每条查询的标注覆盖率。 */
    record PoolEntry(String qid, long productId, List<String> sources) {
    }

    /** 查询与 qrels 的根目录；可用 -Dleego.eval.dir 指向其他数据集。 */
    static Path evalDir() {
        String configured = System.getProperty("leego.eval.dir");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured.trim());
        }
        return Path.of("src", "test", "resources", "rag-eval");
    }

    /**
     * 标注表优先读候选池构建产物，其次读资源目录。
     * 这样“构建池 → 在 target 里填 grade → 直接跑评测”不需要复制文件。
     */
    static Path labelingCsv() {
        Path generated = Path.of("target", "rag-eval", "labeling.csv");
        if (Files.exists(generated)) {
            return generated;
        }
        return evalDir().resolve("labeling.csv");
    }

    static List<Query> loadQueries() throws IOException {
        return readJsonl(evalDir().resolve("queries.jsonl"), Query.class);
    }

    static List<Qrel> loadQrels() throws IOException {
        return readJsonl(evalDir().resolve("qrels.jsonl"), Qrel.class);
    }

    /** 助手标注，与人工/规则 qrels 分开保存，便于追溯来源。 */
    static List<Qrel> loadAssistantLabels() throws IOException {
        return readJsonl(evalDir().resolve("assistant-labels.jsonl"), Qrel.class);
    }

    /** 读取候选池构建产物；不存在时返回空集合，覆盖率显示为未知。 */
    static List<PoolEntry> loadPool() throws IOException {
        return readJsonl(Path.of("target", "rag-eval", "pool.jsonl"), PoolEntry.class);
    }

    static List<EvidenceQuery> loadEvidenceQueries() throws IOException {
        return readJsonl(evalDir().resolve("evidence-queries.jsonl"), EvidenceQuery.class);
    }

    static List<EvidenceQrel> loadEvidenceQrels() throws IOException {
        return readJsonl(evalDir().resolve("evidence-qrels.jsonl"), EvidenceQrel.class);
    }

    static List<Label> loadLabeledCsv() throws IOException {
        return loadLabeledCsv(labelingCsv());
    }

    static List<Label> loadLabeledCsv(Path path) throws IOException {
        if (!Files.exists(path)) {
            return List.of();
        }
        List<List<String>> rows = readCsv(path);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<String> header = rows.get(0);
        int qidIndex = header.indexOf("qid");
        int productIndex = header.indexOf("productId");
        int gradeIndex = header.indexOf("grade");
        if (qidIndex < 0 || productIndex < 0 || gradeIndex < 0) {
            throw new IllegalArgumentException(
                    "labeling.csv 缺少 qid/productId/grade 列: " + path.toAbsolutePath());
        }

        List<Label> labels = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> row = rows.get(i);
            int maxIndex = Math.max(qidIndex, Math.max(productIndex, gradeIndex));
            if (row.size() <= maxIndex) {
                continue;
            }
            String gradeText = row.get(gradeIndex).trim();
            if (gradeText.isEmpty()) {
                continue;
            }
            String qid = row.get(qidIndex).trim();
            String productText = row.get(productIndex).trim();
            if (qid.isEmpty() || productText.isEmpty()) {
                continue;
            }
            labels.add(new Label(qid, Long.parseLong(productText), Integer.parseInt(gradeText)));
        }
        return labels;
    }

    static <T> List<T> readJsonl(Path path, Class<T> type) throws IOException {
        if (!Files.exists(path)) {
            return List.of();
        }
        List<T> result = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            result.add(MAPPER.readValue(trimmed, type));
        }
        return result;
    }

    /** 读取 RFC4180 风格 CSV，支持引号、逗号与换行。 */
    static List<List<String>> readCsv(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (inQuotes) {
                if (current == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(current);
                }
                continue;
            }
            if (current == '"') {
                inQuotes = true;
            } else if (current == ',') {
                row.add(field.toString());
                field.setLength(0);
            } else if (current == '\n') {
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (current != '\r') {
                field.append(current);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        if (!rows.isEmpty() && !rows.get(0).isEmpty()) {
            rows.get(0).set(0, rows.get(0).get(0).replace("﻿", ""));
        }
        return rows;
    }

    static void writeCsv(Path path, List<String> header, List<List<String>> rows) throws IOException {
        StringBuilder content = new StringBuilder();
        content.append(header.stream().map(RagEvalModel::csvField)
                .collect(Collectors.joining(","))).append('\n');
        for (List<String> row : rows) {
            content.append(row.stream().map(RagEvalModel::csvField)
                    .collect(Collectors.joining(","))).append('\n');
        }
        createParent(path);
        Files.writeString(path, content.toString(), StandardCharsets.UTF_8);
    }

    static void writeLines(Path path, List<String> lines) throws IOException {
        createParent(path);
        Files.writeString(path, String.join("\n", lines) + (lines.isEmpty() ? "" : "\n"),
                StandardCharsets.UTF_8);
    }

    static void createParent(Path path) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    private static String csvField(String value) {
        String text = value == null ? "" : value;
        if (text.indexOf(',') >= 0 || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            return "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}