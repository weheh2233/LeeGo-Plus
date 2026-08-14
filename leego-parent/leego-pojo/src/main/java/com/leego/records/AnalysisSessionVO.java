package com.leego.records;

import java.time.LocalDateTime;

public record AnalysisSessionVO(
        String sessionId,
        String analysisId,
        String state,
        int userMessageCount,
        int status,
        boolean canSend,
        boolean vipAllowed,
        String vipReason,
        LocalDateTime lastActiveAt
) {
}
