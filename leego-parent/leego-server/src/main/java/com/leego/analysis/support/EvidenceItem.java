package com.leego.analysis.support;

public record EvidenceItem(
        String evidenceId,
        String scope,
        String title,
        String content,
        Double similarity
) {
}
