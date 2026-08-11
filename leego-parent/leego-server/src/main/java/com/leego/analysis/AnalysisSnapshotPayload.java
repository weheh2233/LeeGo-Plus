package com.leego.analysis;

import java.util.List;

public record AnalysisSnapshotPayload(
        LigouScoreInput scores,
        LigouCalculationResult calculation,
        String analysis,
        List<String> risks,
        List<String> alternatives,
        List<EvidenceItem> usedEvidence,
        List<String> usedEvidenceIds,
        List<String> missingEvidence,
        String legalWarning,
        String culturalHeritage,
        String zeroCostAlternative
) {
}
