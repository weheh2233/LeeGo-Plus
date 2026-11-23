package com.leego.analysis.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/**
 * 解析模型返回的结构化 JSON。
 *
 * <p>模型偶尔会在字符串值里输出未转义的英文双引号（例如「所谓"旗舰"体验」），
 * Spring AI 的 BeanOutputConverter 会直接抛 JsonParseException，导致整次分析失败。
 * 这里先宽松提取 JSON，再尝试转义字符串内部的裸引号做本地修复；修不好再交给调用方重试。
 */
@Component
public class StructuredOutputJsonParser {

    private final ObjectMapper objectMapper;

    public StructuredOutputJsonParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 解析模型输出；失败时抛 IllegalStateException，message 中保留原始解析错误。
     */
    public <T> T parse(String raw, Class<T> type) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalStateException("模型返回内容为空，无法解析 " + type.getSimpleName());
        }
        String json = extractJson(raw);
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException strictFailure) {
            String repaired = escapeBareQuotes(json);
            try {
                return objectMapper.readValue(repaired, type);
            } catch (JsonProcessingException repairFailure) {
                repairFailure.addSuppressed(strictFailure);
                throw new IllegalStateException(
                        "模型输出无法解析为 " + type.getSimpleName() + "：" + repairFailure.getOriginalMessage(),
                        repairFailure);
            }
        }
    }

    /**
     * 去掉 Markdown 代码块标记与 JSON 前后的解释文字，只保留最外层对象。
     */
    static String extractJson(String raw) {
        String text = raw.trim();
        if (text.startsWith("```")) {
            int firstLineEnd = text.indexOf('\n');
            if (firstLineEnd >= 0) {
                text = text.substring(firstLineEnd + 1);
            }
            int closingFence = text.lastIndexOf("```");
            if (closingFence >= 0) {
                text = text.substring(0, closingFence);
            }
            text = text.trim();
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("模型输出中没有完整的 JSON 对象");
        }
        return text.substring(start, end + 1);
    }

    /**
     * 状态机扫描 JSON：字符串内部遇到后面不跟结构符（, : } ]）的双引号时视为内容引号并转义。
     * 同时转义字符串内部未转义的控制字符。修复结果仍需重新解析校验。
     */
    static String escapeBareQuotes(String json) {
        StringBuilder out = new StringBuilder(json.length() + 16);
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);
            if (!inString) {
                out.append(c);
                if (c == '"') {
                    inString = true;
                    escaped = false;
                }
                continue;
            }
            if (escaped) {
                out.append(c);
                escaped = false;
                continue;
            }
            if (c == '\\') {
                out.append(c);
                escaped = true;
                continue;
            }
            if (c == '"') {
                char next = nextNonWhitespace(json, i + 1);
                if (next == ',' || next == ':' || next == '}' || next == ']' || next == '\0') {
                    out.append(c);
                    inString = false;
                } else {
                    out.append("\\\"");
                }
                continue;
            }
            if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20) {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static char nextNonWhitespace(String text, int from) {
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c)) {
                return c;
            }
        }
        return '\0';
    }
}
