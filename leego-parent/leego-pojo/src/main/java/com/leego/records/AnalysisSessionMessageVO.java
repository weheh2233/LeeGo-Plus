package com.leego.records;

import java.time.LocalDateTime;

public record AnalysisSessionMessageVO(
        Long cursor,
        String messageId,
        String role,
        String messageType,
        String content,
        String payloadJson,
        String usedEvidenceIds,
        String status,
        LocalDateTime createdAt
) {
}
