package com.leego.analysis;

public record EvidenceItem(
        String evidenceId,
        String scope,
        String title,
        String content,
        Double similarity
) {
}
