package com.leego.analysis.support;

public record EvidenceItem(
        String evidenceId,
        String scope,
        String title,
        String content,
        Double similarity,
        String sourceFile,
        String sourceUrl,
        Integer chunkIndex
) {
    public EvidenceItem(String evidenceId, String scope, String title, String content, Double similarity) {
        this(evidenceId, scope, title, content, similarity, null, null, null);
    }
}
