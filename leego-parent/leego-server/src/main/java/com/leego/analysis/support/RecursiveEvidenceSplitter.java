package com.leego.analysis.support;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 递归字符切分器。
 *
 * <p>按「段落 → 换行 → 句号 → 分号 → 逗号 → 硬切」的顺序递归下降：先用较大的语义单位拼块，
 * 只有单个片段仍超长时才降级到更细的分隔符，避免把一句话从中间切断。</p>
 */
public class RecursiveEvidenceSplitter {

    private static final List<String> SEPARATORS = List.of("\n\n", "\n", "。", "；", "，");

    private final int maxChars;

    public RecursiveEvidenceSplitter(int maxChars) {
        this.maxChars = Math.max(80, maxChars);
    }

    public List<String> split(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String chunk : recurse(text.strip(), 0)) {
            String trimmed = chunk.strip();
            if (!trimmed.isEmpty() && (result.isEmpty() || !result.get(result.size() - 1).equals(trimmed))) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private List<String> recurse(String text, int level) {
        if (text.length() <= maxChars) {
            return List.of(text);
        }
        if (level >= SEPARATORS.size()) {
            return hardSplit(text);
        }
        List<String> pieces = splitKeepingSeparator(text, SEPARATORS.get(level));
        if (pieces.size() <= 1) {
            return recurse(text, level + 1);
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String piece : pieces) {
            if (piece.length() > maxChars) {
                if (!current.isEmpty()) {
                    chunks.add(current.toString());
                    current.setLength(0);
                }
                chunks.addAll(recurse(piece, level + 1));
                continue;
            }
            if (!current.isEmpty() && current.length() + piece.length() > maxChars) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            current.append(piece);
        }
        if (!current.isEmpty()) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private List<String> splitKeepingSeparator(String text, String separator) {
        String[] parts = text.split(Pattern.quote(separator), -1);
        List<String> pieces = new ArrayList<>(parts.length);
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            pieces.add(i < parts.length - 1 ? parts[i] + separator : parts[i]);
        }
        return pieces;
    }

    private List<String> hardSplit(String text) {
        List<String> chunks = new ArrayList<>();
        for (int start = 0; start < text.length(); start += maxChars) {
            chunks.add(text.substring(start, Math.min(text.length(), start + maxChars)));
        }
        return chunks;
    }
}
