package com.leego.analysis.support;

import com.leego.analysis.scoring.LigouCalculationResult;
import com.leego.analysis.scoring.LigouScoreInput;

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
